package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.engine.BlockType
import com.example.game.engine.GameRenderer
import com.example.game.engine.ItemStack
import com.example.game.engine.Player
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Authentic Minecraft Pocket Edition (MCPE) Touch Interface:
 * - NO Crosshair.
 * - NO separate Break and Place buttons or proximity action popups.
 * - Interactive MCPE Hollow Circle that fills from the center during block mining.
 * - Direct block placement/interaction on quick tap.
 * - Reliable single-stream gesture handlers so buttons never lock or stick.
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
    pickupToast: String? = null
) {
    // Touch circle state and position
    var touchPos by remember { mutableStateOf<Offset?>(null) }
    var isHoldingDown by remember { mutableStateOf(false) }
    var lastLookPos by remember { mutableStateOf<Offset?>(null) }
    var uiIsMining by remember { mutableStateOf(false) }
    var uiMiningProgress by remember { mutableFloatStateOf(0f) }

    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val selectedBlock = hotbarSlots.getOrElse(selectedSlotIndex) { ItemStack.EMPTY }.let {
        if (it.isEmpty) BlockType.AIR else it.type
    }
    val latestSelectedBlock by rememberUpdatedState(selectedBlock)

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
        // Covers game screen outside the D-Pad (200dp wide) and hotbar (80dp high)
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

                        // Calculate screen-space coordinates within the entire SurfaceView
                        val padStartPx = with(density) { 200.dp.toPx() }
                        val globalScreenX = initialPos.x + padStartPx
                        val globalScreenY = initialPos.y

                        // Check if user tapped a Cow mob before raycasting blocks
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

                                // Switch cleanly to smooth camera look once finger moves beyond mine slop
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
            // ---------------- 2. MCPE HOLLOW BREAKING & LOOK RETICLE CIRCLE ----------------
            if (isHoldingDown && touchPos != null) {
                val pos = touchPos!!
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

                        // Outer Hollow Circle Border
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.55f),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 5.5f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.95f),
                            radius = maxRadius,
                            center = center,
                            style = Stroke(width = 3.6f)
                        )

                        // If mining a block, fill from center outward
                        if (uiIsMining || renderer.isMining) {
                            val fillProgress = if (uiMiningProgress > 0f) uiMiningProgress else renderer.miningProgress
                            val fillRadius = maxRadius * fillProgress.coerceIn(0f, 1f)
                            if (fillRadius > 1f) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.88f),
                                    radius = fillRadius,
                                    center = center
                                )
                            }
                        }

                        // Center focus dot
                        drawCircle(
                            color = Color.White,
                            radius = 3.5f,
                            center = center
                        )
                    }
                }
            }
        }

        // ---------------- 3. CLEAN TOP BAR (PAUSE BUTTON ONLY) ----------------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            BedrockPauseButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_settings_button")
            )
        }

        // ---------------- 4. BEDROCK SQUARE CROSS D-PAD ----------------
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 16.dp)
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
                .padding(end = 68.dp, bottom = 84.dp)
        ) {
            BedrockJumpButton(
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

        // ---------------- 5.5 PICKUP TOAST ABOVE HOTBAR ----------------
        if (!pickupToast.isNullOrEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 62.dp),
                shape = RoundedCornerShape(4.dp),
                color = Color(0xBB18181B),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF52525B))
            ) {
                Text(
                    text = pickupToast,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // ---------------- 6. BOTTOM HOTBAR ----------------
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

/**
 * Redesigned Bedrock Jump button:
 * Responds immediately on press down and resets cleanly in `finally` so it never sticks.
 */
@Composable
private fun BedrockJumpButton(
    onPressChanged: (Boolean) -> Unit,
    onAccessibilityClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestOnPress by rememberUpdatedState(onPressChanged)

    val outerShadow = if (isPressed) Color(0xFFB8B8B8) else Color(0xFF2A2A2A)
    val innerHighlight = if (isPressed) Color(0xFF373737) else Color(0xFFB8B8B8)
    val faceBg = if (isPressed) Color(0xFF6B6B6B) else Color(0xFF8B8B8B)

    Box(
        modifier = modifier
            .size(62.dp)
            .clip(RoundedCornerShape(4.dp))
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
            .padding(top = 1.dp, start = 1.dp, end = 3.dp, bottom = 3.dp)
            .background(innerHighlight, RoundedCornerShape(3.dp))
            .padding(top = 2.dp, start = 2.dp, end = 1.5.dp, bottom = 1.5.dp)
            .background(faceBg, RoundedCornerShape(2.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "▲",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = if (isPressed) Modifier.offset(y = 1.dp) else Modifier
        )
    }
}

/**
 * Authentic Minecraft Bedrock Pause button with guaranteed 48dp touch target.
 */
@Composable
private fun BedrockPauseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val outerColor = if (isPressed) Color(0xFFB8B8B8) else Color(0xFF373737)
    val highlightColor = if (isPressed) Color(0xFF373737) else Color(0xFFB8B8B8)
    val faceColor = if (isPressed) Color(0xFF6B6B6B) else Color(0xFF8B8B8B)

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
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
                .clip(RoundedCornerShape(3.dp))
                .background(outerColor)
                .padding(top = 1.dp, start = 1.dp, end = 2.dp, bottom = 2.dp)
                .background(highlightColor, RoundedCornerShape(2.dp))
                .padding(top = 2.dp, start = 2.dp, end = 1.dp, bottom = 1.dp)
                .background(faceColor, RoundedCornerShape(2.dp)),
            contentAlignment = Alignment.Center
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    modifier = Modifier
                        .size(width = 3.5.dp, height = 14.dp)
                        .background(Color.White)
                )
                Box(
                    modifier = Modifier
                        .size(width = 3.5.dp, height = 14.dp)
                        .background(Color.White)
                )
            }
        }
    }
}

