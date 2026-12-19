package com.example.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
 * Polished Minecraft Pocket Edition / Bedrock Touch Interface (NovaCraft 1.1.5 Part 3):
 * - Sleek top HUD bar: compact non-blocking Coordinates & Sky pill + Quick Camera toggle + Pause
 * - Crisp Canvas-drawn directional vectors on D-Pad & Jump (flight-tinted when flying)
 * - Refined Obsidian-beveled Hotbar with floating held-item title banner & 48dp touch targets
 * - Interactive MCPE Hollow Reticle Circle during mining + quick tap placement/interaction
 * - Reliable single-stream gesture handlers with guaranteed `finally` reset so buttons never stick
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
    pickupToast: String? = null,
    cameraPerspective: CameraPerspective = CameraPerspective.FIRST_PERSON,
    onCycleCameraPerspective: () -> Unit = {}
) {
    // Touch circle state and position
    var touchPos by remember { mutableStateOf<Offset?>(null) }
    var isHoldingDown by remember { mutableStateOf(false) }
    var lastLookPos by remember { mutableStateOf<Offset?>(null) }
    var uiIsMining by remember { mutableStateOf(false) }
    var uiMiningProgress by remember { mutableFloatStateOf(0f) }

    // Live lightweight coordinate ticker for top-left HUD pill (~10 Hz, zero GC)
    var coordX by remember { mutableIntStateOf(floor(player.posX).toInt()) }
    var coordY by remember { mutableIntStateOf(floor(player.posY).toInt()) }
    var coordZ by remember { mutableIntStateOf(floor(player.posZ).toInt()) }
    var isFlyingHud by remember { mutableStateOf(player.isFlying) }
    var isDayHud by remember { mutableStateOf(renderer.timeOfDay < 0.50f) }

    LaunchedEffect(player, renderer) {
        while (true) {
            coordX = floor(player.posX).toInt()
            coordY = floor(player.posY).toInt()
            coordZ = floor(player.posZ).toInt()
            isFlyingHud = player.isFlying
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

    // Floating held item label shown briefly when switching slots or equipping an item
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

    // Synchronize UI mining state and guarantee all movement/mining inputs clear on exit or dialog open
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
        // ---------------- 1. MCPE SCREEN TOUCH CONTROLLER (LOOK / TAP / MINE) ----------------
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
            // ---------------- 2. POLISHED MCPE HOLLOW BREAKING & LOOK RETICLE ----------------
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
                            color = Color(0x880B0E14),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 6f)
                        )
                        drawCircle(
                            color = Color(0xF0F4F7FC),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 3.2f)
                        )

                        if (uiIsMining || renderer.isMining) {
                            val fillProgress = (if (uiMiningProgress > 0f) uiMiningProgress else renderer.miningProgress)
                                .coerceIn(0f, 1f)
                            val fillRadius = maxRadius * fillProgress
                            if (fillRadius > 1f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xE0FFFFFF), Color(0x99DDE8FF)),
                                        center = center,
                                        radius = fillRadius
                                    ),
                                    radius = fillRadius,
                                    center = center
                                )
                            }
                            drawArc(
                                color = Color(0xFF55E838),
                                startAngle = -90f,
                                sweepAngle = 360f * fillProgress,
                                useCenter = false,
                                style = Stroke(width = 3.8f, cap = StrokeCap.Round)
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

        // ---------------- 3. SAFE-AREA HUD OVERLAY ----------------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // Top HUD Bar: Left Coordinate/Sky Pill + Right Camera Toggle & Pause
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Non-interactive translucent HUD telemetry pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0x99111622),
                    border = BorderStroke(1.dp, Color(0x44CBD5E1))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isDayHud) Color(0xFFFACC15) else Color(0xFF93C5FD))
                        )
                        Text(
                            text = "Pos: $coordX, $coordY, $coordZ",
                            color = Color(0xFFF1F5F9),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        if (isFlyingHud) {
                            Text(
                                text = "FLY",
                                color = Color(0xFF38BDF8),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .background(Color(0x440EA5E9), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                // Right Top Controls: Quick Perspective Switcher + Pause Button
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when (cameraPerspective) {
                                    CameraPerspective.FIRST_PERSON -> "1P"
                                    CameraPerspective.THIRD_PERSON_BACK -> "3B"
                                    CameraPerspective.THIRD_PERSON_FRONT -> "3F"
                                },
                                color = Color(0xFFE2E8F0),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    BedrockPauseButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_settings_button")
                    )
                }
            }

            // ---------------- 4. BEDROCK SQUARE CROSS D-PAD ----------------
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 14.dp)
            ) {
                BedrockCrossDPad(
                    onMove = { forward, right ->
                        player.inputForward = forward
                        player.inputRight = right
                    }
                )
            }

            // ---------------- 5. REDESIGNED BEDROCK JUMP BUTTON ----------------
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 78.dp)
            ) {
                BedrockJumpButton(
                    isFlying = isFlyingHud,
                    onPressChanged = { pressed ->
                        if (pressed) {
                            player.inputJump = true
                        } else if (player.isFlying) {
                            player.inputJump = false
                        }
                    },
                    onAccessibilityClick = { player.inputJump = true },
                    modifier = Modifier.testTag("action_jump")
                )
            }

            // ---------------- 5.5 PICKUP TOAST & FLOATING ITEM NAME ABOVE HOTBAR ----------------
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 66.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnimatedVisibility(
                    visible = !pickupToast.isNullOrEmpty(),
                    enter = fadeIn() + scaleIn(initialScale = 0.92f),
                    exit = fadeOut() + scaleOut(targetScale = 0.92f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xCC111827),
                        border = BorderStroke(1.dp, Color(0xFF4ADE80))
                    ) {
                        Text(
                            text = pickupToast ?: "",
                            color = Color(0xFFF0FDF4),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = !heldItemLabel.isNullOrEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0x9E0F141F),
                        border = BorderStroke(1.dp, Color(0x44FFFFFF))
                    ) {
                        Text(
                            text = heldItemLabel ?: "",
                            color = Color(0xFFF8FAFC),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // ---------------- 6. POLISHED BOTTOM HOTBAR ----------------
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
    val outerShadow = if (isPressed) Color(0xFF475569) else Color(0xFF0F172A)
    val highlight = if (isPressed) Color(0xFF1E293B) else Color(0xFF64748B)
    val face = if (isPressed) Color(0xFF1E293B) else Color(0xCC283244)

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
                .size(40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(outerShadow)
                .padding(1.5.dp)
                .background(highlight, RoundedCornerShape(5.dp))
                .padding(1.5.dp)
                .background(face, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

/**
 * Polished Bedrock Jump / Flight button:
 * Crisp vector chevron drawn on Canvas + guaranteed `finally` reset so input never sticks.
 */
@Composable
private fun BedrockJumpButton(
    isFlying: Boolean,
    onPressChanged: (Boolean) -> Unit,
    onAccessibilityClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestOnPress by rememberUpdatedState(onPressChanged)

    val outerShadow = when {
        isPressed -> Color(0xFF475569)
        isFlying -> Color(0xFF0369A1)
        else -> Color(0xFF111622)
    }
    val innerHighlight = when {
        isPressed -> Color(0xFF1E293B)
        isFlying -> Color(0xFF38BDF8)
        else -> Color(0xFF7B8599)
    }
    val faceBg = when {
        isPressed -> Color(0xCC2B3445)
        isFlying -> Color(0xCC0C4A6E)
        else -> Color(0xBA2A3342)
    }

    Box(
        modifier = modifier
            .size(62.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(outerShadow)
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
            .padding(top = 1.5.dp, start = 1.5.dp, end = 2.5.dp, bottom = 2.5.dp)
            .background(innerHighlight, RoundedCornerShape(8.dp))
            .padding(1.5.dp)
            .background(faceBg, RoundedCornerShape(7.dp)),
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
            drawPath(path, color = if (isFlying) Color(0xFFBAE6FD) else Color.White)
        }
    }
}

/**
 * Polished Bedrock Pause button with guaranteed 48dp touch target.
 */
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
        Row(horizontalArrangement = Arrangement.spacedBy(3.5.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 15.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White)
            )
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 15.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White)
            )
        }
    }
}

