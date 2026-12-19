package com.example.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.engine.BlockType
import com.example.game.engine.CameraPerspective
import com.example.game.engine.GameRenderer
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.ItemStack
import com.example.game.engine.Player
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Modern Minecraft Bedrock "Ore UI" (1.21+) Touch HUD:
 * - Crisp sharp-edged translucent charcoal coordinate & sky pill + Camera & Pause buttons
 * - Crisp Canvas-drawn directional vectors on sharp beveled D-Pad & Jump (flight-tinted)
 * - Iconic Modern Minecraft Hotbar with bold protruding white/emerald selection frame
 * - Reliable single-stream gesture handlers with guaranteed `finally` reset so inputs never stick
 */
@Composable
fun GameControlsOverlay(
    player: Player,
    renderer: GameRenderer,
    sensitivity: Float,
    invertYAxis: Boolean = false,
    hotbarSlots: List<ItemStack>,
    selectedSlotIndex: Int,
    onSelectSlot: (Int) -> Unit,
    onOpenInventory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChat: () -> Unit = {},
    pickupToast: String? = null,
    cameraPerspective: CameraPerspective = CameraPerspective.FIRST_PERSON,
    onCycleCameraPerspective: () -> Unit = {}
) {
    var touchPos by remember { mutableStateOf<Offset?>(null) }
    var isHoldingDown by remember { mutableStateOf(false) }
    var lastLookPos by remember { mutableStateOf<Offset?>(null) }
    var uiIsMining by remember { mutableStateOf(false) }
    var uiMiningProgress by remember { mutableFloatStateOf(0f) }

    var coordX by remember { mutableIntStateOf(floor(player.posX).toInt()) }
    var coordY by remember { mutableIntStateOf(floor(player.posY).toInt()) }
    var coordZ by remember { mutableIntStateOf(floor(player.posZ).toInt()) }
    var isFlyingHud by remember { mutableStateOf(player.isFlying) }
    var isCrouchingHud by remember { mutableStateOf(player.isCrouching) }
    var isDayHud by remember { mutableStateOf(renderer.timeOfDay < 0.50f) }

    LaunchedEffect(player, renderer) {
        while (true) {
            coordX = floor(player.posX).toInt()
            coordY = floor(player.posY).toInt()
            coordZ = floor(player.posZ).toInt()
            isFlyingHud = player.isFlying
            isCrouchingHud = player.isCrouching
            isDayHud = renderer.timeOfDay < 0.50f
            delay(100L)
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val selectedBlock = hotbarSlots.getOrElse(selectedSlotIndex) { ItemStack.EMPTY }.let {
        if (it.isEmpty) BlockType.AIR else it.type
    }
    val latestSelectedBlock by rememberUpdatedState(selectedBlock)

    var heldItemLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedSlotIndex, selectedBlock) {
        if (selectedBlock != BlockType.AIR) {
            heldItemLabel = selectedBlock.displayName
            delay(1750L)
            heldItemLabel = null
        } else {
            heldItemLabel = null
        }
    }

    DisposableEffect(renderer, player) {
        renderer.onMiningProgress = { mining, progress ->
            uiIsMining = mining
            uiMiningProgress = progress
        }
        onDispose {
            renderer.onMiningProgress = null
            renderer.stopMining()
            player.inputForward = 0f
            player.inputRight = 0f
            player.inputJump = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("game_controls_overlay")
    ) {
        // ---------------- 1. SCREEN TOUCH CONTROLLER (LOOK / TAP / MINE) ----------------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 200.dp, bottom = 80.dp)
                .pointerInput(sensitivity, invertYAxis) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val pointerId = down.id
                        val touchStartTime = System.currentTimeMillis()
                        val initialPos = down.position
                        var holdingActive = true
                        touchPos = initialPos
                        lastLookPos = initialPos
                        isHoldingDown = true

                        val padStartPx = with(density) { 200.dp.toPx() }
                        val globalScreenX = initialPos.x + padStartPx
                        val globalScreenY = initialPos.y

                        val hitMobOnDown = renderer.tryHitMobFromScreen(globalScreenX, globalScreenY)
                        val initialHit = if (!hitMobOnDown) {
                            renderer.raycastFromScreen(globalScreenX, globalScreenY)
                        } else {
                            null
                        }
                        val tappedInteractive = initialHit != null && renderer.isInteractiveBlock(initialHit.block)

                        var didMine = false
                        var dragDistanceSq = 0f
                        val mineSlopPx = with(density) { 12.dp.toPx() }
                        val mineSlopSq = mineSlopPx * mineSlopPx
                        val tapSlopPx = with(density) { if (tappedInteractive) 18.dp.toPx() else 14.dp.toPx() }
                        val tapSlopSq = tapSlopPx * tapSlopPx

                        var miningJob: Job? = null
                        if (initialHit != null) {
                            val mineDelayMs = if (tappedInteractive) 340L else 175L
                            miningJob = coroutineScope.launch {
                                delay(mineDelayMs)
                                if (holdingActive && dragDistanceSq <= mineSlopSq) {
                                    renderer.startMining(initialHit)
                                    didMine = true
                                    uiIsMining = true
                                    uiMiningProgress = 0f
                                }
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    holdingActive = false
                                    miningJob?.cancel()
                                    val elapsed = System.currentTimeMillis() - touchStartTime
                                    val tapTimeLimit = if (tappedInteractive) 380L else 255L

                                    if (!hitMobOnDown && !didMine && elapsed < tapTimeLimit && dragDistanceSq < tapSlopSq) {
                                        val held = latestSelectedBlock
                                        val tapHit = renderer.raycastFromScreen(globalScreenX, globalScreenY)
                                        val effectiveHit = when {
                                            tappedInteractive && (tapHit == null || !renderer.isInteractiveBlock(tapHit.block)) -> initialHit
                                            else -> tapHit
                                        }
                                        if (effectiveHit != null) {
                                            renderer.placeBlockAt(effectiveHit, held)
                                        } else {
                                            renderer.useHeldItemInAir(held)
                                        }
                                    }
                                    break
                                }

                                val currentPos = change.position
                                touchPos = currentPos
                                val deltaX = currentPos.x - initialPos.x
                                val deltaY = currentPos.y - initialPos.y
                                dragDistanceSq = deltaX * deltaX + deltaY * deltaY

                                val lastP = lastLookPos ?: currentPos
                                val stepX = currentPos.x - lastP.x
                                val stepY = currentPos.y - lastP.y

                                if (dragDistanceSq > mineSlopSq) {
                                    miningJob?.cancel()
                                    if (didMine) {
                                        renderer.stopMining()
                                        uiIsMining = false
                                        uiMiningProgress = 0f
                                        didMine = false
                                    }
                                    change.consume()
                                    val rotX = stepX * 0.12f * sensitivity
                                    val ySign = if (invertYAxis) 1f else -1f
                                    val rotY = ySign * stepY * 0.12f * sensitivity
                                    player.rotate(rotX, rotY)
                                }

                                lastLookPos = currentPos
                            }
                        } finally {
                            holdingActive = false
                            miningJob?.cancel()
                            renderer.stopMining()
                            uiIsMining = false
                            uiMiningProgress = 0f
                            touchPos = null
                            isHoldingDown = false
                            lastLookPos = null
                        }
                    }
                }
        ) {
            // ---------------- 2. HOLLOW BREAKING & LOOK RETICLE ----------------
            val currentTouch = touchPos
            if (isHoldingDown && currentTouch != null) {
                val pos = currentTouch
                val circleRadiusPx = with(density) { 48.dp.toPx() }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (pos.x - circleRadiusPx).roundToInt(),
                                (pos.y - circleRadiusPx).roundToInt()
                            )
                        }
                        .size(96.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.width / 2f - 4f

                        drawCircle(
                            color = Color(0x990A0B0D),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 6f)
                        )
                        drawCircle(
                            color = Color(0xF0F6F7F9),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 3f)
                        )

                        if (uiIsMining || renderer.isMining) {
                            val fillProgress = (if (uiMiningProgress > 0f) uiMiningProgress else renderer.miningProgress)
                                .coerceIn(0f, 1f)
                            val fillRadius = maxRadius * fillProgress
                            if (fillRadius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xE0FFFFFF), Color(0x88DFFAE0)),
                                        center = center,
                                        radius = fillRadius
                                    ),
                                    radius = fillRadius,
                                    center = center
                                )
                            }
                            drawArc(
                                color = McColors.EmeraldGlow,
                                startAngle = -90f,
                                sweepAngle = 360f * fillProgress,
                                useCenter = false,
                                style = Stroke(width = 4f, cap = StrokeCap.Butt)
                            )
                        }

                        drawCircle(
                            color = Color.White,
                            radius = 3.5f,
                            center = center
                        )
                    }
                }
            }
        }

        // ---------------- 3. SAFE-AREA ORE UI HUD OVERLAY ----------------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // Top HUD Bar: Sharp Charcoal Coordinate Pill + Camera & Pause Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(Color(0xC2141518))
                        .border(1.dp, Color(0xFF4A4D57))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(if (isDayHud) McColors.GoldAccent else Color(0xFF8FB8FF))
                        )
                        Text(
                            text = "Position: $coordX, $coordY, $coordZ",
                            color = McColors.TextLight,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        if (isFlyingHud) {
                            Text(
                                text = "FLY",
                                color = Color(0xFFB5F7F0),
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .background(Color(0xAA16524C))
                                    .border(1.dp, McColors.DiamondAccent)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        if (isCrouchingHud) {
                            Text(
                                text = "CROUCH",
                                color = Color(0xFFFFE58A),
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .background(Color(0xAA4D3812))
                                    .border(1.dp, McColors.GoldAccent)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                    .testTag("hud_crouch_badge")
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudTopIconButton(
                        onClick = {
                            GameSoundEngine.play(GameSound.UI_CLICK)
                            onCycleCameraPerspective()
                        },
                        contentDescription = "Camera Perspective: ${cameraPerspective.label}",
                        modifier = Modifier.testTag("camera_perspective_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = McColors.TextLight,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when (cameraPerspective) {
                                    CameraPerspective.FIRST_PERSON -> "1P"
                                    CameraPerspective.THIRD_PERSON_BACK -> "3B"
                                    CameraPerspective.THIRD_PERSON_FRONT -> "3F"
                                },
                                color = McColors.TextLight,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    HudTopIconButton(
                        onClick = {
                            GameSoundEngine.play(GameSound.UI_CLICK)
                            onOpenChat()
                        },
                        contentDescription = "Open Chat",
                        modifier = Modifier.testTag("open_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            tint = McColors.TextLight,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    BedrockPauseButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_settings_button")
                    )
                }
            }

            // ---------------- 4. SHARP ORE UI CROSS D-PAD (CENTER = CROUCH) ----------------
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 14.dp)
            ) {
                BedrockCrossDPad(
                    isCrouching = isCrouchingHud,
                    onMove = { forward, right ->
                        player.inputForward = forward
                        player.inputRight = right
                    },
                    onToggleCrouch = {
                        val next = player.toggleCrouch(renderer.world)
                        isCrouchingHud = next
                        GameSoundEngine.play(GameSound.UI_CLICK, volumeScale = if (next) 0.72f else 0.9f)
                    }
                )
            }

            // ---------------- 5. SHARP ORE UI JUMP / FLIGHT BUTTON ----------------
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 78.dp)
            ) {
                BedrockJumpButton(
                    isFlying = isFlyingHud,
                    onPressChanged = { pressed ->
                        player.inputJump = pressed
                    },
                    onAccessibilityClick = { player.inputJump = true },
                    modifier = Modifier.testTag("action_jump")
                )
            }

            // ---------------- 5.5 PICKUP TOAST & HELD ITEM LABEL ----------------
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 68.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnimatedVisibility(
                    visible = !pickupToast.isNullOrEmpty(),
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f)
                ) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xD9161A16))
                            .border(1.5.dp, McColors.EmeraldGlow)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = pickupToast ?: "",
                            color = Color(0xFFDCFCE7),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                AnimatedVisibility(
                    visible = !heldItemLabel.isNullOrEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xB8141518))
                            .border(1.dp, Color(0xFF4A4D57))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        MinecraftShadowText(
                            text = heldItemLabel ?: "",
                            color = McColors.TextLight,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // ---------------- 6. MODERN ORE UI HOTBAR ----------------
            HotbarRow(
                slots = hotbarSlots,
                selectedIndex = selectedSlotIndex,
                onSelectSlot = onSelectSlot,
                onOpenInventory = onOpenInventory,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            )
        }
    }
}

