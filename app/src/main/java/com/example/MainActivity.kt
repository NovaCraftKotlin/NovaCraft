package com.example

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.game.engine.BlockType
import com.example.game.engine.CameraPerspective
import com.example.game.engine.CowSkin
import com.example.game.engine.GameRenderer
import com.example.game.engine.GraphicsQuality
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import com.example.game.engine.Player
import com.example.game.engine.SteveSkin
import com.example.game.engine.TextureAtlas
import com.example.game.engine.VoxelWorld
import com.example.game.engine.VulkanBridge
import com.example.game.engine.VulkanGameSurfaceView
import com.example.game.engine.WorldSaveData
import com.example.game.engine.WorldSaveManager
import com.example.game.ui.AstaraSplashScreen
import com.example.game.ui.ChestDialog
import com.example.game.ui.CraftingTableDialog
import com.example.game.ui.CreateWorldScreen
import com.example.game.ui.CreativeInventoryDialog
import com.example.game.ui.FurnaceDialog
import com.example.game.ui.GameControlsOverlay
import com.example.game.ui.GamePauseDialog
import com.example.game.ui.GameSettingsDialog
import com.example.game.ui.InventorySlotRef
import com.example.game.ui.MainMenuScreen
import com.example.game.ui.WorldLoadMode
import com.example.game.ui.WorldLoadingScreen
import com.example.game.ui.WorldsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    SPLASH,
    MAIN_MENU,
    WORLDS,
    CREATE_WORLD,
    IN_GAME
}

/**
 * Main Activity for NovaCraft.
 * Features:
 * - Persistent Worlds System with Auto-Save
 * - Bedrock Create World Screen (Flat vs Infinite, seed input)
 * - Category-tabbed Creative Inventory Dialog
 * - Continuous OpenGL ES 2.0 Voxel Renderer Loop
 */
class MainActivity : ComponentActivity() {

    private lateinit var world: VoxelWorld
    private lateinit var player: Player
    private lateinit var renderer: GameRenderer
    private var onActivityPauseSave: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 1. Initialize Engine without blocking the main thread on world generation
        world = VoxelWorld(deferGeneration = true)

        // 2. Initialize Player
        player = Player(posX = 0f, posY = 36f, posZ = 0f).apply {
            isFlying = false
            isOnGround = true
        }

        // 3. Detect Vulkan native backend & OpenGL ES 3.0 fallback support
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val supportsEs3 = (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000
        val vulkanFeature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) ||
                packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        } else {
            false
        }
        val vulkanAvailable = vulkanFeature && VulkanBridge.isAvailable()

        renderer = GameRenderer(world, player, useEs3 = supportsEs3)
        if (vulkanAvailable) {
            renderer.activeGraphicsApi = VulkanBridge.getDeviceInfo()
        }

        val startupProgress = MutableStateFlow(0.08f)
        val startupStatus = MutableStateFlow("Starting NovaCraft engine...")
        val startupReady = MutableStateFlow(false)

        // Preload texture atlases and initial world off the main thread while Astara Studios splash shows
        lifecycleScope.launch(Dispatchers.Default) {
            startupStatus.value = "Loading block & item atlas..."
            startupProgress.value = 0.25f
            TextureAtlas.preload()

            startupStatus.value = "Loading character & mob skins..."
            startupProgress.value = 0.45f
            SteveSkin.preload()
            CowSkin.preload()

            startupStatus.value = "Preparing voxel world engine..."
            startupProgress.value = 0.68f
            world.generateWorld()
            renderer.mobManager.spawnInitialCows(world)
            if (renderer.isPanoramaMode) {
                val topY = world.getTopSolidBlockY(0, 0).toFloat()
                player.posY = topY + 1.0f
            }

            startupStatus.value = "Building initial chunk meshes..."
            world.buildDirtyChunksWithProgress { done, total ->
                startupProgress.value = 0.70f + 0.28f * (done.toFloat() / total.coerceAtLeast(1))
            }

            startupStatus.value = "Ready!"
            startupProgress.value = 1.0f
            startupReady.value = true
        }

        // 4. Setup Haptic Feedback
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        setContent {
            MyApplicationTheme {
                NovaCraftApp(
                    world = world,
                    player = player,
                    renderer = renderer,
                    useVulkan = vulkanAvailable,
                    useEs3 = supportsEs3,
                    vulkanFeature = vulkanFeature,
                    startupProgressFlow = startupProgress,
                    startupStatusFlow = startupStatus,
                    startupReadyFlow = startupReady,
                    onVibrate = { durationMs ->
                        vibrator?.let { v ->
                            if (v.hasVibrator()) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    v.vibrate(
                                        VibrationEffect.createOneShot(
                                            durationMs,
                                            VibrationEffect.DEFAULT_AMPLITUDE
                                        )
                                    )
                                } else {
                                    @Suppress("DEPRECATION")
                                    v.vibrate(durationMs)
                                }
                            }
                        }
                    },
                    onRegisterSaveHook = { saveCallback ->
                        onActivityPauseSave = saveCallback
                    }
                )
            }
        }
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onResume() {
        super.onResume()
        window.decorView.post { hideSystemBars() }
    }

    override fun onPause() {
        super.onPause()
        onActivityPauseSave?.invoke()
    }
}