/**
 * Authentic Bedrock Cross D-Pad:
 * Uses a single `awaitEachGesture` stream with guaranteed `finally` reset so controls never stick.
 */
@Composable
private fun BedrockCrossDPad(
    onMove: (forward: Float, right: Float) -> Unit
) {
    val buttonSize = 60.dp
    var activeDirection by remember { mutableStateOf<String?>(null) }
    val latestOnMove by rememberUpdatedState(onMove)

    fun processPosition(offset: Offset, sizePx: Float) {
        val center = sizePx / 2f
        val dx = offset.x - center
        val dy = offset.y - center
        val dist = sqrt(dx * dx + dy * dy)

        // Center deadzone: passive anchor (proportion of D-Pad width -> density independent)
        if (dist < sizePx * 0.16f) {
            activeDirection = "CENTER"
            latestOnMove(0f, 0f)
            return
        }

        // Calculate 8-way directional movement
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
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Row 1: UP button
            BedrockDPadSquare(
                symbol = "▲",
                size = buttonSize,
                isPressed = activeDirection in listOf("UP", "UP_LEFT", "UP_RIGHT")
            )

            // Row 2: LEFT, CENTER (PASSIVE), RIGHT
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                BedrockDPadSquare(
                    symbol = "◄",
                    size = buttonSize,
                    isPressed = activeDirection in listOf("LEFT", "UP_LEFT", "DOWN_LEFT")
                )
                BedrockDPadSquare(
                    symbol = "•",
                    size = buttonSize,
                    isPressed = activeDirection == "CENTER"
                )
                BedrockDPadSquare(
                    symbol = "►",
                    size = buttonSize,
                    isPressed = activeDirection in listOf("RIGHT", "UP_RIGHT", "DOWN_RIGHT")
                )
            }

            // Row 3: DOWN button
            BedrockDPadSquare(
                symbol = "▼",
                size = buttonSize,
                isPressed = activeDirection in listOf("DOWN", "DOWN_LEFT", "DOWN_RIGHT")
            )
        }
    }
}

@Composable
private fun BedrockDPadSquare(
    symbol: String,
    size: androidx.compose.ui.unit.Dp,
    isPressed: Boolean
) {
    val highlightColor = if (isPressed) Color(0xFF373737) else Color(0xFFB8B8B8)
    val shadowColor = if (isPressed) Color(0xFFB8B8B8) else Color(0xFF2A2A2A)
    val baseColor = if (isPressed) Color(0xFF6E6E6E) else Color(0xFF8B8B8B)

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(2.dp))
            .background(shadowColor)
            .padding(top = 1.dp, start = 1.dp, end = 2.dp, bottom = 2.dp)
            .background(highlightColor, RoundedCornerShape(1.dp))
            .padding(top = 1.5.dp, start = 1.5.dp, end = 1.dp, bottom = 1.dp)
            .background(baseColor, RoundedCornerShape(1.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            fontSize = if (symbol == "•") 24.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

/**
 * Authentic Minecraft Bedrock Mobile Hotbar:
 * Supports empty slots with subtle centered inset dot.
 */
@Composable
private fun HotbarRow(
    slots: List<ItemStack>,
    selectedIndex: Int,
    onSelectSlot: (Int) -> Unit,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag("hotbar_container"),
        shape = RoundedCornerShape(4.dp),
        color = Color(0xFF8B8B8B),
        border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF373737))
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            slots.forEachIndexed { index, stack ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSelected) Color(0xFFFFFFFF) else Color(0xFF373737))
                        .padding(if (isSelected) 2.5.dp else 1.5.dp)
                        .background(Color(0xFF8F8F8F))
                        .clickable { onSelectSlot(index) }
                        .testTag("hotbar_slot_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    if (!stack.isEmpty) {
                        IsometricBlockIcon(block = stack.type, size = 26.dp)
                        if (stack.count > 1) {
                            Text(
                                text = "${stack.count}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color(0x88000000))
                                    .padding(horizontal = 2.dp)
                            )
                        }
                        if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                            val frac = stack.durabilityFraction
                            val barColor = when {
                                frac > 0.55f -> Color(0xFF55E838)
                                frac > 0.25f -> Color(0xFFF5D033)
                                else -> Color(0xFFE52222)
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .height(3.dp)
                                    .background(Color(0xCC111111))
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
                        // Subtle empty slot marker
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .background(Color(0xFF707070), RoundedCornerShape(2.dp))
                        )
                    }
                }
            }

            // Inventory drawer toggle button
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF373737))
                    .padding(1.5.dp)
                    .background(Color(0xFF6B7280))
                    .clickable(onClick = onOpenInventory)
                    .testTag("inventory_drawer_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MoreHoriz,
                    contentDescription = "Open Inventory",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