@Composable
private fun HudTopIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val outerBorder = if (isPressed) McColors.EmeraldGlow else McColors.OuterBorder
    val highlight = if (isPressed) Color(0xFF282A30) else Color(0xFF565A64)
    val face = if (isPressed) Color(0xDD1C1E22) else Color(0xC926282E)

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics {
                onClick(label = contentDescription) {
                    onClick()
                    true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 38.dp)
                .background(outerBorder)
                .padding(1.5.dp)
                .background(highlight)
                .padding(1.5.dp)
                .background(face),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun BedrockJumpButton(
    isFlying: Boolean,
    onPressChanged: (Boolean) -> Unit,
    onAccessibilityClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestOnPress by rememberUpdatedState(onPressChanged)

    val outerBorder = when {
        isPressed -> Color(0xFFF6F7F9)
        isFlying -> McColors.DiamondAccent
        else -> McColors.OuterBorder
    }
    val innerHighlight = when {
        isPressed -> Color(0xFF24262B)
        isFlying -> Color(0xFF7FF0E4)
        else -> Color(0xFF6A6E78)
    }
    val faceBg = when {
        isPressed -> Color(0xD91E2025)
        isFlying -> Color(0xCC12403C)
        else -> Color(0xBA24262C)
    }

    Box(
        modifier = modifier
            .size(62.dp)
            .background(outerBorder)
            .semantics {
                onClick(label = "Jump") {
                    onAccessibilityClick()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val pointerId = down.id
                    down.consume()
                    isPressed = true
                    latestOnPress(true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            change.consume()
                            if (!change.pressed) break
                        }
                    } finally {
                        isPressed = false
                        latestOnPress(false)
                    }
                }
            }
            .padding(2.dp)
            .background(innerHighlight)
            .padding(1.5.dp)
            .background(faceBg),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(24.dp)
                .then(if (isPressed) Modifier.offset(y = 1.dp) else Modifier)
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * 0.50f, h * 0.16f)
                lineTo(w * 0.88f, h * 0.68f)
                lineTo(w * 0.72f, h * 0.80f)
                lineTo(w * 0.50f, h * 0.48f)
                lineTo(w * 0.28f, h * 0.80f)
                lineTo(w * 0.12f, h * 0.68f)
                close()
            }
            drawPath(path, color = if (isFlying) Color(0xFFC2FBF5) else McColors.TextLight)
        }
    }
}

