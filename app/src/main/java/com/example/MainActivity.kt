package com.example

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.example.game.engine.ChatCommandEngine
import com.example.game.engine.ChatMessage
import com.example.game.engine.ChatMessageKind
import com.example.game.engine.Chunk
import com.example.game.engine.CowSkin
import com.example.game.engine.GameCommand
import com.example.game.engine.GameRenderer
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.GitHubUpdateChecker
import com.example.game.engine.GraphicsQuality
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import com.example.game.engine.NovaCraftStorage
import com.example.game.engine.Player
import com.example.game.engine.PlayerProfileManager
import com.example.game.engine.SteveSkin
import com.example.game.engine.TextureAtlas
import com.example.game.engine.UpdateCheckResult
import com.example.game.engine.VoxelWorld
import com.example.game.engine.WorldSaveData
import com.example.game.engine.WorldSaveManager
import com.example.game.ui.AstaraSplashScreen
import com.example.game.ui.ChangeCharacterDialog
import com.example.game.ui.ChatDialog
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
import com.example.game.ui.StoragePermissionDialog
import com.example.game.ui.UpdateAvailableDialog
import com.example.game.ui.WorldLoadMode
import com.example.game.ui.WorldLoadingScreen
import com.example.game.ui.WorldsScreen
import com.example.game.ui.rememberStoragePermissionRequester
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

        // 3. Detect OpenGL ES 3.0 / 2.0 support & initialize VBO renderer
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val supportsEs3 = (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000

        renderer = GameRenderer(world, player, useEs3 = supportsEs3)

        val startupProgress = MutableStateFlow(0.08f)
        val startupStatus = MutableStateFlow("Starting NovaCraft engine...")
        val startupReady = MutableStateFlow(false)

        // Preload sound engine, texture atlases, and initial world off the main thread while splash shows
        GameSoundEngine.init(applicationContext)
        lifecycleScope.launch(Dispatchers.Default) {
            startupStatus.value = "Loading block & item atlas..."
            startupProgress.value = 0.25f
            TextureAtlas.preload()

            startupStatus.value = "Loading character & mob skins..."
            startupProgress.value = 0.45f
            PlayerProfileManager.loadProfile(applicationContext)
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
                    useEs3 = supportsEs3,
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
    useEs3: Boolean = false,
    startupProgressFlow: StateFlow<Float> = MutableStateFlow(1f),
    startupStatusFlow: StateFlow<String> = MutableStateFlow("Ready!"),
    startupReadyFlow: StateFlow<Boolean> = MutableStateFlow(true),
    onVibrate: (Long) -> Unit,
    onRegisterSaveHook: ((() -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var glSurfaceViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

    // Player Profile & Custom Skin state (loaded off main thread while splash displays)
    var playerName by remember { mutableStateOf(PlayerProfileManager.DEFAULT_PLAYER_NAME) }
    var hasCustomSkin by remember { mutableStateOf(false) }
    var skinRevision by remember { mutableIntStateOf(SteveSkin.skinRevision) }
    var showStoragePermissionDialog by remember { mutableStateOf(false) }

    suspend fun syncStorageAndReloadProfile() {
        val loaded = withContext(Dispatchers.IO) {
            if (NovaCraftStorage.hasStoragePermission(context)) {
                NovaCraftStorage.syncAllIfPermitted(context)
            }
            PlayerProfileManager.loadProfile(context)
        }
        playerName = loaded.playerName
        hasCustomSkin = loaded.hasCustomSkin
        skinRevision = SteveSkin.skinRevision
    }

    LaunchedEffect(context) {
        syncStorageAndReloadProfile()
    }
    val currentSkinBitmap = remember(skinRevision) { SteveSkin.getSkinBitmap() }

    val requestStoragePermission = rememberStoragePermissionRequester { granted ->
        NovaCraftStorage.markPermissionPrompted(context, true)
        if (granted) {
            showStoragePermissionDialog = false
            coroutineScope.launch {
                syncStorageAndReloadProfile()
            }
        }
    }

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
    var showChatDialog by remember { mutableStateOf(false) }
    var showPauseMenu by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showChangeCharacterDialog by remember { mutableStateOf(false) }
    var openChestCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var openCraftingCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var openFurnaceCoord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var pickupToast by remember { mutableStateOf<String?>(null) }
    var pickupToastNonce by remember { mutableIntStateOf(0) }
    var nextChatMessageId by remember { mutableStateOf(2L) }
    var chatMessages by remember {
        mutableStateOf(
            listOf(
                ChatMessage(
                    id = 1L,
                    text = "Chat ready. Type /help for /time, /give, and /tp commands.",
                    kind = ChatMessageKind.SYSTEM
                )
            )
        )
    }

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
    var soundEnabled by remember { mutableStateOf(GameSoundEngine.soundEnabled) }
    var soundVolume by remember { mutableFloatStateOf(GameSoundEngine.masterVolume) }

    // GitHub Releases update state for Main Menu
    val installedVersion = remember { BuildConfig.VERSION_NAME }
    var updateCheckResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var dismissedUpdateTag by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (currentScreen == AppScreen.SPLASH) {
            delay(1750L)
            startupReadyFlow.first { it }
            currentScreen = AppScreen.MAIN_MENU
            if (!NovaCraftStorage.hasStoragePermission(context) &&
                !NovaCraftStorage.wasPermissionPrompted(context)
            ) {
                showStoragePermissionDialog = true
            }
        }
    }

    // Automatically check NovaCraftKotlin/NovaCraft GitHub Releases when entering Main Menu
    LaunchedEffect(currentScreen) {
        if (currentScreen == AppScreen.MAIN_MENU) {
            isCheckingUpdate = true
            try {
                updateCheckResult = GitHubUpdateChecker.checkForUpdate(installedVersion)
            } finally {
                isCheckingUpdate = false
            }
        }
    }

    // Surface "Please update the game" modal once per detected release tag when no storage dialog is blocking
    LaunchedEffect(currentScreen, updateCheckResult, showStoragePermissionDialog) {
        if (currentScreen == AppScreen.MAIN_MENU && !showStoragePermissionDialog) {
            val available = updateCheckResult as? UpdateCheckResult.UpdateAvailable
            if (available != null && dismissedUpdateTag != available.release.tagName) {
                showUpdateDialog = true
            }
        }
    }

    fun computeScaledSurfaceSize(width: Int, height: Int, scale: Float): Pair<Int, Int>? {
        if (width <= 0 || height <= 0 || scale >= 0.99f) return null
        val targetW = ((width * scale).toInt().coerceAtLeast(320)) and 1.inv()
        val targetH = ((height * scale).toInt().coerceAtLeast(240)) and 1.inv()
        return Pair(targetW, targetH)
    }

    fun applySurfaceResolutionIfNeeded(gl: GLSurfaceView, width: Int, height: Int, scale: Float) {
        if (width <= 0 || height <= 0) return
        val previousApplied = gl.tag as? Pair<*, *>
        val desiredSize = computeScaledSurfaceSize(width, height, scale)
        if (previousApplied == desiredSize) return

        val hasLiveSurface = try {
            gl.holder.surface?.isValid == true
        } catch (_: Throwable) {
            false
        }
        val shouldCycleGlThread = hasLiveSurface &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

        if (shouldCycleGlThread) {
            // Destroy active EGLSurface before updating BLASTBufferQueue size so no stale buffer swaps
            gl.onPause()
        }
        gl.tag = desiredSize
        if (desiredSize == null) {
            gl.holder.setSizeFromLayout()
        } else {
            gl.holder.setFixedSize(desiredSize.first, desiredSize.second)
        }
        if (shouldCycleGlThread) {
            gl.onResume()
        }
        gl.requestRender()
    }

    LaunchedEffect(graphicsQuality, glSurfaceViewRef) {
        val scale = graphicsQuality.resolutionScale
        glSurfaceViewRef?.let { gl ->
            val w = gl.width
            val h = gl.height
            if (w > 0 && h > 0) {
                renderer.touchViewWidth = w
                renderer.touchViewHeight = h
                gl.post {
                    if (gl.isAttachedToWindow) {
                        applySurfaceResolutionIfNeeded(gl, w, h, scale)
                    }
                }
            }
        }
    }

    // Helper to persist current world data (snapshot on caller thread, write asynchronously when requested)
    fun saveCurrentWorld(async: Boolean = false) {
        val current = activeWorldData ?: return
        val updated = current.copy(
            playerX = player.posX,
            playerY = player.posY,
            playerZ = player.posZ,
            playerYaw = player.yaw,
            playerPitch = player.pitch,
            hotbar = hotbarSlots.toList(),
            mainInventory = mainInventorySlots.toList(),
            blockDeltas = HashMap(world.blockDeltas),
            chests = world.containers.exportChests(),
            furnaces = world.containers.exportFurnaces()
        )
        activeWorldData = updated
        if (async) {
            coroutineScope.launch(Dispatchers.IO) {
                WorldSaveManager.saveWorldData(context, updated)
            }
        } else {
            WorldSaveManager.saveWorldData(context, updated)
        }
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

    // Sync GLES SurfaceView lifecycle cleanly with the Activity lifecycle + check file permission on resume
    DisposableEffect(lifecycleOwner, glSurfaceViewRef) {
        val glView = glSurfaceViewRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glView?.onResume()
                    if (NovaCraftStorage.hasStoragePermission(context)) {
                        if (showStoragePermissionDialog) {
                            NovaCraftStorage.markPermissionPrompted(context, true)
                            showStoragePermissionDialog = false
                        }
                        coroutineScope.launch {
                            syncStorageAndReloadProfile()
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> glView?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Background auto-save every 25 seconds while playing (non-blocking IO thread)
    LaunchedEffect(currentScreen, activeWorldData != null) {
        if (currentScreen == AppScreen.IN_GAME) {
            while (isActive) {
                delay(25_000L)
                saveCurrentWorld(async = true)
            }
        }
    }

    // Handle back button
    androidx.activity.compose.BackHandler(enabled = (currentScreen == AppScreen.IN_GAME)) {
        when {
            showChatDialog -> showChatDialog = false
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
            GameSoundEngine.play(GameSound.ITEM_PICKUP)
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

    val isAnyBlockingModalOpen = showPauseMenu || showSettingsDialog || showInventoryDialog ||
        showChatDialog || openChestCoord != null || openCraftingCoord != null || showChangeCharacterDialog
    val hasLiveWorldModalAnim = openChestCoord != null || openFurnaceCoord != null

    // Trigger 3D chest lid open/close animation and sound whenever the chest dialog opens or closes
    DisposableEffect(openChestCoord) {
        val coord = openChestCoord
        if (coord != null) {
            world.containers.setChestOpen(coord.first, coord.second, coord.third, true, world)
            GameSoundEngine.play(GameSound.CHEST_OPEN)
        }
        onDispose {
            if (coord != null) {
                world.containers.setChestOpen(coord.first, coord.second, coord.third, false, world)
                if (currentScreen == AppScreen.IN_GAME) {
                    GameSoundEngine.play(GameSound.CHEST_CLOSE)
                }
            }
        }
    }

    // Tick & draw live 3D scene on Main Menu (still camera + moving clouds + real-time sky) and In-Game
    LaunchedEffect(currentScreen, isAnyBlockingModalOpen, hasLiveWorldModalAnim, glSurfaceViewRef) {
        val isMenuBackdrop = currentScreen == AppScreen.MAIN_MENU
        val isInGame = currentScreen == AppScreen.IN_GAME
        renderer.isPanoramaMode = isMenuBackdrop
        glSurfaceViewRef?.let { gl ->
            if (isMenuBackdrop || (isInGame && (!isAnyBlockingModalOpen || hasLiveWorldModalAnim))) {
                gl.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            } else {
                gl.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                if (isInGame) {
                    gl.requestRender()
                }
            }
        }
        if (!isInGame) {
            showPauseMenu = false
            showInventoryDialog = false
            showChatDialog = false
            openChestCoord = null
            openCraftingCoord = null
            openFurnaceCoord = null
        }
    }

    // Pause simulation when pause menu or modals (except furnace-open so player still sees smelting!)
    LaunchedEffect(currentScreen, isAnyBlockingModalOpen) {
        renderer.isPaused = (currentScreen == AppScreen.IN_GAME) && isAnyBlockingModalOpen
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ---------------- 1. 3D OPENGL ES VBO SURFACE VIEW (MAIN MENU REAL-TIME BACKDROP + IN-GAME) ----------------
        if (currentScreen == AppScreen.MAIN_MENU || currentScreen == AppScreen.IN_GAME) {
            renderer.isPanoramaMode = (currentScreen == AppScreen.MAIN_MENU)
            val latestScale by rememberUpdatedState(graphicsQuality.resolutionScale)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val initWidthPx = constraints.maxWidth
                val initHeightPx = constraints.maxHeight
                AndroidView(
                    factory = { ctx ->
                        GLSurfaceView(ctx).apply {
                            val initialScaled = computeScaledSurfaceSize(initWidthPx, initHeightPx, latestScale)
                            if (initWidthPx > 0 && initHeightPx > 0) {
                                renderer.touchViewWidth = initWidthPx
                                renderer.touchViewHeight = initHeightPx
                            }
                            tag = initialScaled
                            if (initialScaled != null) {
                                // Apply scaled buffer size before Surface creation so frame 0 matches BLASTBufferQueue
                                holder.setFixedSize(initialScaled.first, initialScaled.second)
                            }
                            setEGLContextClientVersion(if (useEs3) 3 else 2)
                            preserveEGLContextOnPause = true
                            setZOrderMediaOverlay(false)
                            setRenderer(renderer)
                            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                            addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
                                val w = right - left
                                val h = bottom - top
                                if (w > 0 && h > 0) {
                                    renderer.touchViewWidth = w
                                    renderer.touchViewHeight = h
                                    val glView = v as GLSurfaceView
                                    val desired = computeScaledSurfaceSize(w, h, latestScale)
                                    if ((glView.tag as? Pair<*, *>) != desired) {
                                        v.post {
                                            if (glView.isAttachedToWindow) {
                                                applySurfaceResolutionIfNeeded(glView, w, h, latestScale)
                                            }
                                        }
                                    }
                                }
                            }
                            glSurfaceViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            DisposableEffect(Unit) {
                onDispose {
                    glSurfaceViewRef?.onPause()
                    glSurfaceViewRef = null
                }
            }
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
                    playerName = playerName,
                    skinBitmap = currentSkinBitmap,
                    skinRevision = skinRevision,
                    installedVersion = installedVersion,
                    updateResult = updateCheckResult,
                    isCheckingUpdate = isCheckingUpdate,
                    onPlayGame = {
                        currentScreen = AppScreen.WORLDS
                    },
                    onChangeCharacter = {
                        showChangeCharacterDialog = true
                    },
                    onOpenSettings = {
                        showSettingsDialog = true
                    },
                    onOpenUpdatePrompt = {
                        if (updateCheckResult is UpdateCheckResult.UpdateAvailable) {
                            showUpdateDialog = true
                        }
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
                            renderer.isPanoramaMode = false
                            renderer.inGameTimeOfDay = 0.16f
                            renderer.timeOfDay = 0.16f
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
                            renderer.isPanoramaMode = false
                            renderer.inGameTimeOfDay = 0.16f
                            renderer.timeOfDay = 0.16f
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
                    onOpenChat = { showChatDialog = true },
                    pickupToast = pickupToast,
                    cameraPerspective = cameraPerspective,
                    onCycleCameraPerspective = {
                        val values = CameraPerspective.values()
                        val next = values[(cameraPerspective.ordinal + 1) % values.size]
                        cameraPerspective = next
                        renderer.cameraPerspective = next
                    }
                )

                // Modern Ore UI Chat & Slash Commands Overlay
                if (showChatDialog) {
                    fun appendChat(text: String, kind: ChatMessageKind, sender: String? = null) {
                        val msg = ChatMessage(
                            id = nextChatMessageId++,
                            text = text,
                            kind = kind,
                            sender = sender
                        )
                        chatMessages = (chatMessages + msg).takeLast(100)
                    }

                    fun showToast(msg: String) {
                        pickupToast = msg
                        pickupToastNonce++
                    }

                    ChatDialog(
                        messages = chatMessages,
                        playerName = playerName,
                        onSubmitMessage = { raw ->
                            when (val cmd = ChatCommandEngine.parse(raw, player.posX, player.posY, player.posZ)) {
                                null -> appendChat(raw, ChatMessageKind.PLAYER, sender = playerName)
                                is GameCommand.TimeSet -> {
                                    alwaysDayEnabled = false
                                    renderer.alwaysDayEnabled = false
                                    renderer.inGameTimeOfDay = cmd.timeOfDay
                                    renderer.timeOfDay = cmd.timeOfDay
                                    glSurfaceViewRef?.requestRender()
                                    val msg = "Set time to ${cmd.label} (${cmd.ticks} ticks)"
                                    appendChat(msg, ChatMessageKind.SYSTEM)
                                    showToast(msg)
                                }
                                is GameCommand.TimeAdd -> {
                                    alwaysDayEnabled = false
                                    renderer.alwaysDayEnabled = false
                                    val currentTicks = ChatCommandEngine.fractionToTicks(renderer.inGameTimeOfDay)
                                    val nextTicks = ChatCommandEngine.normalizeTicks(currentTicks + cmd.deltaTicks)
                                    val nextFrac = ChatCommandEngine.ticksToFraction(nextTicks)
                                    renderer.inGameTimeOfDay = nextFrac
                                    renderer.timeOfDay = nextFrac
                                    glSurfaceViewRef?.requestRender()
                                    val phase = ChatCommandEngine.describePhase(nextTicks)
                                    val msg = "Added ${cmd.deltaTicks} ticks -> $phase ($nextTicks)"
                                    appendChat(msg, ChatMessageKind.SYSTEM)
                                    showToast(msg)
                                }
                                GameCommand.TimeQuery -> {
                                    val ticks = ChatCommandEngine.fractionToTicks(renderer.inGameTimeOfDay)
                                    val phase = ChatCommandEngine.describePhase(ticks)
                                    appendChat("Time is $phase ($ticks / ${ChatCommandEngine.TICKS_PER_DAY} ticks)", ChatMessageKind.SYSTEM)
                                }
                                is GameCommand.Give -> {
                                    val res = ChatCommandEngine.giveItems(
                                        hotbar = hotbarSlots,
                                        main = mainInventorySlots,
                                        block = cmd.block,
                                        count = cmd.count
                                    )
                                    if (res.addedCount > 0) {
                                        hotbarSlots = res.hotbar
                                        mainInventorySlots = res.main
                                        val held = hotbarSlots.getOrElse(selectedSlotIndex) { ItemStack.EMPTY }
                                        renderer.currentHeldBlock = if (held.isEmpty) BlockType.AIR else held.type
                                        GameSoundEngine.play(GameSound.ITEM_PICKUP)
                                        val note = if (res.remainingCount > 0) " (${res.remainingCount} did not fit)" else ""
                                        val msg = "Gave ${res.addedCount}x ${cmd.block.displayName}$note"
                                        appendChat(msg, ChatMessageKind.SYSTEM)
                                        showToast("+${res.addedCount} ${cmd.block.displayName}")
                                    } else {
                                        appendChat("Inventory is full! Could not give ${cmd.block.displayName}.", ChatMessageKind.ERROR)
                                    }
                                }
                                is GameCommand.Teleport -> {
                                    val clampedX = cmd.x.coerceIn(-10_000f, 10_000f)
                                    val clampedY = cmd.y.coerceIn(1.0f, (Chunk.HEIGHT - 2).toFloat())
                                    val clampedZ = cmd.z.coerceIn(-10_000f, 10_000f)
                                    player.posX = clampedX
                                    player.posY = clampedY
                                    player.posZ = clampedZ
                                    player.velX = 0f
                                    player.velY = 0f
                                    player.velZ = 0f
                                    player.isOnGround = false
                                    glSurfaceViewRef?.requestRender()
                                    val xStr = ChatCommandEngine.formatCoord(clampedX)
                                    val yStr = ChatCommandEngine.formatCoord(clampedY)
                                    val zStr = ChatCommandEngine.formatCoord(clampedZ)
                                    val msg = "Teleported to $xStr, $yStr, $zStr"
                                    appendChat(msg, ChatMessageKind.SYSTEM)
                                    showToast(msg)
                                }
                                GameCommand.Help -> {
                                    ChatCommandEngine.helpLines().forEach { line ->
                                        appendChat(line, ChatMessageKind.SYSTEM)
                                    }
                                }
                                GameCommand.ClearChat -> {
                                    chatMessages = emptyList()
                                }
                                is GameCommand.Invalid -> appendChat(cmd.usage, ChatMessageKind.ERROR)
                                is GameCommand.Unknown -> appendChat(
                                    "Unknown command: ${cmd.rawCommand}. Type /help for commands.",
                                    ChatMessageKind.ERROR
                                )
                            }
                        },
                        onClearChat = { chatMessages = emptyList() },
                        onDismiss = { showChatDialog = false }
                    )
                }

                // Redesigned Inventory & 2x2 Crafting Dialog
                if (showInventoryDialog) {
                    CreativeInventoryDialog(
                        hotbarSlots = hotbarSlots,
                        mainInventorySlots = mainInventorySlots,
                        selectedHotbarIndex = selectedSlotIndex,
                        skinBitmap = currentSkinBitmap,
                        skinRevision = skinRevision,
                        playerName = playerName,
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

        // ---------------- 3. IN-GAME PAUSE MENU (3 LEFT BUTTONS + RIGHT PLAYER CHARACTER) ----------------
        if (currentScreen == AppScreen.IN_GAME && showPauseMenu) {
            val worldMeta = activeWorldData?.metadata
            GamePauseDialog(
                worldName = worldMeta?.name ?: "NovaCraft World",
                worldType = worldMeta?.type ?: "infinite",
                worldSeed = worldMeta?.seed ?: 0L,
                cameraPerspective = cameraPerspective,
                playerName = playerName,
                skinBitmap = currentSkinBitmap,
                skinRevision = skinRevision,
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
                soundEnabled = soundEnabled,
                onSoundEnabledToggle = { enabled ->
                    soundEnabled = enabled
                    GameSoundEngine.soundEnabled = enabled
                    if (enabled) GameSoundEngine.play(GameSound.UI_CLICK)
                },
                soundVolume = soundVolume,
                onSoundVolumeChange = { vol ->
                    soundVolume = vol
                    GameSoundEngine.masterVolume = vol
                },
                graphicsApiLabel = renderer.activeGraphicsApi,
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

        // ---------------- 5. CHANGE CHARACTER & SKIN UPLOAD MODAL ----------------
        if (showChangeCharacterDialog) {
            ChangeCharacterDialog(
                playerName = playerName,
                skinBitmap = currentSkinBitmap,
                skinRevision = skinRevision,
                hasCustomSkin = hasCustomSkin,
                onNameSaved = { savedName ->
                    playerName = savedName
                },
                onSkinImported = {
                    hasCustomSkin = true
                    skinRevision = SteveSkin.skinRevision
                },
                onSkinReset = {
                    hasCustomSkin = false
                    skinRevision = SteveSkin.skinRevision
                },
                onDismiss = { showChangeCharacterDialog = false }
            )
        }

        // ---------------- 6. FIRST-OPEN FILE PERMISSION DIALOG (games/novacraft) ----------------
        if (showStoragePermissionDialog && currentScreen == AppScreen.MAIN_MENU) {
            StoragePermissionDialog(
                onRequestPermission = requestStoragePermission,
                onSkip = {
                    NovaCraftStorage.markPermissionPrompted(context, true)
                    showStoragePermissionDialog = false
                }
            )
        }

        // ---------------- 7. GITHUB RELEASES UPDATE PROMPT DIALOG ----------------
        val availableUpdate = updateCheckResult as? UpdateCheckResult.UpdateAvailable
        if (showUpdateDialog &&
            currentScreen == AppScreen.MAIN_MENU &&
            !showStoragePermissionDialog &&
            availableUpdate != null
        ) {
            UpdateAvailableDialog(
                currentVersion = availableUpdate.currentVersion,
                release = availableUpdate.release,
                onOpenReleasePage = { url ->
                    val safeUrl = GitHubUpdateChecker.sanitizeReleaseUrl(url)
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Throwable) {
                        // Ignore gracefully if no browser is installed
                    }
                },
                onDismiss = {
                    dismissedUpdateTag = availableUpdate.release.tagName
                    showUpdateDialog = false
                }
            )
        }

        // ---------------- 7. WORLD GENERATING / LOADING SCREEN OVERLAY ----------------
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
