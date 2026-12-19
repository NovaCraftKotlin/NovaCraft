package com.example.game.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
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
 * Modern Minecraft Bedrock "Ore UI" (1.21+) design system:
 * - Sharp architectural dark deepslate/charcoal surfaces with crisp 1dp–2dp outlines
 * - Tactile 3D extruded bottom lips and subtle top specular highlights on buttons
 * - Signature Minecraft Emerald Green primary CTAs, crisp Light Slate secondary buttons,
 *   and recessed Dark Well inventory slots
 * - Accessible >= 48dp minimum touch targets across every interactive component
 */
object McColors {
    val OuterBorder = Color(0xFF0E0F12)

    // Ore UI Dark Surfaces (Primary modern Minecraft palette)
    val OreBgDeep = Color(0xFF17181B)
    val OreBg = Color(0xFF202124)
    val OreSurface = Color(0xFF2A2B2F)
    val OreSurfaceElevated = Color(0xFF34363B)
    val OreHeaderBg = Color(0xFF1C1D20)
    val OreDivider = Color(0xFF3E4046)
    val OreHighlight = Color(0xFF565962)

    // Legacy aliases mapped cleanly into the cohesive Modern Ore UI palette
    val StonePanelBg = OreSurface
    val StonePanelLight = Color(0xFF4D4F57)
    val StonePanelDark = Color(0xFF151619)

    val DarkPanelBg = OreBg
    val DarkPanelLight = Color(0xFF44464E)
    val DarkPanelDark = Color(0xFF121316)
    val DarkInsetBg = Color(0xFF141518)

    // Modern Ore UI Recessed Inventory Slots
    val SlotBg = Color(0xFF1B1C20)
    val SlotHoverBg = Color(0xFF2D3036)
    val SlotShadow = Color(0xFF0D0E10)
    val SlotHighlight = Color(0xFF464952)

    // Primary Emerald CTA (Modern Minecraft "Play" Green)
    val GreenBase = Color(0xFF3C8527)
    val GreenLight = Color(0xFF63BA47)
    val GreenLip = Color(0xFF225717)
    val GreenDark = Color(0xFF1A4212)

    // Crisp Light Slate Secondary Button (Ore UI high-contrast white/silver)
    val StoneBtnBase = Color(0xFFD6D8DC)
    val StoneBtnLight = Color(0xFFF6F7F9)
    val StoneBtnLip = Color(0xFF8B8E94)
    val StoneBtnDark = Color(0xFF63666C)

    // Dark Slate Tertiary / Toolbar Button
    val DarkBtnBase = Color(0xFF383A40)
    val DarkBtnLight = Color(0xFF575A62)
    val DarkBtnLip = Color(0xFF212226)
    val DarkBtnDark = Color(0xFF191A1D)

    // Danger Red Button
    val DangerBase = Color(0xFFC33631)
    val DangerLight = Color(0xFFE4605B)
    val DangerLip = Color(0xFF7A1D19)
    val DangerDark = Color(0xFF5C1512)

    // Accents & Typography
    val SplashYellow = Color(0xFFFFFF55)
    val GoldAccent = Color(0xFFF2C94C)
    val DiamondAccent = Color(0xFF4EE0D0)
    val EmeraldGlow = Color(0xFF5CD645)
    val TextLight = Color(0xFFF6F7F9)
    val TextDark = Color(0xFF1B1C1E)
    val TextMuted = Color(0xFFB4B8C2)
    val TextSubtle = Color(0xFF8A8F9B)
    val TextDarkMuted = Color(0xFFC6CBD4)
}

enum class McButtonStyle {
    PRIMARY_GREEN,
    STONE,
    DARK_STONE,
    DANGER
}

/**
 * Modern Minecraft Deepslate-and-Shadow mosaic backdrop with subtle atmospheric glow.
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
                val tilePx = 28.dp.toPx()
                val cols = (size.width / tilePx).toInt() + 2
                val rows = (size.height / tilePx).toInt() + 2
                val shades = arrayOf(
                    Color(0xFF16181C),
                    Color(0xFF191B20),
                    Color(0xFF131518),
                    Color(0xFF1C1F25),
                    Color(0xFF15171B)
                )

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val hash = ((c * 73856093) xor (r * 19349663)) and 0x7FFFFFFF
                        drawRect(
                            color = shades[hash % shades.size],
                            topLeft = Offset(c * tilePx, r * tilePx),
                            size = Size(tilePx + 0.5f, tilePx + 0.5f)
                        )
                    }
                }

                // Subtle modern Ore UI top emerald/teal ambient wash + soft bottom vignette
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0x283C8527),
                            Color(0x1018202C),
                            Color(0x700A0B0D)
                        )
                    ),
                    size = size
                )
            },
        content = content
    )
}

/**
 * Modern Minecraft Ore UI beveled panel with crisp 1dp–2dp dark outline,
 * top specular rim, and solid bottom lip.
 */