@Composable
private fun BedrockPauseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    HudTopIconButton(
        onClick = {
            GameSoundEngine.play(GameSound.UI_CLICK)
            onClick()
        },
        contentDescription = "Pause Game",
        modifier = modifier
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 14.dp)
                    .background(McColors.TextLight)
            )
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 14.dp)
                    .background(McColors.TextLight)
            )
        }
    }
}

private enum class DPadVisualArrow {
    UP, LEFT, CENTER, RIGHT, DOWN
}

@Composable
private fun BedrockCrossDPad(
    isCrouching: Boolean,
    onMove: (forward: Float, right: Float) -> Unit,
    onToggleCrouch: () -> Unit
) {
    val buttonSize = 58.dp
    var activeDirection by remember { mutableStateOf<String?>(null) }
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnToggleCrouch by rememberUpdatedState(onToggleCrouch)

    fun isInCenterSquare(offset: Offset, sizePx: Float): Boolean {
        val halfCell = sizePx / 6f
        val center = sizePx / 2f
        return kotlin.math.abs(offset.x - center) <= halfCell &&
            kotlin.math.abs(offset.y - center) <= halfCell
    }

    fun processPosition(offset: Offset, sizePx: Float): Boolean {
        val center = sizePx / 2f
        val dx = offset.x - center
        val dy = offset.y - center
        val dist = sqrt(dx * dx + dy * dy)

        if (isInCenterSquare(offset, sizePx) || dist < sizePx * 0.16f) {
            activeDirection = "CENTER"
            latestOnMove(0f, 0f)
            return true
        }

        val angleDeg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val normalizedAngle = (angleDeg + 360f) % 360f

        when (normalizedAngle) {
            in 337.5f..360f, in 0f..22.5f -> {
                activeDirection = "RIGHT"
                latestOnMove(0f, 1f)
            }
            in 22.5f..67.5f -> {
                activeDirection = "DOWN_RIGHT"
                latestOnMove(-0.75f, 0.75f)
            }
            in 67.5f..112.5f -> {
                activeDirection = "DOWN"
                latestOnMove(-1f, 0f)
            }
            in 112.5f..157.5f -> {
                activeDirection = "DOWN_LEFT"
                latestOnMove(-0.75f, -0.75f)
            }
            in 157.5f..202.5f -> {
                activeDirection = "LEFT"
                latestOnMove(0f, -1f)
            }
            in 202.5f..247.5f -> {
                activeDirection = "UP_LEFT"
                latestOnMove(0.75f, -0.75f)
            }
            in 247.5f..292.5f -> {
                activeDirection = "UP"
                latestOnMove(1f, 0f)
            }
            in 292.5f..337.5f -> {
                activeDirection = "UP_RIGHT"
                latestOnMove(0.75f, 0.75f)
            }
        }
        return false
    }

    Box(
        modifier = Modifier
            .size(buttonSize * 3)
            .testTag("virtual_joystick")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val pointerId = down.id
                    down.consume()
                    val startedInCenter = processPosition(down.position, size.width.toFloat())
                    var draggedOutOfCenter = false
                    var endedUp = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            change.consume()
                            if (!change.pressed) {
                                endedUp = true
                                break
                            }
                            val inCenterNow = processPosition(change.position, size.width.toFloat())
                            if (!inCenterNow) {
                                draggedOutOfCenter = true
                            }
                        }
                    } finally {
                        if (startedInCenter && !draggedOutOfCenter && endedUp) {
                            latestOnToggleCrouch()
                        }
                        activeDirection = null
                        latestOnMove(0f, 0f)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BedrockDPadSquare(
                arrow = DPadVisualArrow.UP,
                size = buttonSize,
                isPressed = activeDirection in listOf("UP", "UP_LEFT", "UP_RIGHT")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                BedrockDPadSquare(
                    arrow = DPadVisualArrow.LEFT,
                    size = buttonSize,
                    isPressed = activeDirection in listOf("LEFT", "UP_LEFT", "DOWN_LEFT")
                )
                BedrockDPadSquare(
                    arrow = DPadVisualArrow.CENTER,
                    size = buttonSize,
                    isPressed = activeDirection == "CENTER",
                    isCrouching = isCrouching,
                    modifier = Modifier
                        .testTag("action_crouch")
                        .semantics {
                            onClick(label = if (isCrouching) "Stand Up" else "Crouch") {
                                latestOnToggleCrouch()
                                true
                            }
                        }
                )
                BedrockDPadSquare(
                    arrow = DPadVisualArrow.RIGHT,
                    size = buttonSize,
                    isPressed = activeDirection in listOf("RIGHT", "UP_RIGHT", "DOWN_RIGHT")
                )
            }

            BedrockDPadSquare(
                arrow = DPadVisualArrow.DOWN,
                size = buttonSize,
                isPressed = activeDirection in listOf("DOWN", "DOWN_LEFT", "DOWN_RIGHT")
            )
        }
    }
}

