package com.example.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine

/**
 * Shared Minecraft-styled palette and pixel-beveled UI primitives.
 * Uses crisp 3D inset/outset pixel bevels, high-contrast drop-shadow typography,
 * and >= 48dp accessible touch targets without layout overflows.
 */
object McColors {
    val OuterBorder = Color(0xFF141517)

    // Classic light stone GUI (#C6C6C6)
    val StonePanelBg = Color(0xFFC6C6C6)
    val StonePanelLight = Color(0xFFF3F3F3)
    val StonePanelDark = Color(0xFF555555)

    // Bedrock dark slate GUI (#2D2E32)
    val DarkPanelBg = Color(0xFF2B2C30)
    val DarkPanelLight = Color(0xFF474950)
    val DarkPanelDark = Color(0xFF1A1B1E)
    val DarkInsetBg = Color(0xFF1B1C20)

    // Recessed Inventory Slot (#8B8B8B)
    val SlotBg = Color(0xFF8B8B8B)
    val SlotHoverBg = Color(0xFFA6A6A6)
    val SlotShadow = Color(0xFF373737)
    val SlotHighlight = Color(0xFFFFFFFF)

    // Buttons
    val GreenBase = Color(0xFF3C8527)
    val GreenLight = Color(0xFF66B849)
    val GreenDark = Color(0xFF1D4D13)

    val StoneBtnBase = Color(0xFFC8C9CC)
    val StoneBtnLight = Color(0xFFF2F2F4)
    val StoneBtnDark = Color(0xFF5E6064)

    val DarkBtnBase = Color(0xFF4B4D52)
    val DarkBtnLight = Color(0xFF6D7077)
    val DarkBtnDark = Color(0xFF292A2D)

    val DangerBase = Color(0xFFB3312C)
    val DangerLight = Color(0xFFD9534F)
    val DangerDark = Color(0xFF691A17)

    // Typography & Accents
    val SplashYellow = Color(0xFFFFFF55)
    val GoldAccent = Color(0xFFE0B23D)
    val TextLight = Color(0xFFF7F7F7)
    val TextDark = Color(0xFF1E1E1F)
    val TextMuted = Color(0xFFB2B5BD)
    val TextDarkMuted = Color(0xFF4A4A4E)
}

enum class McButtonStyle {
    PRIMARY_GREEN,
    STONE,
    DARK_STONE,
    DANGER
}

/**
 * Procedural pixel-tiled Minecraft dirt/deepslate mosaic backdrop for menu screens.
 */
@Composable
fun MinecraftTiledBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val tilePx = 22.dp.toPx()
                val cols = (size.width / tilePx).toInt() + 2
                val rows = (size.height / tilePx).toInt() + 2
                val shades = arrayOf(
                    Color(0xFF1E1A18),
                    Color(0xFF231E1B),
                    Color(0xFF191614),
                    Color(0xFF27211D),
                    Color(0xFF1B1816)
                )

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val hash = ((c * 73856093) xor (r * 19349663)) and 0x7FFFFFFF
                        val color = shades[hash % shades.size]
                        drawRect(
                            color = color,
                            topLeft = Offset(c * tilePx, r * tilePx),
                            size = Size(tilePx + 0.5f, tilePx + 0.5f)
                        )
                    }
                }

                // Subtle top-to-bottom atmospheric vignette
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0x44000000),
                            Color(0x18000000),
                            Color(0x66000000)
                        )
                    ),
                    size = size
                )
            },
        content = content
    )
}

/**
 * Pixel-beveled Minecraft panel (outset 3D stone border with dark outer outline).
 */