private enum class DPadVisualArrow {
    UP, LEFT, CENTER, RIGHT, DOWN
}

/**
 * Polished Bedrock Cross D-Pad:
 * Canvas-drawn sharp vectors + guaranteed `finally` reset so movement never sticks.
 */
@Composable
private fun BedrockCrossDPad(
    onMove: (forward: Float, right: Float) -> Unit
) {
    val buttonSize = 58.dp
    var activeDirection by remember { mutableStateOf<String?>(null) }
    val latestOnMove by rememberUpdatedState(onMove)

    fun processPosition(offset: Offset, sizePx: Float) {
        val center = sizePx / 2f
        val dx = offset.x - center
        val dy = offset.y - center
        val dist = sqrt(dx * dx + dy * dy)

        if (dist < sizePx * 0.16f) {
            activeDirection = "CENTER"
            latestOnMove(0f, 0f)
            return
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
                    try {
                        processPosition(down.position, size.width.toFloat())
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            change.consume()
                            if (!change.pressed) break
                            processPosition(change.position, size.width.toFloat())
                        }
                    } finally {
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
                    isPressed = activeDirection == "CENTER"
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
    isPressed: Boolean
) {
    val highlightColor = if (isPressed) Color(0xFF334155) else Color(0xFF7B8599)
    val shadowColor = if (isPressed) Color(0xFF94A3B8) else Color(0xFF0F141F)
    val baseColor = if (isPressed) Color(0xCC3B475C) else Color(0xAD222938)
    val glyphColor = if (isPressed) Color(0xFFFDE68A) else Color(0xFFF1F5F9)

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(6.dp))
            .background(shadowColor)
            .padding(top = 1.dp, start = 1.dp, end = 2.dp, bottom = 2.dp)
            .background(highlightColor, RoundedCornerShape(5.dp))
            .padding(1.5.dp)
            .background(baseColor, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val w = this.size.width
            val h = this.size.height
            when (arrow) {
                DPadVisualArrow.CENTER -> {
                    drawCircle(color = glyphColor.copy(alpha = 0.72f), radius = w * 0.16f)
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
 * Polished Obsidian-Framed Mobile Hotbar:
 * Uses responsive sizing + guaranteed >= 48dp height touch target & clean gold/white selection highlight.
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
        val iconSize = if (maxWidth < 500.dp) 22.dp else 27.dp

        Surface(
            modifier = Modifier.testTag("hotbar_container"),
            shape = RoundedCornerShape(8.dp),
            color = Color(0xD6121722),
            border = BorderStroke(2.dp, Color(0xFF334155))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slots.forEachIndexed { index, stack ->
                    val isSelected = index == selectedIndex
                    val outerColor = if (isSelected) Color(0xFFFDF4B8) else Color(0xFF283244)
                    val innerColor = if (isSelected) Color(0xFF39465E) else Color(0xFF1A2130)

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .width(slotWidth)
                            .height(48.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(outerColor)
                            .padding(if (isSelected) 2.2.dp else 1.5.dp)
                            .background(innerColor, RoundedCornerShape(3.5.dp))
                            .clickable {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                onSelectSlot(index)
                            }
                            .testTag("hotbar_slot_$index"),
                        contentAlignment = Alignment.Center
                    ) {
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
                                        .background(Color(0xA6090D14), RoundedCornerShape(topStart = 3.dp))
                                        .padding(horizontal = 3.dp, vertical = 0.5.dp)
                                )
                            }
                            if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                                val frac = stack.durabilityFraction
                                val barColor = when {
                                    frac > 0.55f -> Color(0xFF4ADE80)
                                    frac > 0.25f -> Color(0xFFFACC15)
                                    else -> Color(0xFFEF4444)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.5.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(Color(0xCC090D14))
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
                                    .size(4.dp)
                                    .background(Color(0xFF3A465C), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }

                // Polished Inventory drawer toggle button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .width(slotWidth)
                        .height(48.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF475569))
                        .padding(1.5.dp)
                        .background(Color(0xFF2D3748), RoundedCornerShape(3.5.dp))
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
                        tint = Color(0xFFF8FAFC),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