@Composable
fun NovaCraftApp(
    world: VoxelWorld,
    player: Player,
    renderer: GameRenderer,
    useVulkan: Boolean = true,
    useEs3: Boolean = false,
    vulkanFeature: Boolean = false,
    startupProgressFlow: StateFlow<Float> = MutableStateFlow(1f),
    startupStatusFlow: StateFlow<String> = MutableStateFlow("Ready!"),
    startupReadyFlow: StateFlow<Boolean> = MutableStateFlow(true),
    onVibrate: (Long) -> Unit,
    onRegisterSaveHook: ((() -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var activeVulkanMode by remember { mutableStateOf(useVulkan) }
    var vulkanSurfaceViewRef by remember { mutableStateOf<VulkanGameSurfaceView?>(null) }
    var glSurfaceViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

    // Screen navigation & Loading states
    var currentScreen by remember { mutableStateOf(AppScreen.SPLASH) }
    var worldLoadMode by remember { mutableStateOf<WorldLoadMode?>(null) }
    var worldLoadName by remember { mutableStateOf("") }
    var worldLoadProgress by remember { mutableFloatStateOf(0f) }
    var worldLoadStage by remember { mutableStateOf("") }

    val rawStartupProgress by startupProgressFlow.collectAsState()
    val startupStatusText by startupStatusFlow.collectAsState()

    // Active world state
    var activeWorldData by remember { mutableStateOf<WorldSaveData?>(null) }

    // Hotbar state (9 slots) & Backpack inventory state (27 slots)
    var hotbarSlots by remember { mutableStateOf(List(9) { ItemStack.EMPTY }) }
    var mainInventorySlots by remember { mutableStateOf(List(27) { ItemStack.EMPTY }) }
    var selectedSlotIndex by remember { mutableIntStateOf(0) }

    // Dialogs, functional block UIs, & transient pickup banner
    var showInventoryDialog by remember { mutableStateOf(false) }
    var showPauseMenu by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var openChestCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var openCraftingCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var openFurnaceCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var pickupToast by remember { mutableStateOf<String?>(null) }
    var pickupToastNonce by remember { mutableIntStateOf(0) }

    // Game & MCPE Settings preferences
    var fov by remember { mutableFloatStateOf(70f) }
    var sensitivity by remember { mutableFloatStateOf(1.2f) }
    var fogDistance by remember { mutableFloatStateOf(55f) }
    var hapticsEnabled by remember { mutableStateOf(true) }
    var invertYAxis by remember { mutableStateOf(false) }
    var autoJumpEnabled by remember { mutableStateOf(true) }
    var viewBobbingEnabled by remember { mutableStateOf(true) }
    var alwaysDayEnabled by remember { mutableStateOf(false) }
    var cameraPerspective by remember { mutableStateOf(CameraPerspective.FIRST_PERSON) }
    var graphicsQuality by remember { mutableStateOf(GraphicsQuality.BALANCED) }

    LaunchedEffect(Unit) {
        if (currentScreen == AppScreen.SPLASH) {
            delay(1750L)
            startupReadyFlow.first { it }
            currentScreen = AppScreen.MAIN_MENU
        }
    }

    LaunchedEffect(graphicsQuality, vulkanSurfaceViewRef, glSurfaceViewRef, activeVulkanMode) {
        val scale = graphicsQuality.resolutionScale
        vulkanSurfaceViewRef?.resolutionScale = scale
        glSurfaceViewRef?.let { gl ->
            val w = gl.width
            val h = gl.height
            if (w > 0 && h > 0) {
                renderer.touchViewWidth = w
                renderer.touchViewHeight = h
                if (scale >= 0.99f) {
                    gl.holder.setSizeFromLayout()
                } else {
                    gl.holder.setFixedSize(
                        (w * scale).toInt().coerceAtLeast(320),
                        (h * scale).toInt().coerceAtLeast(240)
                    )
                }
            }
        }
    }

    // Helper to persist current world data
    fun saveCurrentWorld() {
        val current = activeWorldData ?: return
        val updated = current.copy(
            playerX = player.posX,
            playerY = player.posY,
            playerZ = player.posZ,
            playerYaw = player.yaw,
            playerPitch = player.pitch,
            hotbar = hotbarSlots,
            mainInventory = mainInventorySlots,
            blockDeltas = HashMap(world.blockDeltas),
            chests = world.containers.exportChests(),
            furnaces = world.containers.exportFurnaces()
        )
        WorldSaveManager.saveWorldData(context, updated)
        activeWorldData = updated
    }

    val latestSaveAction by rememberUpdatedState {
        if (currentScreen == AppScreen.IN_GAME) {
            saveCurrentWorld()
        }
    }

    // Register activity lifecycle save hook without stale closures
    DisposableEffect(Unit) {
        onRegisterSaveHook { latestSaveAction() }
        onDispose { onRegisterSaveHook(null) }
    }

    // Sync Vulkan/GLES SurfaceView lifecycle cleanly with the Activity lifecycle
    DisposableEffect(lifecycleOwner, activeVulkanMode, vulkanSurfaceViewRef, glSurfaceViewRef) {
        val vkView = vulkanSurfaceViewRef
        val glView = glSurfaceViewRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (activeVulkanMode) vkView?.onResume() else glView?.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (activeVulkanMode) vkView?.onPause() else glView?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Background auto-save every 25 seconds while playing
    LaunchedEffect(currentScreen, activeWorldData) {
        if (currentScreen == AppScreen.IN_GAME) {
            while (isActive) {
                delay(25_000L)
                saveCurrentWorld()
            }
        }
    }

    // Handle back button
    androidx.activity.compose.BackHandler(enabled = (currentScreen == AppScreen.IN_GAME)) {
        when {
            openChestCoord != null -> openChestCoord = null
            openCraftingCoord != null -> openCraftingCoord = null
            openFurnaceCoord != null -> openFurnaceCoord = null
            showInventoryDialog -> showInventoryDialog = false
            showSettingsDialog -> {
                showSettingsDialog = false
                showPauseMenu = true
            }
            else -> showPauseMenu = !showPauseMenu
        }
    }

    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)

    // Auto-clear pickup banner after short display
    LaunchedEffect(pickupToastNonce) {
        if (pickupToast != null) {
            delay(1800L)
            pickupToast = null
        }
    }

    // Hook renderer haptics, container dialogs, item consumption, and collected item drops
    DisposableEffect(renderer) {
        renderer.onBlockMined = {
            if (latestHapticsEnabled) onVibrate(40L)
        }
        renderer.onBlockPlaced = {
            if (latestHapticsEnabled) onVibrate(25L)
        }
        renderer.onItemCollected = { collectedStack ->
            coroutineScope.launch(Dispatchers.Main) {
                if (latestHapticsEnabled) onVibrate(20L)
                val nextHotbar = hotbarSlots.toMutableList()
                val nextMain = mainInventorySlots.toMutableList()
                InventoryHelper.addStack(nextHotbar, nextMain, collectedStack)
                hotbarSlots = nextHotbar
                mainInventorySlots = nextMain
                val qtyPrefix = if (collectedStack.count > 1) "+${collectedStack.count}" else "+1"
                pickupToast = "$qtyPrefix ${collectedStack.type.displayName}"
                pickupToastNonce++
            }
        }
        renderer.onOpenChest = { cx, cy, cz ->
            coroutineScope.launch(Dispatchers.Main) {
                openChestCoord = Triple(cx, cy, cz)
            }
        }
        renderer.onOpenCraftingTable = { cx, cy, cz ->
            coroutineScope.launch(Dispatchers.Main) {
                openCraftingCoord = Triple(cx, cy, cz)
            }
        }
        renderer.onOpenFurnace = { fx, fy, fz ->
            coroutineScope.launch(Dispatchers.Main) {
                openFurnaceCoord = Triple(fx, fy, fz)
            }
        }
        renderer.onShowToast = { msg ->
            coroutineScope.launch(Dispatchers.Main) {
                pickupToast = msg
                pickupToastNonce++
            }
        }
        onDispose {
            renderer.onBlockMined = null
            renderer.onBlockPlaced = null
            renderer.onItemCollected = null
            renderer.onOpenChest = null
            renderer.onOpenCraftingTable = null
            renderer.onOpenFurnace = null
            renderer.onShowToast = null
        }
    }

    // Sync held item with renderer
    LaunchedEffect(selectedSlotIndex, hotbarSlots) {
        val st = hotbarSlots.getOrElse(selectedSlotIndex) { ItemStack.EMPTY }
        renderer.currentHeldBlock = if (st.isEmpty) BlockType.AIR else st.type
    }

    // Only continuously tick & draw 3D scene when playing a world (Main Menu shows panning screenshot)
    LaunchedEffect(currentScreen, activeVulkanMode, vulkanSurfaceViewRef, glSurfaceViewRef) {
        renderer.isPanoramaMode = false
        if (activeVulkanMode) {
            vulkanSurfaceViewRef?.renderContinuous = (currentScreen == AppScreen.IN_GAME)
        } else {
            glSurfaceViewRef?.renderMode = if (currentScreen == AppScreen.IN_GAME) {
                GLSurfaceView.RENDERMODE_CONTINUOUSLY
            } else {
                GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }
        if (currentScreen != AppScreen.IN_GAME) {
            showPauseMenu = false
            showInventoryDialog = false
            openChestCoord = null
            openCraftingCoord = null
            openFurnaceCoord = null
        }
    }

    // Pause simulation when pause menu or modals (except furnace-open so player still sees smelting!)
    LaunchedEffect(currentScreen, showPauseMenu, showSettingsDialog, showInventoryDialog, openChestCoord, openCraftingCoord) {
        renderer.isPaused = (currentScreen == AppScreen.IN_GAME) &&
            (showPauseMenu || showSettingsDialog || showInventoryDialog || openChestCoord != null || openCraftingCoord != null)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ---------------- 1. 3D VULKAN (PRIMARY) OR OPENGL ES SURFACE VIEW ----------------
        if (activeVulkanMode) {
            AndroidView(
                factory = { ctx ->
                    VulkanGameSurfaceView(
                        context = ctx,
                        renderer = renderer,
                        onVulkanFallback = {
                            activeVulkanMode = false
                        }
                    ).apply {
                        setZOrderMediaOverlay(false)
                        resolutionScale = graphicsQuality.resolutionScale
                        renderContinuous = (currentScreen == AppScreen.IN_GAME)
                        vulkanSurfaceViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(if (useEs3) 3 else 2)
                        preserveEGLContextOnPause = true
                        setZOrderMediaOverlay(false)
                        setRenderer(renderer)
                        renderMode = if (currentScreen == AppScreen.IN_GAME) {
                            GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        } else {
                            GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        }
                        addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
                            val w = right - left
                            val h = bottom - top
                            if (w > 0 && h > 0) {
                                renderer.touchViewWidth = w
                                renderer.touchViewHeight = h
                                val scale = graphicsQuality.resolutionScale
                                val holder = (v as GLSurfaceView).holder
                                if (scale >= 0.99f) {
                                    holder.setSizeFromLayout()
                                } else {
                                    holder.setFixedSize(
                                        (w * scale).toInt().coerceAtLeast(320),
                                        (h * scale).toInt().coerceAtLeast(240)
                                    )
                                }
                            }
                        }
                        glSurfaceViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // ---------------- 2. TOP-LEVEL SCREEN NAVIGATION ----------------
        when (currentScreen) {
            AppScreen.SPLASH -> {
                AstaraSplashScreen(
                    progress = rawStartupProgress,
                    statusText = startupStatusText
                )
            }

            AppScreen.MAIN_MENU -> {
                MainMenuScreen(
                    onPlayGame = {
                        currentScreen = AppScreen.WORLDS
                    },
                    onOpenSettings = {
                        showSettingsDialog = true
                    }
                )
            }

            AppScreen.WORLDS -> {
                WorldsScreen(
                    onPlayWorld = { meta ->
                        if (worldLoadMode != null) return@WorldsScreen
                        worldLoadMode = WorldLoadMode.LOADING
                        worldLoadName = meta.name
                        worldLoadProgress = 0.08f
                        worldLoadStage = "Reading saved world..."
                        coroutineScope.launch {
                            val data = withContext(Dispatchers.IO) {
                                WorldSaveManager.loadWorldData(context, meta.id)
                                    ?: WorldSaveManager.createNewWorld(context, meta.name, meta.type, meta.seed)
                            }
                            worldLoadProgress = 0.28f
                            worldLoadStage = "Restoring terrain & blocks..."
                            withContext(Dispatchers.Default) {
                                world.resetWith(data.metadata.seed, data.metadata.type, data.blockDeltas)
                                world.containers.importChests(data.chests)
                                world.containers.importFurnaces(data.furnaces)
                                renderer.mobManager.spawnInitialCows(world)
                                worldLoadProgress = 0.50f
                                worldLoadStage = "Building world meshes..."
                                world.buildDirtyChunksWithProgress { done, total ->
                                    worldLoadProgress = 0.50f + 0.50f * (done.toFloat() / total.coerceAtLeast(1))
                                }
                            }
                            activeWorldData = data

                            // Restore player state
                            player.posX = data.playerX
                            player.posY = data.playerY
                            player.posZ = data.playerZ
                            player.yaw = data.playerYaw
                            player.pitch = data.playerPitch
                            player.velX = 0f
                            player.velY = 0f
                            player.velZ = 0f

                            // Restore hotbar & main inventory stacks
                            hotbarSlots = data.hotbar
                            mainInventorySlots = data.mainInventory
                            selectedSlotIndex = 0
                            renderer.currentHeldBlock = hotbarSlots.getOrElse(0) { ItemStack.EMPTY }.let {
                                if (it.isEmpty) BlockType.AIR else it.type
                            }

                            worldLoadProgress = 1.0f
                            currentScreen = AppScreen.IN_GAME
                            worldLoadMode = null
                        }
                    },
                    onCreateNewWorld = {
                        currentScreen = AppScreen.CREATE_WORLD
                    },
                    onBackToMainMenu = {
                        currentScreen = AppScreen.MAIN_MENU
                    },
                    onWorldDeleted = { deletedId ->
                        if (activeWorldData?.metadata?.id == deletedId) {
                            activeWorldData = null
                        }
                    }
                )
            }

            AppScreen.CREATE_WORLD -> {
                CreateWorldScreen(
                    onWorldCreated = { newWorldData ->
                        if (worldLoadMode != null) return@CreateWorldScreen
                        worldLoadMode = WorldLoadMode.GENERATING
                        worldLoadName = newWorldData.metadata.name
                        worldLoadProgress = 0.12f
                        worldLoadStage = "Generating terrain & biomes..."
                        coroutineScope.launch {
                            val topY = withContext(Dispatchers.Default) {
                                world.resetWith(
                                    newWorldData.metadata.seed,
                                    newWorldData.metadata.type,
                                    newWorldData.blockDeltas
                                )
                                worldLoadProgress = 0.42f
                                worldLoadStage = "Populating wildlife & light..."
                                renderer.mobManager.spawnInitialCows(world)
                                worldLoadProgress = 0.50f
                                worldLoadStage = "Building chunk meshes..."
                                world.buildDirtyChunksWithProgress { done, total ->
                                    worldLoadProgress = 0.50f + 0.50f * (done.toFloat() / total.coerceAtLeast(1))
                                }
                                world.getTopSolidBlockY(0, 0).toFloat()
                            }
                            activeWorldData = newWorldData

                            // Spawn player on surface
                            player.posX = 0f
                            player.posY = topY + 1.2f
                            player.posZ = 0f
                            player.yaw = 0f
                            player.pitch = 0f
                            player.velX = 0f
                            player.velY = 0f
                            player.velZ = 0f

                            hotbarSlots = newWorldData.hotbar
                            mainInventorySlots = newWorldData.mainInventory
                            selectedSlotIndex = 0
                            renderer.currentHeldBlock = BlockType.AIR

                            worldLoadProgress = 1.0f
                            currentScreen = AppScreen.IN_GAME
                            worldLoadMode = null
                        }
                    },
                    onCancel = {
                        currentScreen = AppScreen.WORLDS
                    }
                )
            }

            AppScreen.IN_GAME -> {
                // In-game touch HUD controls
                GameControlsOverlay(
                    player = player,
                    renderer = renderer,
                    sensitivity = sensitivity,
                    invertYAxis = invertYAxis,
                    hotbarSlots = hotbarSlots,
                    selectedSlotIndex = selectedSlotIndex,
                    onSelectSlot = { index ->
                        selectedSlotIndex = index
                        val st = hotbarSlots.getOrElse(index) { ItemStack.EMPTY }
                        renderer.currentHeldBlock = if (st.isEmpty) BlockType.AIR else st.type
                    },
                    onOpenInventory = { showInventoryDialog = true },
                    onOpenSettings = { showPauseMenu = true },
                    pickupToast = pickupToast
                )

                // Redesigned Inventory & 2x2 Crafting Dialog
                if (showInventoryDialog) {
                    CreativeInventoryDialog(
                        hotbarSlots = hotbarSlots,
                        mainInventorySlots = mainInventorySlots,
                        selectedHotbarIndex = selectedSlotIndex,
                        onSelectHotbarIndex = { slotIdx ->
                            selectedSlotIndex = slotIdx
                            val st = hotbarSlots.getOrElse(slotIdx) { ItemStack.EMPTY }
                            renderer.currentHeldBlock = if (st.isEmpty) BlockType.AIR else st.type
                        },
                        onAssignBlockToSlot = { slotIdx, block ->
                            val updated = hotbarSlots.toMutableList()
                            if (slotIdx in updated.indices) {
                                updated[slotIdx] = ItemStack.of(block)
                                hotbarSlots = updated
                                if (slotIdx == selectedSlotIndex) {
                                    renderer.currentHeldBlock = block
                                }
                            }
                        },
                        onUpdateInventory = { nextHotbar, nextMain ->
                            hotbarSlots = nextHotbar
                            mainInventorySlots = nextMain
                            val held = nextHotbar.getOrElse(selectedSlotIndex) { ItemStack.EMPTY }
                            renderer.currentHeldBlock = if (held.isEmpty) BlockType.AIR else held.type
                        },
                        onAssignCatalogToSlotRef = { targetRef, block ->
                            val newStack = ItemStack.of(block)
                            when (targetRef) {
                                is InventorySlotRef.Hotbar -> {
                                    val nextHotbar = hotbarSlots.toMutableList()
                                    if (targetRef.index in nextHotbar.indices) {
                                        nextHotbar[targetRef.index] = newStack
                                        hotbarSlots = nextHotbar
                                        if (targetRef.index == selectedSlotIndex) {
                                            renderer.currentHeldBlock = block
                                        }
                                    }
                                }
                                is InventorySlotRef.Main -> {
                                    val nextMain = mainInventorySlots.toMutableList()
                                    if (targetRef.index in nextMain.indices) {
                                        nextMain[targetRef.index] = newStack
                                        mainInventorySlots = nextMain
                                    }
                                }
                                is InventorySlotRef.Craft2x2 -> Unit
                            }
                        },
                        onDismiss = { showInventoryDialog = false }
                    )
                }

                // Placed Chest 27-Slot Storage Dialog
                openChestCoord?.let { (cx, cy, cz) ->
                    ChestDialog(
                        chestX = cx,
                        chestY = cy,
                        chestZ = cz,
                        containers = world.containers,
                        hotbarSlots = hotbarSlots,
                        mainInventorySlots = mainInventorySlots,
                        onUpdateInventory = { newHotbar, newMain ->
                            hotbarSlots = newHotbar
                            mainInventorySlots = newMain
                        },
                        onDismiss = { openChestCoord = null }
                    )
                }

                // Placed 3x3 Crafting Table Dialog
                openCraftingCoord?.let {
                    CraftingTableDialog(
                        hotbarSlots = hotbarSlots,
                        mainInventorySlots = mainInventorySlots,
                        onUpdateInventory = { newHotbar, newMain ->
                            hotbarSlots = newHotbar
                            mainInventorySlots = newMain
                        },
                        onDismiss = { openCraftingCoord = null }
                    )
                }

                // Placed Furnace Smelting Dialog
                openFurnaceCoord?.let { (fx, fy, fz) ->
                    FurnaceDialog(
                        furnaceX = fx,
                        furnaceY = fy,
                        furnaceZ = fz,
                        containers = world.containers,
                        hotbarSlots = hotbarSlots,
                        mainInventorySlots = mainInventorySlots,
                        onUpdateInventory = { newHotbar, newMain ->
                            hotbarSlots = newHotbar
                            mainInventorySlots = newMain
                        },
                        onDismiss = { openFurnaceCoord = null }
                    )
                }
            }
        }

        // ---------------- 3. IN-GAME PAUSE MENU (3 LEFT BUTTONS: RESUME, SETTINGS, EXIT) ----------------
        if (currentScreen == AppScreen.IN_GAME && showPauseMenu) {
            val worldMeta = activeWorldData?.metadata
            GamePauseDialog(
                worldName = worldMeta?.name ?: "NovaCraft World",
                worldType = worldMeta?.type ?: "infinite",
                worldSeed = worldMeta?.seed ?: 0L,
                cameraPerspective = cameraPerspective,
                onResume = { showPauseMenu = false },
                onOpenSettings = {
                    showPauseMenu = false
                    showSettingsDialog = true
                },
                onExitToTitle = {
                    saveCurrentWorld()
                    showPauseMenu = false
                    showSettingsDialog = false
                    currentScreen = AppScreen.MAIN_MENU
                }
            )
        }

        // ---------------- 4. MCPE SETTINGS MODAL ----------------
        if (showSettingsDialog) {
            GameSettingsDialog(
                fov = fov,
                onFovChange = { newFov ->
                    fov = newFov
                    renderer.fieldOfView = newFov
                },
                sensitivity = sensitivity,
                onSensitivityChange = { sensitivity = it },
                fogDistance = fogDistance,
                onFogDistanceChange = { newFog ->
                    fogDistance = newFog
                    renderer.renderDistanceFog = newFog
                },
                hapticsEnabled = hapticsEnabled,
                onHapticsToggle = { hapticsEnabled = it },
                invertYAxis = invertYAxis,
                onInvertYToggle = { invertYAxis = it },
                autoJumpEnabled = autoJumpEnabled,
                onAutoJumpToggle = { enabled ->
                    autoJumpEnabled = enabled
                    player.autoJumpEnabled = enabled
                },
                viewBobbingEnabled = viewBobbingEnabled,
                onViewBobbingToggle = { enabled ->
                    viewBobbingEnabled = enabled
                    renderer.viewBobbingEnabled = enabled
                },
                alwaysDayEnabled = alwaysDayEnabled,
                onAlwaysDayToggle = { enabled ->
                    alwaysDayEnabled = enabled
                    renderer.alwaysDayEnabled = enabled
                },
                cameraPerspective = cameraPerspective,
                onCameraPerspectiveChange = { perspective ->
                    cameraPerspective = perspective
                    renderer.cameraPerspective = perspective
                },
                graphicsQuality = graphicsQuality,
                onGraphicsQualityChange = { quality ->
                    graphicsQuality = quality
                },
                graphicsApiLabel = "${renderer.activeGraphicsApi} (${
                    when {
                        activeVulkanMode -> "Vulkan native"
                        vulkanFeature -> "GLES fallback"
                        else -> "GLES hardware"
                    }
                })",
                onRegenerateWorld = if (currentScreen == AppScreen.IN_GAME) {
                    {
                        if (worldLoadMode == null) {
                            worldLoadMode = WorldLoadMode.GENERATING
                            worldLoadName = activeWorldData?.metadata?.name ?: "NovaCraft World"
                            worldLoadProgress = 0.15f
                            worldLoadStage = "Generating new terrain..."
                            coroutineScope.launch {
                                val newTopY = withContext(Dispatchers.Default) {
                                    world.generateWorld()
                                    worldLoadProgress = 0.45f
                                    worldLoadStage = "Spawning wildlife & light..."
                                    renderer.mobManager.spawnInitialCows(world)
                                    worldLoadProgress = 0.50f
                                    worldLoadStage = "Building chunk meshes..."
                                    world.buildDirtyChunksWithProgress { done, total ->
                                        worldLoadProgress = 0.50f + 0.50f * (done.toFloat() / total.coerceAtLeast(1))
                                    }
                                    world.getTopSolidBlockY(0, 0).toFloat()
                                }
                                player.posX = 0f
                                player.posY = newTopY + 1.0f
                                player.posZ = 0f
                                worldLoadProgress = 1.0f
                                worldLoadMode = null
                                showSettingsDialog = false
                                showPauseMenu = false
                            }
                        }
                    }
                } else null,
                onBackToPause = if (currentScreen == AppScreen.IN_GAME) {
                    {
                        showSettingsDialog = false
                        showPauseMenu = true
                    }
                } else null,
                onDismiss = {
                    showSettingsDialog = false
                }
            )
        }

        // ---------------- 5. WORLD GENERATING / LOADING SCREEN OVERLAY ----------------
        worldLoadMode?.let { mode ->
            WorldLoadingScreen(
                mode = mode,
                worldName = worldLoadName,
                progress = worldLoadProgress,
                stageLabel = worldLoadStage
            )
        }
    }
}