@Composable
fun MinecraftBeveledPanel(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = false,
    borderWidth: Dp = 2.dp,
    bevelWidth: Dp = 2.5.dp,
    contentPadding: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = if (darkTheme) McColors.DarkPanelBg else McColors.StonePanelBg
    val light = if (darkTheme) McColors.DarkPanelLight else McColors.StonePanelLight
    val dark = if (darkTheme) McColors.DarkPanelDark else McColors.StonePanelDark

    Box(
        modifier = modifier
            .background(McColors.OuterBorder)
            .padding(borderWidth)
            .drawBehind {
                val bw = bevelWidth.toPx()
                drawRect(color = bg)
                // Top highlight
                drawRect(color = light, topLeft = Offset.Zero, size = Size(size.width, bw))
                // Left highlight
                drawRect(color = light, topLeft = Offset.Zero, size = Size(bw, size.height))
                // Bottom shadow
                drawRect(
                    color = dark,
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                // Right shadow
                drawRect(
                    color = dark,
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )
            }
            .padding(bevelWidth)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Recessed 3D pixel container (dark top-left shadow, bright bottom-right highlight),
 * authentic to Minecraft inventory wells, search boxes, and inset panes.
 */
@Composable
fun MinecraftInsetBox(
    modifier: Modifier = Modifier,
    backgroundColor: Color = McColors.SlotBg,
    bevelWidth: Dp = 2.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .drawBehind {
                val bw = bevelWidth.toPx()
                drawRect(color = backgroundColor)
                // Top & Left dark recessed shadow
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(bw, size.height))
                // Bottom & Right highlight lip
                drawRect(
                    color = McColors.SlotHighlight.copy(alpha = 0.72f),
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                drawRect(
                    color = McColors.SlotHighlight.copy(alpha = 0.72f),
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )
            }
            .padding(bevelWidth),
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * Authentic Minecraft Bedrock pixel-beveled button with >= 48dp accessible touch height.
 */
@Composable
fun MinecraftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: McButtonStyle = McButtonStyle.DARK_STONE,
    leadingIcon: ImageVector? = null,
    fontSize: TextUnit = 15.sp,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val (base, light, dark, textColor) = when (style) {
        McButtonStyle.PRIMARY_GREEN -> Quad(
            McColors.GreenBase, McColors.GreenLight, McColors.GreenDark, Color.White
        )
        McButtonStyle.STONE -> Quad(
            McColors.StoneBtnBase, McColors.StoneBtnLight, McColors.StoneBtnDark, McColors.TextDark
        )
        McButtonStyle.DARK_STONE -> Quad(
            McColors.DarkBtnBase, McColors.DarkBtnLight, McColors.DarkBtnDark, Color.White
        )
        McButtonStyle.DANGER -> Quad(
            McColors.DangerBase, McColors.DangerLight, McColors.DangerDark, Color.White
        )
    }

    val topLeftBevel = if (isPressed) dark else light
    val bottomRightBevel = if (isPressed) light else dark
    val fill = if (isPressed) dark.copy(alpha = 0.92f) else base

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .background(McColors.OuterBorder)
            .padding(2.dp)
            .drawBehind {
                val bw = 2.5.dp.toPx()
                val bottomLip = if (isPressed) 1.5.dp.toPx() else 3.5.dp.toPx()
                drawRect(color = fill)
                drawRect(color = topLeftBevel, topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = topLeftBevel, topLeft = Offset.Zero, size = Size(bw, size.height))
                drawRect(
                    color = bottomRightBevel,
                    topLeft = Offset(0f, size.height - bottomLip),
                    size = Size(size.width, bottomLip)
                )
                drawRect(
                    color = bottomRightBevel,
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    GameSoundEngine.play(GameSound.UI_CLICK)
                    onClick()
                }
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = if (isPressed) Modifier.offset(y = 1.dp) else Modifier
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = if (text.isEmpty()) "Action" else null,
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
                if (text.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
            if (text.isNotEmpty()) {
                MinecraftShadowText(
                    text = text,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    shadowColor = if (style == McButtonStyle.STONE) Color(0x55FFFFFF) else Color(0xAA000000),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Pixel-beveled Minecraft [X] Close button with guaranteed 48dp touch target.
 */
@Composable
fun MinecraftCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 36.dp
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .background(McColors.OuterBorder)
                .padding(1.5.dp)
                .drawBehind {
                    val bw = 2.dp.toPx()
                    drawRect(color = McColors.StoneBtnBase)
                    drawRect(color = McColors.StoneBtnLight, size = Size(size.width, bw))
                    drawRect(color = McColors.StoneBtnLight, size = Size(bw, size.height))
                    drawRect(
                        color = McColors.StoneBtnDark,
                        topLeft = Offset(0f, size.height - bw),
                        size = Size(size.width, bw)
                    )
                    drawRect(
                        color = McColors.StoneBtnDark,
                        topLeft = Offset(size.width - bw, 0f),
                        size = Size(bw, size.height)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = McColors.TextDark,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Crisp Minecraft-style text with 1.5dp drop shadow and built-in ellipsis protection.
 */
@Composable
fun MinecraftShadowText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Bold,
    fontFamily: FontFamily = FontFamily.SansSerif,
    color: Color = McColors.TextLight,
    shadowColor: Color = Color(0xCC000000),
    letterSpacing: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1
) {
    Box(modifier = modifier) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            color = shadowColor,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(x = 1.5.dp, y = 1.5.dp)
        )
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            color = color,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