@Composable
private fun BedrockDPadSquare(
    arrow: DPadVisualArrow,
    size: Dp,
    isPressed: Boolean,
    isCrouching: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isCenterCrouched = arrow == DPadVisualArrow.CENTER && isCrouching
    val outerBorder = when {
        isPressed -> McColors.EmeraldGlow
        isCenterCrouched -> McColors.GoldAccent
        else -> McColors.OuterBorder
    }
    val highlightColor = when {
        isPressed -> Color(0xFF3E6E32)
        isCenterCrouched -> Color(0xFF9E7A26)
        else -> Color(0xFF5D616B)
    }
    val baseColor = when {
        isPressed -> Color(0xD42A3A26)
        isCenterCrouched -> Color(0xD93E2F10)
        else -> Color(0xAD202227)
    }
    val glyphColor = when {
        isPressed -> Color(0xFFDCFFE0)
        isCenterCrouched -> Color(0xFFFFE58A)
        else -> McColors.TextLight
    }

    Box(
        modifier = modifier
            .size(size)
            .background(outerBorder)
            .padding(1.5.dp)
            .background(highlightColor)
            .padding(1.5.dp)
            .background(baseColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val w = this.size.width
            val h = this.size.height
            when (arrow) {
                DPadVisualArrow.CENTER -> {
                    // Crisp crouch chevron icon (Minecraft Bedrock sneak diamond/bars)
                    val p = Path().apply {
                        moveTo(w * 0.50f, h * 0.16f)
                        lineTo(w * 0.84f, h * 0.50f)
                        lineTo(w * 0.50f, h * 0.84f)
                        lineTo(w * 0.16f, h * 0.50f)
                        close()
                    }
                    if (isCrouching) {
                        drawPath(p, color = glyphColor)
                    } else {
                        drawPath(p, color = glyphColor.copy(alpha = 0.85f), style = Stroke(width = 2.4f))
                        drawRect(
                            color = glyphColor.copy(alpha = 0.72f),
                            topLeft = Offset(w * 0.40f, h * 0.40f),
                            size = androidx.compose.ui.geometry.Size(w * 0.20f, h * 0.20f)
                        )
                    }
                }
                DPadVisualArrow.UP -> {
                    val p = Path().apply {
                        moveTo(w * 0.50f, h * 0.18f)
                        lineTo(w * 0.84f, h * 0.72f)
                        lineTo(w * 0.16f, h * 0.72f)
                        close()
                    }
                    drawPath(p, color = glyphColor)
                }
                DPadVisualArrow.DOWN -> {
                    val p = Path().apply {
                        moveTo(w * 0.50f, h * 0.82f)
                        lineTo(w * 0.84f, h * 0.28f)
                        lineTo(w * 0.16f, h * 0.28f)
                        close()
                    }
                    drawPath(p, color = glyphColor)
                }
                DPadVisualArrow.LEFT -> {
                    val p = Path().apply {
                        moveTo(w * 0.18f, h * 0.50f)
                        lineTo(w * 0.72f, h * 0.16f)
                        lineTo(w * 0.72f, h * 0.84f)
                        close()
                    }
                    drawPath(p, color = glyphColor)
                }
                DPadVisualArrow.RIGHT -> {
                    val p = Path().apply {
                        moveTo(w * 0.82f, h * 0.50f)
                        lineTo(w * 0.28f, h * 0.16f)
                        lineTo(w * 0.28f, h * 0.84f)
                        close()
                    }
                    drawPath(p, color = glyphColor)
                }
            }
        }
    }
}