@Composable
fun MinecraftBeveledPanel(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = true,
    borderWidth: Dp = 2.dp,
    bevelWidth: Dp = 2.dp,
    contentPadding: Dp = 0.dp,
    accentTopBarColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = if (darkTheme) McColors.OreBg else McColors.OreSurface
    val topLight = if (darkTheme) Color(0xFF42454D) else Color(0xFF565963)
    val sideLight = if (darkTheme) Color(0xFF31333A) else Color(0xFF40424A)
    val bottomDark = if (darkTheme) Color(0xFF101114) else Color(0xFF16171B)

    Box(
        modifier = modifier
            .background(McColors.OuterBorder)
            .padding(borderWidth)
            .drawBehind {
                val bw = bevelWidth.toPx()
                drawRect(color = bg)
                // Crisp top highlight or optional accent stripe
                drawRect(
                    color = accentTopBarColor ?: topLight,
                    topLeft = Offset.Zero,
                    size = Size(size.width, if (accentTopBarColor != null) bw * 1.4f else bw)
                )
                drawRect(color = sideLight, topLeft = Offset.Zero, size = Size(bw, size.height))
                drawRect(
                    color = bottomDark,
                    topLeft = Offset(0f, size.height - bw * 1.2f),
                    size = Size(size.width, bw * 1.2f)
                )
                drawRect(
                    color = bottomDark,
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
 * Recessed modern Ore UI inset container (dark well for lists, inputs, character stages, and slots).
 */
@Composable
fun MinecraftInsetBox(
    modifier: Modifier = Modifier,
    backgroundColor: Color = McColors.DarkInsetBg,
    bevelWidth: Dp = 1.5.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .drawBehind {
                val bw = bevelWidth.toPx()
                drawRect(color = backgroundColor)
                // Dark top & left inner border
                drawRect(color = Color(0xFF0A0B0D), topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = Color(0xFF0A0B0D), topLeft = Offset.Zero, size = Size(bw, size.height))
                // Subtle bottom & right highlight lip
                drawRect(
                    color = Color(0xFF3E414A),
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                drawRect(
                    color = Color(0xFF3E414A),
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
 * Signature Modern Minecraft Ore UI 3D button with crisp top highlight,
 * deep tactile 3D bottom lip that depresses on touch, and >= 48dp touch height.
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

    val palette = when (style) {
        McButtonStyle.PRIMARY_GREEN -> ButtonPalette(
            McColors.GreenBase, McColors.GreenLight, McColors.GreenLip, McColors.GreenDark, Color.White, Color(0xAA0A1F06)
        )
        McButtonStyle.STONE -> ButtonPalette(
            McColors.StoneBtnBase, McColors.StoneBtnLight, McColors.StoneBtnLip, McColors.StoneBtnDark, McColors.TextDark, Color(0x44FFFFFF)
        )
        McButtonStyle.DARK_STONE -> ButtonPalette(
            McColors.DarkBtnBase, McColors.DarkBtnLight, McColors.DarkBtnLip, McColors.DarkBtnDark, McColors.TextLight, Color(0xBB000000)
        )
        McButtonStyle.DANGER -> ButtonPalette(
            McColors.DangerBase, McColors.DangerLight, McColors.DangerLip, McColors.DangerDark, Color.White, Color(0xAA260706)
        )
    }

    val effectiveFill = when {
        !enabled -> Color(0xFF303237)
        isPressed -> palette.lip
        else -> palette.base
    }
    val effectiveText = if (enabled) palette.textColor else Color(0xFF80848E)
    val pressOffsetY = if (isPressed && enabled) 2.dp else 0.dp

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .background(McColors.OuterBorder)
            .padding(2.dp)
            .drawBehind {
                val edgePx = 1.8.dp.toPx()
                val lipPx = if (isPressed && enabled) 1.5.dp.toPx() else 4.dp.toPx()

                // Lower 3D extruded face
                drawRect(color = if (enabled) palette.lip else Color(0xFF202226))
                // Active button face above lip
                val faceHeight = (size.height - lipPx).coerceAtLeast(1f)
                drawRect(
                    color = effectiveFill,
                    topLeft = Offset(0f, if (isPressed && enabled) 1.5.dp.toPx() else 0f),
                    size = Size(size.width, faceHeight)
                )
                if (enabled && !isPressed) {
                    // Crisp top highlight bevel
                    drawRect(color = palette.light, topLeft = Offset.Zero, size = Size(size.width, edgePx))
                    // Subtle side edge highlight
                    drawRect(
                        color = palette.light.copy(alpha = 0.65f),
                        topLeft = Offset.Zero,
                        size = Size(edgePx, faceHeight)
                    )
                    // Subtle right inner shade
                    drawRect(
                        color = palette.dark.copy(alpha = 0.45f),
                        topLeft = Offset(size.width - edgePx, 0f),
                        size = Size(edgePx, faceHeight)
                    )
                }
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
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.offset(y = pressOffsetY - 1.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = if (text.isEmpty()) "Action" else null,
                    tint = effectiveText,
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
                    fontWeight = FontWeight.ExtraBold,
                    color = effectiveText,
                    shadowColor = if (enabled) palette.shadowColor else Color.Transparent,
                    letterSpacing = 0.3.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Modern Ore UI [X] Close button with crisp dark slate styling & >= 48dp accessible touch target.
 */
@Composable
fun MinecraftCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 36.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    GameSoundEngine.play(GameSound.UI_CLICK)
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .background(McColors.OuterBorder)
                .padding(1.5.dp)
                .drawBehind {
                    val bw = 1.6.dp.toPx()
                    val lip = if (isPressed) 1.dp.toPx() else 2.6.dp.toPx()
                    val base = if (isPressed) Color(0xFF992925) else Color(0xFF3E4047)
                    val top = if (isPressed) Color(0xFF701B18) else Color(0xFF60636D)
                    val bottom = if (isPressed) Color(0xFF5A1513) else Color(0xFF23252A)
                    drawRect(color = bottom)
                    drawRect(color = base, size = Size(size.width, (size.height - lip).coerceAtLeast(1f)))
                    drawRect(color = top, size = Size(size.width, bw))
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = if (isPressed) Color.White else McColors.TextLight,
                modifier = Modifier
                    .size(18.dp)
                    .offset(y = if (isPressed) 0.5.dp else (-0.5).dp)
            )
        }
    }
}

/**
 * Modern Ore UI sharp-edged toggle switch with smooth animated thumb and emerald ON fill.
 */
@Composable
fun MinecraftOreToggle(
    checked: Boolean,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) McColors.GreenBase else Color(0xFF3D3F46),
        animationSpec = tween(140),
        label = "ore_toggle_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 26.dp else 0.dp,
        animationSpec = tween(140),
        label = "ore_toggle_thumb"
    )

    Box(
        modifier = modifier
            .width(54.dp)
            .height(28.dp)
            .background(McColors.OuterBorder)
            .padding(1.5.dp)
            .background(trackColor)
            .drawBehind {
                val hl = if (checked) McColors.GreenLight else Color(0xFF5A5D66)
                drawRect(color = hl.copy(alpha = 0.65f), size = Size(size.width, 1.5.dp.toPx()))
            }
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = 21.dp, height = 21.dp)
                .background(McColors.OuterBorder)
                .padding(1.dp)
                .drawBehind {
                    drawRect(color = Color(0xFF9EA2AB))
                    drawRect(
                        color = Color(0xFFE6E8EC),
                        size = Size(size.width, (size.height - 2.dp.toPx()).coerceAtLeast(1f))
                    )
                    drawRect(color = Color.White, size = Size(size.width, 1.5.dp.toPx()))
                }
        )
    }
}

/**
 * Subtle section accent header used inside modern Ore UI screens & modals.
 */
@Composable
fun MinecraftOreSectionTitle(
    text: String,
    accentColor: Color = McColors.EmeraldGlow,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(14.dp)
                .background(accentColor)
        )
        MinecraftShadowText(
            text = text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            color = McColors.TextLight,
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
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

private data class ButtonPalette(
    val base: Color,
    val light: Color,
    val lip: Color,
    val dark: Color,
    val textColor: Color,
    val shadowColor: Color
)
