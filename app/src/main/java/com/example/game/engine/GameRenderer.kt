package com.example.game.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

enum class CameraPerspective(val label: String) {
    FIRST_PERSON("First Person"),
    THIRD_PERSON_BACK("Third Person Back"),
    THIRD_PERSON_FRONT("Third Person Front")
}

enum class GraphicsQuality(val label: String, val resolutionScale: Float) {
    FAST("Fast (55%)", 0.55f),
    BALANCED("Balanced (75%)", 0.75f),
    HIGH("Native (100%)", 1.0f)
}

/**
 * High-performance OpenGL ES 3.0 / 2.0 Renderer for NovaCraft 0.2.0.
 * Handles dual-channel voxel lighting, celestial sky/clouds, exact hitbox outlines/cracks,
 * camera perspectives, and 3D mob/entity rendering.
 */
class GameRenderer(
    val world: VoxelWorld,
    val player: Player,
    val useEs3: Boolean = false
) : GLSurfaceView.Renderer {

    private val shader = VoxelShader()
    private val skyRenderer = SkyAndCloudRenderer()
    private var textureId = 0
    private var steveTextureId = 0
    private var cowTextureId = 0

    @Volatile var activeGraphicsApi: String = if (useEs3) "OpenGL ES 3.0" else "OpenGL ES 2.0"

    // Matrices
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    // Preallocated scratch arrays for frustum culling, uniforms, and raycasting
    private val frustumPlanes = FloatArray(24)
    private val visibleChunks = ArrayList<Chunk>(32)
    private val sunDirScratch = FloatArray(3)
    private val sunColorScratch = FloatArray(3)
    private val ambColorScratch = FloatArray(3)
    private val fogColorScratch = FloatArray(3)
    private val invMvpScratch = FloatArray(16)
    private val nearPointScratch = floatArrayOf(0f, 0f, -1f, 1f)
    private val farPointScratch = floatArrayOf(0f, 0f, 1f, 1f)
    private val unprojNearScratch = FloatArray(4)
    private val unprojFarScratch = FloatArray(4)
    private val rayOutScratch = FloatArray(6)
    private val rayLock = Any()

    @Volatile var fieldOfView = 70.0f
    private var lastAppliedFov = -1.0f
    @Volatile var renderDistanceFog = 55.0f

    // Camera & Video / Game settings
    @Volatile var cameraPerspective = CameraPerspective.FIRST_PERSON
    @Volatile var viewBobbingEnabled = true
    @Volatile var alwaysDayEnabled = false
    @Volatile var isPaused = false

    // 20-minute day/night cycle: 0.0 (sunrise) -> 0.25 (noon) -> 0.50 (sunset) -> 0.75 (midnight) -> 1.0
    var timeOfDay = 0.16f
    var isTimeFlowing = true

    // Legacy 3D Panorama flag (Main Menu now uses panning in-game screenshot)
    @Volatile var isPanoramaMode = false
    private var panoramaAngle = 0f

    // State exposed to HUD overlay
    @Volatile var fps = 60
    @Volatile var currentRaycastHit: RaycastHit? = null

    private var lastFrameTimeNanos = 0L
    private var frameCounter = 0
    private var totalFramesDrawn = 0L
    private var fpsTimer = 0L

    // Block interaction queue
    @Volatile var pendingMine = false
    @Volatile var pendingPlaceType: BlockType? = null
    @Volatile var currentHeldBlock: BlockType = BlockType.AIR

    // MCPE Touch Mining & Cooldown State
    @Volatile var isMining = false
    @Volatile var miningProgress = 0f // 0.0 to 1.0
    @Volatile var miningStage = 0 // 0 to 9
    @Volatile var currentMiningHit: RaycastHit? = null
    var onMiningProgress: ((Boolean, Float) -> Unit)? = null
    private var currentMiningTime = 0f
    private var swingCooldown = 0f

    fun startMining(hit: RaycastHit) {
        if (hit.block == BlockType.BEDROCK || hit.block == BlockType.AIR || hit.block.isFluid) return
        isMining = true
        currentMiningHit = hit
        currentMiningTime = 0f
        miningProgress = 0f
        miningStage = 0
        onMiningProgress?.invoke(true, 0f)
    }

    fun stopMining() {
        isMining = false
        currentMiningHit = null
        currentMiningTime = 0f
        miningProgress = 0f
        miningStage = 0
        onMiningProgress?.invoke(false, 0f)
    }

    fun triggerArmSwing() {
        viewmodelRenderer.triggerSwing()
        playerModelRenderer.triggerSwing()
    }

    fun isInteractiveBlock(block: BlockType): Boolean {
        return when (block) {
            BlockType.CHEST,
            BlockType.CRAFTING_TABLE,
            BlockType.FURNACE,
            BlockType.FURNACE_LIT,
            BlockType.LEVER,
            BlockType.STONE_BUTTON,
            BlockType.REPEATER,
            BlockType.OAK_DOOR,
            BlockType.OAK_DOOR_TOP,
            BlockType.OAK_TRAPDOOR,
            BlockType.OAK_FENCE_GATE -> true
            BlockType.TNT -> currentHeldBlock == BlockType.FLINT_AND_STEEL
            else -> false
        }
    }

    fun getInteractionPrompt(hit: RaycastHit?): String? {
        if (hit == null) return null
        return when (world.getBlock(hit.hitX, hit.hitY, hit.hitZ)) {
            BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP ->
                if (world.redstoneEngine.isDoorOpenAt(hit.hitX, hit.hitY, hit.hitZ, world)) "Close Door" else "Open Door"
            BlockType.OAK_TRAPDOOR ->
                if (world.redstoneEngine.isTrapdoorOpenAt(hit.hitX, hit.hitY, hit.hitZ)) "Close Hatch" else "Open Hatch"
            BlockType.OAK_FENCE_GATE ->
                if (world.redstoneEngine.isFenceGateOpenAt(hit.hitX, hit.hitY, hit.hitZ)) "Close Gate" else "Open Gate"
            BlockType.LEVER -> "Flip Lever"
            BlockType.STONE_BUTTON -> "Press Button"
            BlockType.REPEATER -> "Set Delay"
            BlockType.CHEST -> "Open Chest"
            BlockType.CRAFTING_TABLE -> "Craft"
            BlockType.FURNACE, BlockType.FURNACE_LIT -> "Smelt"
            BlockType.TNT -> if (currentHeldBlock == BlockType.FLINT_AND_STEEL) "Ignite TNT" else null
            else -> null
        }
    }

    fun interactWithHit(hit: RaycastHit): Boolean {
        val hitBlock = world.getBlock(hit.hitX, hit.hitY, hit.hitZ)
        if (!isInteractiveBlock(hitBlock)) return false
        placeBlockAt(hit, currentHeldBlock)
        return true
    }

    fun placeBlockAt(hit: RaycastHit, block: BlockType) {
        triggerArmSwing()

        // 1. Tapping a container block always opens it (even while holding items)
        val hitBlock = world.getBlock(hit.hitX, hit.hitY, hit.hitZ)
        when (hitBlock) {
            BlockType.CHEST -> {
                onOpenChest?.invoke(hit.hitX, hit.hitY, hit.hitZ)
                return
            }
            BlockType.CRAFTING_TABLE -> {
                onOpenCraftingTable?.invoke(hit.hitX, hit.hitY, hit.hitZ)
                return
            }
            BlockType.FURNACE, BlockType.FURNACE_LIT -> {
                onOpenFurnace?.invoke(hit.hitX, hit.hitY, hit.hitZ)
                return
            }
            else -> Unit
        }

        // 2. Tapping interactive Redstone/Mechanism blocks or igniting TNT with Flint & Steel
        if (world.redstoneEngine.onInteractBlock(hit.hitX, hit.hitY, hit.hitZ, block, world)) {
            onBlockPlaced?.invoke()
            return
        }

        // 3. Holding food (Steak, Apple) & tapping -> play eat animation & crumbs
        if (block.isFood) {
            useHeldItemInAir(block)
            return
        }

        if (block == BlockType.AIR || !block.isPlaceable) return

        val px = hit.hitX + hit.normalX
        val py = hit.hitY + hit.normalY
        val pz = hit.hitZ + hit.normalZ
        if (py !in 0 until Chunk.HEIGHT) return

        // Placement support validation for non-full / 2-tall blocks
        if (block == BlockType.OAK_DOOR) {
            if (py + 1 >= Chunk.HEIGHT || !world.getBlock(px, py - 1, pz).isSolid) return
            if (world.getBlock(px, py + 1, pz) != BlockType.AIR) return
        } else if (block == BlockType.REDSTONE || block == BlockType.REPEATER || block == BlockType.PRESSURE_PLATE) {
            if (py - 1 < 0 || !world.getBlock(px, py - 1, pz).isSolid) return
        } else if (block == BlockType.TORCH || block == BlockType.REDSTONE_TORCH) {
            // Torches cannot hang upside down from ceilings (normalY == -1)
            if (hit.normalY == -1) return
        }

        // Check if placed solid block would intersect player's body AABB
        val overlaps = if (block.isSolid) {
            val pMinX = player.posX - player.HALF_WIDTH
            val pMaxX = player.posX + player.HALF_WIDTH
            val pMinY = player.posY
            val pMaxY = player.posY + player.PLAYER_HEIGHT
            val pMinZ = player.posZ - player.HALF_WIDTH
            val pMaxZ = player.posZ + player.HALF_WIDTH

            val bMinX = px.toFloat()
            val bMaxX = px + 1.0f
            val bMinY = py.toFloat()
            val bMaxY = py + 1.0f
            val bMinZ = pz.toFloat()
            val bMaxZ = pz + 1.0f

            (pMinX < bMaxX && pMaxX > bMinX) &&
                (pMinY < bMaxY && pMaxY > bMinY) &&
                (pMinZ < bMaxZ && pMaxZ > bMinZ)
        } else {
            false
        }

        if (!overlaps && world.getBlock(px, py, pz) == BlockType.AIR) {
            world.setBlock(px, py, pz, block)
            world.redstoneEngine.onPlayerPlacedBlock(
                px, py, pz, block,
                hit.normalX, hit.normalY, hit.normalZ,
                player.yaw, player.getForwardVector(), world
            )
            onBlockPlaced?.invoke()
        }
    }

    // First-person 3D hand & held block viewmodel + 3rd-person player avatar + Cow mobs & drops
    val viewmodelRenderer = ViewmodelRenderer()
    private val playerModelRenderer = PlayerModelRenderer()
    val mobManager = MobManager()
    private val cowModelRenderer = CowModelRenderer()
    val particleSystem = ParticleSystem()
    private var currentAspect = 1.0f

    // Realistic camera view bobbing
    private var camBobTimer = 0f
    private var camBobIntensity = 0f

    @Volatile var viewportWidth = 1
    @Volatile var viewportHeight = 1
    @Volatile var touchViewWidth = 0
    @Volatile var touchViewHeight = 0
    private val invertedMvpMatrix = FloatArray(16)
    private var lastCamX = 0f
    private var lastCamY = 0f
    private var lastCamZ = 0f
    private val matrixLock = Any()

    // Callbacks to UI for haptics, container screens, item consumption, and collected drops
    var onBlockMined: (() -> Unit)? = null
    var onBlockPlaced: (() -> Unit)? = null
    var onItemCollected: ((ItemStack) -> Unit)? = null
    var onOpenChest: ((Int, Int, Int) -> Unit)? = null
    var onOpenCraftingTable: ((Int, Int, Int) -> Unit)? = null
    var onOpenFurnace: ((Int, Int, Int) -> Unit)? = null
    var onShowToast: ((String) -> Unit)? = null

    fun useHeldItemInAir(block: BlockType): Boolean {
        if (block.isFood) {
            triggerArmSwing()
            viewmodelRenderer.triggerEat()
            val forward = player.getForwardVector()
            particleSystem.spawnBlockBreak(
                player.eyeX + forward[0] * 0.55f - 0.5f,
                player.eyeY - 0.35f,
                player.eyeZ + forward[2] * 0.55f - 0.5f,
                block
            )
            onBlockPlaced?.invoke()
            onShowToast?.invoke("Nom! ${block.displayName}")
            return true
        }
        triggerArmSwing()
        return false
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        shader.initialize(useEs3)
        skyRenderer.initialize(useEs3)
        activeGraphicsApi = shader.activeGlslVersion
        textureId = TextureAtlas.loadTexture()
        steveTextureId = SteveSkin.loadTexture()
        cowTextureId = CowSkin.loadTexture()

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE) // Chunk mesher already performs hidden-face culling

        Matrix.setIdentityM(modelMatrix, 0)
        lastFrameTimeNanos = System.nanoTime()
        fpsTimer = SystemClock.uptimeMillis()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, width, height)
        currentAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, fieldOfView, currentAspect, 0.1f, 215.0f)
    }

    fun updateFov(fov: Float, width: Int, height: Int) {
        fieldOfView = fov
        if (width > 0 && height > 0) {
            viewportWidth = width
            viewportHeight = height
            currentAspect = width.toFloat() / height.toFloat()
            Matrix.perspectiveM(projectionMatrix, 0, fieldOfView, currentAspect, 0.1f, 215.0f)
        }
    }

    private fun screenRay(screenX: Float, screenY: Float, width: Int, height: Int): FloatArray? {
        val w = if (width > 0) width else if (touchViewWidth > 0) touchViewWidth else viewportWidth
        val h = if (height > 0) height else if (touchViewHeight > 0) touchViewHeight else viewportHeight
        if (w <= 0 || h <= 0) return null

        val ndcX = (2.0f * screenX) / w.toFloat() - 1.0f
        val ndcY = 1.0f - (2.0f * screenY) / h.toFloat()

        synchronized(rayLock) {
            val rayOriginX: Float
            val rayOriginY: Float
            val rayOriginZ: Float
            synchronized(matrixLock) {
                System.arraycopy(invertedMvpMatrix, 0, invMvpScratch, 0, 16)
                rayOriginX = lastCamX
                rayOriginY = lastCamY
                rayOriginZ = lastCamZ
            }

            nearPointScratch[0] = ndcX
            nearPointScratch[1] = ndcY
            farPointScratch[0] = ndcX
            farPointScratch[1] = ndcY

            Matrix.multiplyMV(unprojNearScratch, 0, invMvpScratch, 0, nearPointScratch, 0)
            Matrix.multiplyMV(unprojFarScratch, 0, invMvpScratch, 0, farPointScratch, 0)

            val nw = unprojNearScratch[3]
            val fw = unprojFarScratch[3]
            if (nw == 0f || fw == 0f) return null

            val nearX = unprojNearScratch[0] / nw
            val nearY = unprojNearScratch[1] / nw
            val nearZ = unprojNearScratch[2] / nw

            val farX = unprojFarScratch[0] / fw
            val farY = unprojFarScratch[1] / fw
            val farZ = unprojFarScratch[2] / fw

            var dirX = farX - nearX
            var dirY = farY - nearY
            var dirZ = farZ - nearZ

            val len = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ)
            if (len < 0.0001f) return null

            dirX /= len
            dirY /= len
            dirZ /= len

            rayOutScratch[0] = rayOriginX
            rayOutScratch[1] = rayOriginY
            rayOutScratch[2] = rayOriginZ
            rayOutScratch[3] = dirX
            rayOutScratch[4] = dirY
            rayOutScratch[5] = dirZ
            return rayOutScratch
        }
    }

    /**
     * Unprojects screen coordinates (x, y) into a 3D ray in world space,
     * and checks if a Cow mob was tapped before any terrain block occludes it.
     */
    fun tryHitMobFromScreen(
        screenX: Float,
        screenY: Float,
        width: Int = 0,
        height: Int = 0
    ): Boolean {
        val ray = screenRay(screenX, screenY, width, height) ?: return false
        val ox = ray[0]; val oy = ray[1]; val oz = ray[2]
        val dx = ray[3]; val dy = ray[4]; val dz = ray[5]
        val reach = if (cameraPerspective == CameraPerspective.FIRST_PERSON) 5.5f else 9.5f
        val hitboxPadding = if (currentHeldBlock.isSword) 0.22f else 0.06f
        val (cow, cowDist) = mobManager.raycastCow(
            ox, oy, oz,
            dx, dy, dz,
            maxDistance = reach,
            hitboxPadding = hitboxPadding
        ) ?: return false

        // Ensure cow is not hidden behind solid blocks
        val blockHit = world.raycast(ox, oy, oz, dx, dy, dz, maxDistance = cowDist)
        if (blockHit != null) {
            val bdx = (blockHit.hitX + 0.5f) - ox
            val bdy = (blockHit.hitY + 0.5f) - oy
            val bdz = (blockHit.hitZ + 0.5f) - oz
            val blockDist = sqrt(bdx * bdx + bdy * bdy + bdz * bdz)
            if (blockDist + 0.35f < cowDist) return false
        }

        triggerArmSwing()
        val knockbackMult = if (currentHeldBlock.isSword) 1.35f else 1.0f
        if (mobManager.hitCow(
                cow,
                player.posX,
                player.posZ,
                damage = currentHeldBlock.meleeDamage,
                knockbackMultiplier = knockbackMult,
                particleSystem = particleSystem
            )
        ) {
            onBlockMined?.invoke()
        }
        return true
    }

    /**
     * Unprojects screen coordinates (x, y) into a 3D ray in world space,
     * and performs a DDA raycast into the voxel world.
     * This provides true MCPE direct block tapping and holding!
     */
    fun raycastFromScreen(screenX: Float, screenY: Float, width: Int = 0, height: Int = 0): RaycastHit? {
        val ray = screenRay(screenX, screenY, width, height) ?: return null
        val ox = ray[0]; val oy = ray[1]; val oz = ray[2]
        val dx = ray[3]; val dy = ray[4]; val dz = ray[5]
        val reach = if (cameraPerspective == CameraPerspective.FIRST_PERSON) 6.5f else 10.5f
        return world.raycast(
            ox, oy, oz,
            dx, dy, dz,
            maxDistance = reach
        )
    }

    private var lastSyncedWorldEpoch = -1
    private var vulkanAssetsUploaded = false

    fun onVulkanSurfaceCreated(surface: android.view.Surface, width: Int, height: Int): Boolean {
        val ok = VulkanBridge.initSurface(surface, width.coerceAtLeast(1), height.coerceAtLeast(1))
        if (!ok) return false

        activeGraphicsApi = VulkanBridge.getDeviceInfo()
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        currentAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, fieldOfView, currentAspect, 0.1f, 215.0f)

        if (!vulkanAssetsUploaded) {
            VulkanBridge.uploadTextureBitmap(VulkanBridge.TEX_ATLAS, TextureAtlas.getAtlasBitmap())
            VulkanBridge.uploadTextureBitmap(VulkanBridge.TEX_STEVE, SteveSkin.getSkinBitmap())
            VulkanBridge.uploadTextureBitmap(VulkanBridge.TEX_COW, CowSkin.getSkinBitmap())
            skyRenderer.uploadStaticMeshesToVulkan()
            shader.getWireframeBuffer()?.let { wfBuf ->
                wfBuf.position(0)
                VulkanBridge.uploadStaticMesh(VulkanBridge.STATIC_WIREFRAME, wfBuf, 24 * 3)
            }
            vulkanAssetsUploaded = true
        }

        lastSyncedWorldEpoch = -1
        for (c in world.getAllChunks()) {
            c.uploadedVulkanEpoch = -1
            c.uploadedVulkanVersion = -1
        }
        Matrix.setIdentityM(modelMatrix, 0)
        lastFrameTimeNanos = System.nanoTime()
        fpsTimer = SystemClock.uptimeMillis()
        return true
    }

    fun onVulkanSurfaceChanged(width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        currentAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, fieldOfView, currentAspect, 0.1f, 215.0f)
        VulkanBridge.resizeSurface(viewportWidth, viewportHeight)
    }

    fun onVulkanSurfaceDestroyed() {
        for (c in world.getAllChunks()) {
            c.uploadedVulkanEpoch = -1
            c.uploadedVulkanVersion = -1
        }
        VulkanBridge.destroySurface()
    }

    private fun extractFrustumPlanes(m: FloatArray) {
        // Left: row3 + row0
        frustumPlanes[0] = m[3] + m[0]; frustumPlanes[1] = m[7] + m[4]; frustumPlanes[2] = m[11] + m[8]; frustumPlanes[3] = m[15] + m[12]
        // Right: row3 - row0
        frustumPlanes[4] = m[3] - m[0]; frustumPlanes[5] = m[7] - m[4]; frustumPlanes[6] = m[11] - m[8]; frustumPlanes[7] = m[15] - m[12]
        // Bottom: row3 + row1
        frustumPlanes[8] = m[3] + m[1]; frustumPlanes[9] = m[7] + m[5]; frustumPlanes[10] = m[11] + m[9]; frustumPlanes[11] = m[15] + m[13]
        // Top: row3 - row1
        frustumPlanes[12] = m[3] - m[1]; frustumPlanes[13] = m[7] - m[5]; frustumPlanes[14] = m[11] - m[9]; frustumPlanes[15] = m[15] - m[13]
        // Near: row3 + row2
        frustumPlanes[16] = m[3] + m[2]; frustumPlanes[17] = m[7] + m[6]; frustumPlanes[18] = m[11] + m[10]; frustumPlanes[19] = m[15] + m[14]
        // Far: row3 - row2
        frustumPlanes[20] = m[3] - m[2]; frustumPlanes[21] = m[7] - m[6]; frustumPlanes[22] = m[11] - m[10]; frustumPlanes[23] = m[15] - m[14]
    }

    private fun isChunkVisible(chunk: Chunk, camX: Float, camZ: Float, maxDistSq: Float): Boolean {
        val minX = chunk.chunkX * 16.0f - 0.5f
        val maxX = minX + 17.0f
        val minZ = chunk.chunkZ * 16.0f - 0.5f
        val maxZ = minZ + 17.0f

        // Horizontal distance cull against fog horizon
        val dx = when {
            camX < minX -> minX - camX
            camX > maxX -> camX - maxX
            else -> 0f
        }
        val dz = when {
            camZ < minZ -> minZ - camZ
            camZ > maxZ -> camZ - maxZ
            else -> 0f
        }
        if (dx * dx + dz * dz > maxDistSq) return false

        val minY = -0.5f
        val maxY = Chunk.HEIGHT + 0.5f

        var i = 0
        while (i < 24) {
            val a = frustumPlanes[i]
            val b = frustumPlanes[i + 1]
            val c = frustumPlanes[i + 2]
            val d = frustumPlanes[i + 3]
            val px = if (a >= 0f) maxX else minX
            val py = if (b >= 0f) maxY else minY
            val pz = if (c >= 0f) maxZ else minZ
            if (a * px + b * py + c * pz + d < 0f) return false
            i += 4
        }
        return true
    }

    private fun updateVisibleChunks(chunks: Collection<Chunk>, camX: Float, camZ: Float) {
        extractFrustumPlanes(mvpMatrix)
        visibleChunks.clear()
        val maxFogDist = renderDistanceFog + 14.0f
        val maxDistSq = maxFogDist * maxFogDist
        for (chunk in chunks) {
            if (isChunkVisible(chunk, camX, camZ, maxDistSq)) {
                visibleChunks.add(chunk)
            }
        }
    }

    private data class PreparedFrameState(
        val deltaSec: Float,
        val panoramaActive: Boolean,
        val atm: AtmosphereValues,
        val camX: Float,
        val camY: Float,
        val camZ: Float,
        val sunDirX: Float,
        val sunDirY: Float,
        val sunDirZ: Float,
        val eyeSkyL: Float,
        val eyeBlkL: Float
    )

    private fun stepSimulationAndPrepareFrame(): PreparedFrameState {
        val now = System.nanoTime()
        val rawDelta = (now - lastFrameTimeNanos) / 1_000_000_000.0f
        val deltaSec = rawDelta.coerceIn(0f, 0.1f)
        lastFrameTimeNanos = now

        totalFramesDrawn++
        frameCounter++
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - fpsTimer >= 1000) {
            fps = frameCounter
            frameCounter = 0
            fpsTimer = nowMs
        }

        if (fieldOfView != lastAppliedFov && viewportWidth > 0 && viewportHeight > 0) {
            lastAppliedFov = fieldOfView
            Matrix.perspectiveM(projectionMatrix, 0, fieldOfView, currentAspect, 0.1f, 215.0f)
        }

        val panoramaActive = isPanoramaMode

        if (panoramaActive) {
            timeOfDay = 0.25f
            panoramaAngle = (panoramaAngle + deltaSec * 0.14f) % (2.0 * Math.PI).toFloat()
            skyRenderer.update(deltaSec)
            currentRaycastHit = null
            if (isMining) stopMining()
            mobManager.update(deltaSec, world, player, particleSystem, allowPickup = false, onItemCollected = null)
        } else if (!isPaused) {
            timeOfDay = if (alwaysDayEnabled) 0.25f else (timeOfDay + deltaSec / 1200.0f) % 1.0f
            skyRenderer.update(deltaSec)

            player.update(world, deltaSec)
            playerModelRenderer.update(deltaSec, player)
            mobManager.update(deltaSec, world, player, particleSystem, allowPickup = true, onItemCollected = onItemCollected)
            world.redstoneEngine.tick(deltaSec, world, player, mobManager, particleSystem)
            world.containers.tickFurnaces(deltaSec, world)
            particleSystem.update(deltaSec, world)

            val forward = player.getForwardVector()
            val hit = world.raycast(
                player.eyeX, player.eyeY, player.eyeZ,
                forward[0], forward[1], forward[2],
                maxDistance = 6.5f
            )
            currentRaycastHit = hit

            if (isMining) {
                val targetHit = currentMiningHit
                if (targetHit != null) {
                    val currentBlock = world.getBlock(targetHit.hitX, targetHit.hitY, targetHit.hitZ)
                    val dx = (targetHit.hitX + 0.5f) - player.eyeX
                    val dy = (targetHit.hitY + 0.5f) - player.eyeY
                    val dz = (targetHit.hitZ + 0.5f) - player.eyeZ
                    val distSq = dx * dx + dy * dy + dz * dz

                    if (currentBlock != BlockType.AIR && distSq <= 7.0f * 7.0f) {
                        swingCooldown += deltaSec
                        if (swingCooldown >= 0.22f) {
                            swingCooldown = 0f
                            triggerArmSwing()
                        }

                        currentMiningTime += deltaSec
                        val speedMult = currentHeldBlock.miningSpeedMultiplierFor(currentBlock)
                        val maxDuration = (currentBlock.breakTimeSec / speedMult).coerceAtLeast(0.08f)
                        miningProgress = (currentMiningTime / maxDuration).coerceIn(0f, 1f)
                        miningStage = (miningProgress * 9.99f).toInt().coerceIn(0, 9)
                        onMiningProgress?.invoke(true, miningProgress)

                        if (miningProgress >= 1.0f) {
                            val brokenBlock = currentBlock
                            val heldTool = currentHeldBlock
                            val canHarvest = brokenBlock.canHarvestWith(heldTool)
                            val drop = brokenBlock.harvestDrop
                            if (brokenBlock == BlockType.CHEST) {
                                val spilled = world.containers.takeChestContents(targetHit.hitX, targetHit.hitY, targetHit.hitZ)
                                for (stack in spilled) {
                                    mobManager.spawnDroppedItem(
                                        stack.type,
                                        targetHit.hitX + 0.5f, targetHit.hitY + 0.5f, targetHit.hitZ + 0.5f,
                                        stack.count
                                    )
                                }
                            } else if (brokenBlock == BlockType.FURNACE || brokenBlock == BlockType.FURNACE_LIT) {
                                val spilled = world.containers.takeFurnaceContents(targetHit.hitX, targetHit.hitY, targetHit.hitZ)
                                for (stack in spilled) {
                                    mobManager.spawnDroppedItem(
                                        stack.type,
                                        targetHit.hitX + 0.5f, targetHit.hitY + 0.5f, targetHit.hitZ + 0.5f,
                                        stack.count
                                    )
                                }
                            }
                            world.setBlock(targetHit.hitX, targetHit.hitY, targetHit.hitZ, BlockType.AIR)
                            particleSystem.spawnBlockBreak(targetHit.hitX.toFloat(), targetHit.hitY.toFloat(), targetHit.hitZ.toFloat(), brokenBlock)
                            if (drop != BlockType.AIR && canHarvest) {
                                mobManager.spawnDroppedItem(drop, targetHit.hitX + 0.5f, targetHit.hitY + 0.5f, targetHit.hitZ + 0.5f)
                            } else if (!canHarvest && brokenBlock.requiredPickaxeTier > 0) {
                                val tierName = when (brokenBlock.requiredPickaxeTier) {
                                    1 -> "Wooden"
                                    2 -> "Stone"
                                    else -> "Iron"
                                }
                                onShowToast?.invoke("Requires $tierName Pickaxe!")
                            }
                            if ((brokenBlock == BlockType.OAK_LEAVES || brokenBlock == BlockType.DARK_OAK_LEAVES) &&
                                kotlin.random.Random.nextFloat() < 0.15f
                            ) {
                                mobManager.spawnDroppedItem(
                                    BlockType.APPLE,
                                    targetHit.hitX + 0.5f, targetHit.hitY + 0.5f, targetHit.hitZ + 0.5f
                                )
                            }
                            onBlockMined?.invoke()
                            stopMining()
                        }
                    } else {
                        stopMining()
                    }
                } else {
                    stopMining()
                }
            }
        }

        val atm = calculateAtmosphere()

        val camX: Float
        val camY: Float
        val camZ: Float

        if (panoramaActive) {
            val centerX = 8.0f
            val centerZ = 8.0f
            val orbitRadius = 15.0f
            camX = centerX + sin(panoramaAngle) * orbitRadius
            camZ = centerZ + cos(panoramaAngle) * orbitRadius
            val surfaceAtCam = world.getTopSolidBlockY(camX.toInt(), camZ.toInt()).toFloat()
            camY = maxOf(surfaceAtCam + 10.5f, 34.0f)

            val lookTargetY = world.getTopSolidBlockY(8, 8).toFloat().coerceIn(20.0f, 28.0f)
            Matrix.setLookAtM(
                viewMatrix, 0,
                camX, camY, camZ,
                centerX, lookTargetY, centerZ,
                0f, 1f, 0f
            )
        } else {
            val forward = player.getForwardVector()
            val perspective = cameraPerspective

            if (perspective == CameraPerspective.FIRST_PERSON) {
                val horizSpeedSq = player.velX * player.velX + player.velZ * player.velZ
                val isMovingOnGround = viewBobbingEnabled && horizSpeedSq > 0.05f && player.isOnGround && !player.isFlying

                val targetIntensity = if (isMovingOnGround) 1.0f else 0.0f
                camBobIntensity += (targetIntensity - camBobIntensity) * (deltaSec * 8.0f).coerceIn(0f, 1f)

                if (camBobIntensity > 0.005f) {
                    val speed = sqrt(horizSpeedSq).coerceIn(1.0f, 7.5f)
                    camBobTimer += deltaSec * speed * 1.8f
                }

                val rightVec = player.getRightVector()
                val stepDip = -kotlin.math.abs(cos(camBobTimer)) * 0.032f * camBobIntensity
                val stepSway = sin(camBobTimer) * 0.018f * camBobIntensity
                val rollAngle = sin(camBobTimer) * 0.0075f * camBobIntensity

                camX = player.eyeX + rightVec[0] * stepSway
                camY = player.eyeY + stepDip
                camZ = player.eyeZ + rightVec[2] * stepSway

                val upX = -sin(rollAngle) * rightVec[0]
                val upY = cos(rollAngle)
                val upZ = -sin(rollAngle) * rightVec[2]

                Matrix.setLookAtM(
                    viewMatrix, 0,
                    camX, camY, camZ,
                    camX + forward[0], camY + forward[1], camZ + forward[2],
                    upX, upY, upZ
                )
            } else {
                val dirSign = if (perspective == CameraPerspective.THIRD_PERSON_BACK) -1f else 1f
                val rayX = forward[0] * dirSign
                val rayY = forward[1] * dirSign
                val rayZ = forward[2] * dirSign

                val maxOrbitDist = 3.8f
                val camCollision = world.raycast(
                    player.eyeX, player.eyeY, player.eyeZ,
                    rayX, rayY, rayZ,
                    maxDistance = maxOrbitDist
                )
                val safeDist = if (camCollision != null) {
                    val dx = (camCollision.hitX + 0.5f) - player.eyeX
                    val dy = (camCollision.hitY + 0.5f) - player.eyeY
                    val dz = (camCollision.hitZ + 0.5f) - player.eyeZ
                    (sqrt(dx * dx + dy * dy + dz * dz) - 0.6f).coerceIn(0.75f, maxOrbitDist)
                } else {
                    maxOrbitDist
                }

                camX = player.eyeX + rayX * safeDist
                camY = (player.eyeY + 0.25f + rayY * safeDist).coerceAtLeast(player.posY + 0.35f)
                camZ = player.eyeZ + rayZ * safeDist

                Matrix.setLookAtM(
                    viewMatrix, 0,
                    camX, camY, camZ,
                    player.eyeX, player.eyeY - 0.1f, player.eyeZ,
                    0f, 1f, 0f
                )
            }
        }

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        synchronized(matrixLock) {
            Matrix.invertM(invertedMvpMatrix, 0, mvpMatrix, 0)
            lastCamX = camX
            lastCamY = camY
            lastCamZ = camZ
        }

        val sunAngle = (timeOfDay * 2.0 * PI).toFloat()
        val sunDirX = cos(sunAngle)
        val sunDirY = sin(sunAngle)
        val sunDirZ = 0.22f

        world.ensureLightingReady()
        val maxRebuildThisFrame = when {
            totalFramesDrawn <= 1L -> 0
            totalFramesDrawn == 2L -> 1
            else -> 3
        }
        var rebuilt = 0
        if (maxRebuildThisFrame > 0) {
            val dirtyChunks = world.getAllChunks().filter { it.isDirty }
            if (dirtyChunks.isNotEmpty()) {
                val refChunkX = (camX / Chunk.WIDTH).toInt()
                val refChunkZ = (camZ / Chunk.DEPTH).toInt()
                val sorted = dirtyChunks.sortedBy { chunk ->
                    val dx = chunk.chunkX - refChunkX
                    val dz = chunk.chunkZ - refChunkZ
                    dx * dx + dz * dz
                }
                for (chunk in sorted) {
                    chunk.buildMesh(world)
                    rebuilt++
                    if (rebuilt >= maxRebuildThisFrame) break
                }
            }
        }

        val eyeWx = floor(player.eyeX.toDouble()).toInt()
        val eyeWy = floor(player.eyeY.toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
        val eyeWz = floor(player.eyeZ.toDouble()).toInt()
        val eyeSkyL = world.getSkyLight(eyeWx, eyeWy, eyeWz) / 15f
        val eyeBlkL = world.getBlockLight(eyeWx, eyeWy, eyeWz) / 15f

        return PreparedFrameState(
            deltaSec = deltaSec,
            panoramaActive = panoramaActive,
            atm = atm,
            camX = camX,
            camY = camY,
            camZ = camZ,
            sunDirX = sunDirX,
            sunDirY = sunDirY,
            sunDirZ = sunDirZ,
            eyeSkyL = eyeSkyL,
            eyeBlkL = eyeBlkL
        )
    }

    fun renderFrameVulkan(): Boolean {
        val st = stepSimulationAndPrepareFrame()
        val atm = st.atm

        val epoch = world.worldEpoch
        if (epoch != lastSyncedWorldEpoch) {
            VulkanBridge.clearChunkMeshes()
            lastSyncedWorldEpoch = epoch
        }

        if (!VulkanBridge.beginFrame(atm.skyR, atm.skyG, atm.skyB)) {
            return false
        }

        // Sync only chunks whose version or world epoch actually changed (zero JNI overhead on steady frames)
        val chunks = world.getAllChunks()
        for (chunk in chunks) {
            val ver = chunk.meshVersion
            if (ver > 0 && (chunk.uploadedVulkanEpoch != epoch || chunk.uploadedVulkanVersion != ver)) {
                if (!VulkanBridge.hasChunkMeshVersion(chunk.chunkX, chunk.chunkZ, false, ver)) {
                    VulkanBridge.uploadChunkMesh(
                        chunk.chunkX, chunk.chunkZ, false, ver,
                        chunk.opaqueBuffer, chunk.opaqueVertexCount * Chunk.FLOATS_PER_VERTEX
                    )
                }
                if (!VulkanBridge.hasChunkMeshVersion(chunk.chunkX, chunk.chunkZ, true, ver)) {
                    VulkanBridge.uploadChunkMesh(
                        chunk.chunkX, chunk.chunkZ, true, ver,
                        chunk.translucentBuffer, chunk.translucentVertexCount * Chunk.FLOATS_PER_VERTEX
                    )
                }
                chunk.uploadedVulkanEpoch = epoch
                chunk.uploadedVulkanVersion = ver
            }
        }

        updateVisibleChunks(chunks, st.camX, st.camZ)

        // Pass 0: Sky Bodies
        skyRenderer.renderSkyBodiesVulkan(
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camY = st.camY,
            camZ = st.camZ,
            sunDirX = st.sunDirX,
            sunDirY = st.sunDirY,
            sunDirZ = st.sunDirZ,
            timeOfDay = timeOfDay
        )

        // Pass 1: Opaque Voxels (frustum + distance culled)
        VulkanBridge.bindPipeline(VulkanBridge.PIPE_VOXEL_OPAQUE)
        VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)
        VulkanBridge.pushSceneUBO(
            st.camX, st.camY, st.camZ, atm.skyIntensity,
            atm.sunR, atm.sunG, atm.sunB, renderDistanceFog * 0.4f,
            atm.ambR, atm.ambG, atm.ambB, renderDistanceFog,
            atm.skyR, atm.skyG, atm.skyB, 1.0f
        )
        VulkanBridge.setPushConstants(
            mvpMatrix,
            st.sunDirX, st.sunDirY, st.sunDirZ, 0.0f
        )
        for (i in 0 until visibleChunks.size) {
            val chunk = visibleChunks[i]
            if (chunk.opaqueVertexCount > 0) {
                VulkanBridge.drawChunk(chunk.chunkX, chunk.chunkZ, false)
            }
        }

        // Pass 2: Exact Hitbox Cracks & Selection Wireframe
        if (isMining) {
            currentMiningHit?.let { target ->
                val hb = target.hitBox
                Matrix.translateM(
                    tempMatrix, 0, mvpMatrix, 0,
                    target.hitX + hb.minX,
                    target.hitY + hb.minY,
                    target.hitZ + hb.minZ
                )
                Matrix.scaleM(
                    tempMatrix, 0,
                    (hb.maxX - hb.minX).coerceAtLeast(0.05f),
                    (hb.maxY - hb.minY).coerceAtLeast(0.05f),
                    (hb.maxZ - hb.minZ).coerceAtLeast(0.05f)
                )
                shader.buildBreakingCrackEntityVertices(miningStage)?.let { crackBuf ->
                    VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_TRANSLUCENT)
                    VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)
                    VulkanBridge.pushSceneUBO(
                        st.camX, st.camY, st.camZ, 1.0f,
                        0f, 0f, 0f, 9999f,
                        1f, 1f, 1f, 10000f,
                        atm.skyR, atm.skyG, atm.skyB, 1.0f
                    )
                    VulkanBridge.setPushConstants(
                        tempMatrix,
                        0f, 1f, 0f, 1.0f,
                        1.0f, 0.0f, 0f, 0f
                    )
                    VulkanBridge.drawDynamic(crackBuf, 36 * Chunk.ENTITY_FLOATS_PER_VERTEX, 36)
                }

                VulkanBridge.bindPipeline(VulkanBridge.PIPE_WIREFRAME)
                VulkanBridge.setPushConstants(tempMatrix, 0.0f, 0.0f, 0.0f, 0.68f)
                VulkanBridge.drawStatic(VulkanBridge.STATIC_WIREFRAME, 24)
            }
        }

        // Pass 2.5: Cow Mobs, Dropped Items, Primed TNT, Particles
        sunDirScratch[0] = st.sunDirX; sunDirScratch[1] = st.sunDirY; sunDirScratch[2] = st.sunDirZ
        sunColorScratch[0] = atm.sunR; sunColorScratch[1] = atm.sunG; sunColorScratch[2] = atm.sunB
        ambColorScratch[0] = atm.ambR; ambColorScratch[1] = atm.ambG; ambColorScratch[2] = atm.ambB
        fogColorScratch[0] = atm.skyR; fogColorScratch[1] = atm.skyG; fogColorScratch[2] = atm.skyB
        val sunDirArr = sunDirScratch
        val sunColorArr = sunColorScratch
        val ambColorArr = ambColorScratch
        val fogColorArr = fogColorScratch

        cowModelRenderer.renderCowsVulkan(
            world = world,
            cows = mobManager.cows,
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camY = st.camY,
            camZ = st.camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = atm.skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )
        cowModelRenderer.renderDroppedItemsVulkan(
            world = world,
            items = mobManager.droppedItems,
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camY = st.camY,
            camZ = st.camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = atm.skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )
        cowModelRenderer.renderPrimedTntsVulkan(
            world = world,
            tnts = world.redstoneEngine.primedTnts,
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camY = st.camY,
            camZ = st.camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = atm.skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )
        particleSystem.renderVulkan(
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camY = st.camY,
            camZ = st.camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = atm.skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog,
            skyLightNorm = st.eyeSkyL,
            blockLightNorm = st.eyeBlkL
        )

        // Pass 2.8: Volumetric 3D Clouds
        skyRenderer.renderCloudsVulkan(
            vpMatrix = mvpMatrix,
            camX = st.camX,
            camZ = st.camZ,
            skyR = atm.skyR,
            skyG = atm.skyG,
            skyB = atm.skyB,
            timeOfDay = timeOfDay
        )

        // Pass 3: Translucent Voxels (Water, Glass)
        VulkanBridge.bindPipeline(VulkanBridge.PIPE_VOXEL_TRANSLUCENT)
        VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)
        VulkanBridge.pushSceneUBO(
            st.camX, st.camY, st.camZ, atm.skyIntensity,
            atm.sunR, atm.sunG, atm.sunB, renderDistanceFog * 0.4f,
            atm.ambR, atm.ambG, atm.ambB, renderDistanceFog,
            atm.skyR, atm.skyG, atm.skyB, 0.88f
        )
        VulkanBridge.setPushConstants(
            mvpMatrix,
            st.sunDirX, st.sunDirY, st.sunDirZ, 0.0f
        )
        for (i in 0 until visibleChunks.size) {
            val chunk = visibleChunks[i]
            if (chunk.translucentVertexCount > 0) {
                VulkanBridge.drawChunk(chunk.chunkX, chunk.chunkZ, true)
            }
        }

        // Pass 4: First-Person POV Hand / Held Block or Third-Person Steve
        if (!st.panoramaActive) {
            if (cameraPerspective == CameraPerspective.FIRST_PERSON) {
                val isMoving = viewBobbingEnabled &&
                    (player.velX * player.velX + player.velZ * player.velZ) > 0.05f &&
                    player.isOnGround && !player.isFlying
                viewmodelRenderer.update(st.deltaSec, isMoving)
                viewmodelRenderer.renderVulkan(
                    heldBlock = currentHeldBlock,
                    aspect = currentAspect,
                    sunColor = sunColorArr,
                    ambColor = ambColorArr,
                    skyLightNorm = st.eyeSkyL,
                    blockLightNorm = st.eyeBlkL,
                    skyIntensity = atm.skyIntensity
                )
            } else {
                playerModelRenderer.renderVulkan(
                    world = world,
                    heldBlock = currentHeldBlock,
                    vpMatrix = mvpMatrix,
                    player = player,
                    camX = st.camX,
                    camY = st.camY,
                    camZ = st.camZ,
                    sunDir = sunDirArr,
                    sunColor = sunColorArr,
                    ambColor = ambColorArr,
                    skyIntensity = atm.skyIntensity,
                    fogColor = fogColorArr,
                    fogEnd = renderDistanceFog
                )
            }
        }

        VulkanBridge.endFrame()
        return true
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = stepSimulationAndPrepareFrame()
        val deltaSec = st.deltaSec
        val panoramaActive = st.panoramaActive
        val atm = st.atm
        val skyR = atm.skyR
        val skyG = atm.skyG
        val skyB = atm.skyB
        val sunR = atm.sunR
        val sunG = atm.sunG
        val sunB = atm.sunB
        val ambR = atm.ambR
        val ambG = atm.ambG
        val ambB = atm.ambB
        val skyIntensity = atm.skyIntensity
        val camX = st.camX
        val camY = st.camY
        val camZ = st.camZ
        val sunDirX = st.sunDirX
        val sunDirY = st.sunDirY
        val sunDirZ = st.sunDirZ
        val eyeSkyL = st.eyeSkyL
        val eyeBlkL = st.eyeBlkL

        // Clear screen with atmospheric sky color
        GLES20.glClearColor(skyR, skyG, skyB, 1.0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // ---------------- PASS 0: CELESTIAL SKY (SUN, MOON, STARS) ----------------
        skyRenderer.renderSkyBodies(
            vpMatrix = mvpMatrix,
            camX = camX,
            camY = camY,
            camZ = camZ,
            sunDirX = sunDirX,
            sunDirY = sunDirY,
            sunDirZ = sunDirZ,
            timeOfDay = timeOfDay,
            atlasTextureId = textureId
        )

        // ---------------- PASS 1: OPAQUE VOXELS ----------------
        GLES20.glUseProgram(shader.programId)
        GLES20.glUniformMatrix4fv(shader.uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(shader.uCameraPosLoc, camX, camY, camZ)
        GLES20.glUniform3f(shader.uSunDirLoc, sunDirX, sunDirY, sunDirZ)
        GLES20.glUniform3f(shader.uSunColorLoc, sunR, sunG, sunB)
        GLES20.glUniform3f(shader.uAmbientColorLoc, ambR, ambG, ambB)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, skyR, skyG, skyB)
        GLES20.glUniform1f(shader.uFogStartLoc, renderDistanceFog * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, renderDistanceFog)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        val allChunks = world.getAllChunks()
        updateVisibleChunks(allChunks, camX, camZ)

        for (i in 0 until visibleChunks.size) {
            val chunk = visibleChunks[i]
            val buf = chunk.opaqueBuffer ?: continue
            val count = chunk.opaqueVertexCount
            if (count <= 0) continue

            drawChunkBuffer(buf, count)
        }

        // ---------------- PASS 2: EXACT HITBOX CRACKS & OUTLINE ----------------
        if (isMining) {
            currentMiningHit?.let { target ->
                val hb = target.hitBox
                Matrix.translateM(
                    tempMatrix, 0, mvpMatrix, 0,
                    target.hitX + hb.minX,
                    target.hitY + hb.minY,
                    target.hitZ + hb.minZ
                )
                Matrix.scaleM(
                    tempMatrix, 0,
                    (hb.maxX - hb.minX).coerceAtLeast(0.05f),
                    (hb.maxY - hb.minY).coerceAtLeast(0.05f),
                    (hb.maxZ - hb.minZ).coerceAtLeast(0.05f)
                )
                shader.drawBreakingCracks(tempMatrix, textureId, miningStage)
                shader.drawSelectionBox(tempMatrix)
            }
        }

        // ---------------- PASS 2.5: COW MOBS, DROPPED ITEMS, PRIMED TNT & PARTICLES ----------------
        sunDirScratch[0] = sunDirX; sunDirScratch[1] = sunDirY; sunDirScratch[2] = sunDirZ
        sunColorScratch[0] = sunR; sunColorScratch[1] = sunG; sunColorScratch[2] = sunB
        ambColorScratch[0] = ambR; ambColorScratch[1] = ambG; ambColorScratch[2] = ambB
        fogColorScratch[0] = skyR; fogColorScratch[1] = skyG; fogColorScratch[2] = skyB
        val sunDirArr = sunDirScratch
        val sunColorArr = sunColorScratch
        val ambColorArr = ambColorScratch
        val fogColorArr = fogColorScratch

        cowModelRenderer.renderCows(
            shader = shader,
            world = world,
            cowTextureId = cowTextureId,
            cows = mobManager.cows,
            vpMatrix = mvpMatrix,
            camX = camX,
            camY = camY,
            camZ = camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )
        cowModelRenderer.renderDroppedItems(
            shader = shader,
            world = world,
            blockTextureId = textureId,
            items = mobManager.droppedItems,
            vpMatrix = mvpMatrix,
            camX = camX,
            camY = camY,
            camZ = camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )
        cowModelRenderer.renderPrimedTnts(
            shader = shader,
            world = world,
            blockTextureId = textureId,
            tnts = world.redstoneEngine.primedTnts,
            vpMatrix = mvpMatrix,
            camX = camX,
            camY = camY,
            camZ = camZ,
            sunDir = sunDirArr,
            sunColor = sunColorArr,
            ambColor = ambColorArr,
            skyIntensity = skyIntensity,
            fogColor = fogColorArr,
            fogEnd = renderDistanceFog
        )

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniformMatrix4fv(shader.uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(shader.uCameraPosLoc, camX, camY, camZ)
        GLES20.glUniform3f(shader.uSunDirLoc, sunDirX, sunDirY, sunDirZ)
        GLES20.glUniform3f(shader.uSunColorLoc, sunR, sunG, sunB)
        GLES20.glUniform3f(shader.uAmbientColorLoc, ambR, ambG, ambB)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, skyR, skyG, skyB)
        GLES20.glUniform1f(shader.uFogStartLoc, renderDistanceFog * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, renderDistanceFog)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)
        particleSystem.render(shader, eyeSkyL, eyeBlkL)

        // ---------------- PASS 2.8: VOLUMETRIC 3D MINECRAFT CLOUDS ----------------
        skyRenderer.renderClouds(
            vpMatrix = mvpMatrix,
            camX = camX,
            camZ = camZ,
            skyR = skyR,
            skyG = skyG,
            skyB = skyB,
            timeOfDay = timeOfDay
        )

        // ---------------- PASS 3: TRANSLUCENT VOXELS (WATER, GLASS) ----------------
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 0.88f)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        for (i in 0 until visibleChunks.size) {
            val chunk = visibleChunks[i]
            val buf = chunk.translucentBuffer ?: continue
            val count = chunk.translucentVertexCount
            if (count <= 0) continue

            drawChunkBuffer(buf, count)
        }

        GLES20.glDisable(GLES20.GL_BLEND)

        // ---------------- PASS 4: FIRST-PERSON POV HAND / HELD BLOCK OR THIRD-PERSON STEVE ----------------
        if (!panoramaActive) {
            if (cameraPerspective == CameraPerspective.FIRST_PERSON) {
                val isMoving = viewBobbingEnabled &&
                    (player.velX * player.velX + player.velZ * player.velZ) > 0.05f &&
                    player.isOnGround && !player.isFlying
                viewmodelRenderer.update(deltaSec, isMoving)
                viewmodelRenderer.render(
                    shader = shader,
                    blockTextureId = textureId,
                    steveTextureId = steveTextureId,
                    heldBlock = currentHeldBlock,
                    aspect = currentAspect,
                    sunDir = sunDirArr,
                    sunColor = sunColorArr,
                    ambColor = ambColorArr,
                    skyLightNorm = eyeSkyL,
                    blockLightNorm = eyeBlkL,
                    skyIntensity = skyIntensity
                )
            } else {
                playerModelRenderer.render(
                    shader = shader,
                    world = world,
                    steveTextureId = steveTextureId,
                    blockTextureId = textureId,
                    heldBlock = currentHeldBlock,
                    vpMatrix = mvpMatrix,
                    player = player,
                    camX = camX,
                    camY = camY,
                    camZ = camZ,
                    sunDir = sunDirArr,
                    sunColor = sunColorArr,
                    ambColor = ambColorArr,
                    skyIntensity = skyIntensity,
                    fogColor = fogColorArr,
                    fogEnd = renderDistanceFog
                )
            }
        }
    }

    private fun drawChunkBuffer(buffer: java.nio.FloatBuffer, count: Int) {
        val stride = Chunk.FLOATS_PER_VERTEX * 4 // 11 floats * 4 bytes = 44 bytes

        buffer.position(0)
        GLES20.glEnableVertexAttribArray(shader.aPositionLoc)
        GLES20.glVertexAttribPointer(shader.aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(shader.aNormalLoc)
        GLES20.glVertexAttribPointer(shader.aNormalLoc, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(6)
        GLES20.glEnableVertexAttribArray(shader.aTexCoordLoc)
        GLES20.glVertexAttribPointer(shader.aTexCoordLoc, 2, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(8)
        GLES20.glEnableVertexAttribArray(shader.aAOLoc)
        GLES20.glVertexAttribPointer(shader.aAOLoc, 1, GLES20.GL_FLOAT, false, stride, buffer)

        if (shader.aLightLoc >= 0) {
            buffer.position(9)
            GLES20.glEnableVertexAttribArray(shader.aLightLoc)
            GLES20.glVertexAttribPointer(shader.aLightLoc, 2, GLES20.GL_FLOAT, false, stride, buffer)
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)

        GLES20.glDisableVertexAttribArray(shader.aPositionLoc)
        GLES20.glDisableVertexAttribArray(shader.aNormalLoc)
        GLES20.glDisableVertexAttribArray(shader.aTexCoordLoc)
        GLES20.glDisableVertexAttribArray(shader.aAOLoc)
        if (shader.aLightLoc >= 0) {
            GLES20.glDisableVertexAttribArray(shader.aLightLoc)
        }
    }

    private data class AtmosphereValues(
        val skyR: Float, val skyG: Float, val skyB: Float,
        val sunR: Float, val sunG: Float, val sunB: Float,
        val ambR: Float, val ambG: Float, val ambB: Float,
        val skyIntensity: Float
    )

    private fun lerpAtm(a: AtmosphereValues, b: AtmosphereValues, t: Float): AtmosphereValues {
        val k = t.coerceIn(0f, 1f)
        fun mix(x: Float, y: Float) = x + (y - x) * k
        return AtmosphereValues(
            mix(a.skyR, b.skyR), mix(a.skyG, b.skyG), mix(a.skyB, b.skyB),
            mix(a.sunR, b.sunR), mix(a.sunG, b.sunG), mix(a.sunB, b.sunB),
            mix(a.ambR, b.ambR), mix(a.ambG, b.ambG), mix(a.ambB, b.ambB),
            mix(a.skyIntensity, b.skyIntensity)
        )
    }

    private fun calculateAtmosphere(): AtmosphereValues {
        // 20-minute cycle:
        // 0.00 = Sunrise, 0.25 = Noon (10 min Day: 0.00..0.50)
        // 0.50 = Sunset, 0.75 = Midnight (10 min Night: 0.50..1.00)
        val sunrise = AtmosphereValues(
            0.78f, 0.56f, 0.64f,
            0.96f, 0.68f, 0.42f,
            0.40f, 0.35f, 0.44f,
            0.72f
        )
        val day = AtmosphereValues(
            0.46f, 0.70f, 0.96f,
            0.96f, 0.94f, 0.86f,
            0.48f, 0.51f, 0.55f,
            1.00f
        )
        val sunset = AtmosphereValues(
            0.84f, 0.46f, 0.34f,
            0.96f, 0.52f, 0.28f,
            0.35f, 0.29f, 0.36f,
            0.66f
        )
        val night = AtmosphereValues(
            0.04f, 0.06f, 0.14f,
            0.16f, 0.21f, 0.38f,
            0.14f, 0.17f, 0.26f,
            0.22f
        )

        val t = timeOfDay.coerceIn(0f, 1f)
        return when {
            t < 0.08f -> lerpAtm(sunrise, day, t / 0.08f)
            t < 0.42f -> day
            t < 0.50f -> lerpAtm(day, sunset, (t - 0.42f) / 0.08f)
            t < 0.58f -> lerpAtm(sunset, night, (t - 0.50f) / 0.08f)
            t < 0.92f -> night
            else -> lerpAtm(night, sunrise, (t - 0.92f) / 0.08f)
        }
    }
}