/**
 * Iconic Modern Minecraft Bedrock Ore UI Hotbar:
 * Sharp obsidian bar frame with bold white/emerald selected slot highlight & >= 48dp touch height.
 */
@Composable
private fun HotbarRow(
    slots: List<ItemStack>,
    selectedIndex: Int,
    onSelectSlot: (Int) -> Unit,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val slotWidth = if (maxWidth < 500.dp) 36.dp else 44.dp
        val iconSize = if (maxWidth < 500.dp) 22.dp else 28.dp

        Box(
            modifier = Modifier
                .testTag("hotbar_container")
                .background(McColors.OuterBorder)
                .padding(2.dp)
                .background(Color(0xD91A1B1F))
                .border(1.dp, Color(0xFF474A54))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEachIndexed { index, stack ->
                    val isSelected = index == selectedIndex
                    val outerFrame = if (isSelected) Color(0xFFF8F9FC) else Color(0xFF33363E)
                    val innerBg = if (isSelected) Color(0xFF333740) else Color(0xFF1B1C20)

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .width(slotWidth)
                            .height(48.dp)
                            .background(outerFrame)
                            .padding(if (isSelected) 2.5.dp else 1.5.dp)
                            .background(innerBg)
                            .clickable {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                onSelectSlot(index)
                            }
                            .testTag("hotbar_slot_$index"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(McColors.EmeraldGlow)
                            )
                        }
                        if (!stack.isEmpty) {
                            IsometricBlockIcon(block = stack.type, size = iconSize)
                            if (stack.count > 1) {
                                Text(
                                    text = "${stack.count}",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color(0xCC0D0E10))
                                        .padding(horizontal = 3.dp, vertical = 0.5.dp)
                                )
                            }
                            if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                                val frac = stack.durabilityFraction
                                val barColor = when {
                                    frac > 0.55f -> McColors.EmeraldGlow
                                    frac > 0.25f -> McColors.GoldAccent
                                    else -> Color(0xFFEF4444)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.5.dp)
                                        .height(3.dp)
                                        .background(Color(0xEE090A0D))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .fillMaxHeight()
                                            .background(barColor)
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(3.dp)
                                    .background(Color(0xFF343740))
                            )
                        }
                    }
                }

                // Sharp Modern Ore UI Inventory Drawer Button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .width(slotWidth)
                        .height(48.dp)
                        .background(McColors.OuterBorder)
                        .padding(1.5.dp)
                        .background(Color(0xFF565A64))
                        .padding(1.5.dp)
                        .background(Color(0xFF32353C))
                        .clickable {
                            GameSoundEngine.play(GameSound.UI_CLICK)
                            onOpenInventory()
                        }
                        .testTag("inventory_drawer_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = "Open Inventory",
                        tint = McColors.TextLight,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
