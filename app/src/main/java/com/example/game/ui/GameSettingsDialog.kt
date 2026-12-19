package com.example.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.game.engine.CameraPerspective
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.GraphicsQuality
import com.example.game.engine.NovaCraftStorage
import com.example.game.engine.StorageSyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SettingsCategory(val label: String, val icon: ImageVector) {
    TOUCH("Touch", Icons.Default.TouchApp),
    VIDEO("Video", Icons.Default.Videocam),
    AUDIO("Audio", Icons.AutoMirrored.Filled.VolumeUp),
    GAME("Game", Icons.Default.Tune)
}

/**
 * Modern Minecraft Bedrock "Ore UI" Two-Pane Settings Screen:
 * - Dark beveled Ore UI header & sidebar with emerald left-bar active tab indicator
 * - Animated sharp-edged MinecraftOreToggle switches & emerald sliders
 * - High-contrast light typography across all setting cards
 */
@Composable
fun GameSettingsDialog(
    fov: Float,
    onFovChange: (Float) -> Unit,
    sensitivity: Float,
    onSensitivityChange: (Float) -> Unit,
    fogDistance: Float,
    onFogDistanceChange: (Float) -> Unit,
    hapticsEnabled: Boolean,
    onHapticsToggle: (Boolean) -> Unit,
    invertYAxis: Boolean,
    onInvertYToggle: (Boolean) -> Unit,
    autoJumpEnabled: Boolean,
    onAutoJumpToggle: (Boolean) -> Unit,
    viewBobbingEnabled: Boolean,
    onViewBobbingToggle: (Boolean) -> Unit,
    alwaysDayEnabled: Boolean,
    onAlwaysDayToggle: (Boolean) -> Unit,
    cameraPerspective: CameraPerspective,
    onCameraPerspectiveChange: (CameraPerspective) -> Unit,
    graphicsQuality: GraphicsQuality = GraphicsQuality.BALANCED,
    onGraphicsQualityChange: (GraphicsQuality) -> Unit = {},
    soundEnabled: Boolean = true,
    onSoundEnabledToggle: (Boolean) -> Unit = {},
    soundVolume: Float = 0.85f,
    onSoundVolumeChange: (Float) -> Unit = {},
    graphicsApiLabel: String = "OpenGL ES 3.0",
    onRegenerateWorld: (() -> Unit)? = null,
    onBackToPause: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf(SettingsCategory.TOUCH) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB306080C))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val isCompactWidth = maxWidth < 500.dp
                val sidebarWidth = if (isCompactWidth) 112.dp else 156.dp

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 0.dp,
                    accentTopBarColor = McColors.EmeraldGlow,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .testTag("settings_dialog")
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // ---------------- 1. TOP ORE UI SETTINGS HEADER ----------------
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(McColors.OreHeaderBg)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onBackToPause != null) {
                                MinecraftButton(
                                    text = if (isCompactWidth) "" else "Back",
                                    leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
                                    style = McButtonStyle.DARK_STONE,
                                    fontSize = 13.sp,
                                    onClick = onBackToPause,
                                    modifier = Modifier.testTag("settings_back_button")
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }

                            MinecraftShadowText(
                                text = "Settings",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextLight,
                                modifier = Modifier.weight(1f),
                                maxLines = 1
                            )

                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 34.dp,
                                modifier = Modifier.testTag("close_settings_button")
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(McColors.OuterBorder)
                        )

                        // ---------------- 2. TWO-PANE BODY: SIDEBAR + CONTENT ----------------
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            // LEFT ORE UI CATEGORY SIDEBAR
                            Column(
                                modifier = Modifier
                                    .width(sidebarWidth)
                                    .fillMaxHeight()
                                    .background(McColors.OreBgDeep)
                                    .verticalScroll(rememberScrollState())
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                for (category in SettingsCategory.values()) {
                                    McSettingsCategoryTab(
                                        category = category,
                                        isSelected = selectedCategory == category,
                                        onClick = { selectedCategory = category },
                                        modifier = Modifier.testTag("settings_tab_${category.name.lowercase()}")
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(McColors.OuterBorder)
                            )

                            // RIGHT SCROLLABLE SETTINGS PANE
                            MinecraftInsetBox(
                                backgroundColor = McColors.OreBg,
                                bevelWidth = 1.5.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    when (selectedCategory) {
                                        SettingsCategory.TOUCH -> {
                                            MinecraftOreSectionTitle(text = "TOUCH CONTROLS", accentColor = McColors.EmeraldGlow)

                                            McSliderSetting(
                                                title = "Touch Sensitivity",
                                                subtitle = "Camera look speed",
                                                valueText = "${"%.1f".format(sensitivity)}x",
                                                value = sensitivity,
                                                valueRange = 0.5f..2.5f,
                                                onValueChange = onSensitivityChange,
                                                testTag = "sensitivity_slider"
                                            )

                                            McToggleSetting(
                                                title = "Invert Y-Axis",
                                                subtitle = "Flip vertical touch look direction",
                                                checked = invertYAxis,
                                                onCheckedChange = onInvertYToggle,
                                                testTag = "invert_y_switch"
                                            )

                                            McToggleSetting(
                                                title = "Auto-Jump",
                                                subtitle = "Automatically jump over 1-block ledges",
                                                checked = autoJumpEnabled,
                                                onCheckedChange = onAutoJumpToggle,
                                                testTag = "auto_jump_switch"
                                            )

                                            McToggleSetting(
                                                title = "Vibration Feedback",
                                                subtitle = "Haptic pulse when mining or placing blocks",
                                                checked = hapticsEnabled,
                                                onCheckedChange = onHapticsToggle,
                                                testTag = "haptics_switch"
                                            )
                                        }

                                        SettingsCategory.VIDEO -> {
                                            MinecraftOreSectionTitle(text = "VIDEO & CAMERA", accentColor = McColors.DiamondAccent)

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(McColors.OreSurface)
                                                    .border(1.dp, McColors.OreDivider)
                                                    .padding(11.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "Camera Perspective",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = McColors.TextLight
                                                )
                                                Text(
                                                    text = "Choose First Person (default) or Third Person views",
                                                    fontSize = 11.sp,
                                                    color = McColors.TextMuted
                                                )

                                                CameraPerspectiveOptions(
                                                    selected = cameraPerspective,
                                                    onSelect = onCameraPerspectiveChange,
                                                    isRow = !isCompactWidth
                                                )
                                            }

                                            McSliderSetting(
                                                title = "Field of View (FOV)",
                                                subtitle = "Camera viewing angle",
                                                valueText = "${fov.toInt()}°",
                                                value = fov,
                                                valueRange = 50f..95f,
                                                onValueChange = onFovChange,
                                                testTag = "fov_slider"
                                            )

                                            McSliderSetting(
                                                title = "Render Distance Fog",
                                                subtitle = "Atmospheric horizon distance",
                                                valueText = "${fogDistance.toInt()}m",
                                                value = fogDistance,
                                                valueRange = 30f..80f,
                                                onValueChange = onFogDistanceChange,
                                                testTag = "fog_slider"
                                            )

                                            McToggleSetting(
                                                title = "View Bobbing",
                                                subtitle = "Subtle camera & hand motion while walking",
                                                checked = viewBobbingEnabled,
                                                onCheckedChange = onViewBobbingToggle,
                                                testTag = "view_bobbing_switch"
                                            )

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(McColors.OreSurface)
                                                    .border(1.dp, McColors.OreDivider)
                                                    .padding(11.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "Graphics Quality (Resolution Scale)",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = McColors.TextLight
                                                )
                                                Text(
                                                    text = "Lower resolution boosts FPS on 4 GB devices",
                                                    fontSize = 11.sp,
                                                    color = McColors.TextMuted
                                                )
                                                GraphicsQualityOptions(
                                                    selected = graphicsQuality,
                                                    onSelect = onGraphicsQualityChange,
                                                    isRow = !isCompactWidth
                                                )
                                            }

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(McColors.OreSurface)
                                                    .border(1.dp, McColors.OreDivider)
                                                    .padding(11.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Graphics Backend",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = McColors.TextMuted
                                                )
                                                Text(
                                                    text = graphicsApiLabel,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Black,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = McColors.DiamondAccent
                                                )
                                            }
                                        }

                                        SettingsCategory.AUDIO -> {
                                            MinecraftOreSectionTitle(text = "AUDIO & REALISTIC SFX", accentColor = McColors.GoldAccent)

                                            McToggleSetting(
                                                title = "Sound Effects",
                                                subtitle = "Footsteps, breaking/placing, chests, redstone, mobs & UI",
                                                checked = soundEnabled,
                                                onCheckedChange = onSoundEnabledToggle,
                                                testTag = "sound_enabled_switch"
                                            )

                                            McSliderSetting(
                                                title = "Master Volume",
                                                subtitle = "Overall game sound effect volume",
                                                valueText = "${(soundVolume * 100).toInt()}%",
                                                value = soundVolume,
                                                valueRange = 0f..1f,
                                                onValueChange = onSoundVolumeChange,
                                                testTag = "sound_volume_slider"
                                            )
                                        }

                                        SettingsCategory.GAME -> {
                                            val settingsContext = LocalContext.current
                                            val settingsScope = rememberCoroutineScope()
                                            var storageNonce by remember { mutableIntStateOf(0) }
                                            var syncStatus by remember {
                                                mutableStateOf<StorageSyncStatus?>(null)
                                            }
                                            LaunchedEffect(storageNonce) {
                                                syncStatus = withContext(Dispatchers.IO) {
                                                    NovaCraftStorage.getStatus(settingsContext)
                                                }
                                            }
                                            val requestStorageAccess = rememberStoragePermissionRequester { granted ->
                                                settingsScope.launch(Dispatchers.IO) {
                                                    if (granted) {
                                                        NovaCraftStorage.syncAllIfPermitted(settingsContext)
                                                    }
                                                    storageNonce++
                                                }
                                            }

                                            MinecraftOreSectionTitle(text = "WORLD & GAME", accentColor = McColors.EmeraldGlow)

                                            McToggleSetting(
                                                title = "Always Day",
                                                subtitle = "Lock daylight and pause day/night cycle",
                                                checked = alwaysDayEnabled,
                                                onCheckedChange = onAlwaysDayToggle,
                                                testTag = "always_day_switch"
                                            )

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(McColors.OreSurface)
                                                    .border(1.dp, McColors.OreDivider)
                                                    .padding(11.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                val st = syncStatus
                                                Text(
                                                    text = "Storage (games/novacraft)",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = McColors.TextLight
                                                )
                                                val statusSummary = when {
                                                    st == null -> "Checking storage status..."
                                                    !st.hasPermission -> "File permission not granted (saving inside app storage)."
                                                    st.novacraftFolderReady -> "Synced: games/novacraft (${st.syncedWorldCount} worlds, .txt skins active)"
                                                    !st.gamesFolderExists -> "Permission granted, no 'games' folder found on storage yet."
                                                    else -> "Ready to initialize games/novacraft."
                                                }
                                                Text(
                                                    text = statusSummary,
                                                    fontSize = 11.sp,
                                                    color = if (st?.novacraftFolderReady == true) Color(0xFF9DF284) else McColors.TextMuted
                                                )
                                                if (st != null && !st.hasPermission) {
                                                    MinecraftButton(
                                                        text = "Grant File Permission",
                                                        style = McButtonStyle.PRIMARY_GREEN,
                                                        onClick = requestStorageAccess,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("settings_grant_storage_button")
                                                    )
                                                } else if (st != null) {
                                                    MinecraftButton(
                                                        text = if (st.gamesFolderExists) "Sync games/novacraft Now" else "Create & Sync games/novacraft",
                                                        style = McButtonStyle.DARK_STONE,
                                                        onClick = {
                                                            settingsScope.launch(Dispatchers.IO) {
                                                                NovaCraftStorage.syncAllIfPermitted(
                                                                    settingsContext,
                                                                    createGamesIfMissing = !st.gamesFolderExists
                                                                )
                                                                storageNonce++
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("settings_sync_storage_button")
                                                    )
                                                }
                                            }

                                            if (onRegenerateWorld != null) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(McColors.OreSurface)
                                                        .border(1.dp, McColors.OreDivider)
                                                        .padding(11.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "Regenerate Current Terrain",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = McColors.TextLight
                                                    )
                                                    Text(
                                                        text = "Rebuilds chunks for the current world seed and resets your spawn height.",
                                                        fontSize = 11.sp,
                                                        color = McColors.TextMuted
                                                    )
                                                    MinecraftButton(
                                                        text = "Regenerate World",
                                                        style = McButtonStyle.DARK_STONE,
                                                        onClick = {
                                                            onRegenerateWorld()
                                                            onDismiss()
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("regenerate_world_button")
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(McColors.OreSurface)
                                                    .border(1.dp, McColors.OreDivider)
                                                    .padding(11.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Version",
                                                    fontSize = 12.sp,
                                                    color = McColors.TextMuted
                                                )
                                                Text(
                                                    text = "NovaCraft v${BuildConfig.VERSION_NAME}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color(0xFF9DF284)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun McSettingsCategoryTab(
    category: SettingsCategory,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) McColors.OreSurfaceElevated else Color.Transparent
    val contentColor = if (isSelected) McColors.TextLight else McColors.TextMuted

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(bg)
            .then(if (isSelected) Modifier.border(1.dp, McColors.OreHighlight) else Modifier)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            },
        contentAlignment = Alignment.CenterStart
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.5.dp)
                    .height(30.dp)
                    .background(McColors.EmeraldGlow)
            )
        }
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = category.label,
                tint = if (isSelected) McColors.EmeraldGlow else McColors.TextSubtle,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = category.label,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Black else FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun McSliderSetting(
    title: String,
    subtitle: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(McColors.OreSurface)
            .border(1.dp, McColors.OreDivider)
            .padding(horizontal = 11.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = McColors.TextLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = McColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(Color(0xFF1A2B16))
                    .border(1.dp, McColors.EmeraldGlow.copy(alpha = 0.7f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = valueText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF9DF284),
                    maxLines = 1
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = McColors.TextLight,
                activeTrackColor = McColors.GreenBase,
                inactiveTrackColor = Color(0xFF454852)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun McToggleSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .background(McColors.OreSurface)
            .border(1.dp, McColors.OreDivider)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 11.dp, vertical = 9.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = McColors.TextLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = McColors.TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        MinecraftOreToggle(checked = checked)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CameraPerspectiveOptions(
    selected: CameraPerspective,
    onSelect: (CameraPerspective) -> Unit
) {
    for (perspective in CameraPerspective.values()) {
        val tag = when (perspective) {
            CameraPerspective.FIRST_PERSON -> "camera_mode_fps"
            CameraPerspective.THIRD_PERSON_BACK -> "camera_mode_third_back"
            CameraPerspective.THIRD_PERSON_FRONT -> "camera_mode_third_front"
        }
        CameraOptionChip(
            label = perspective.label,
            isSelected = selected == perspective,
            onClick = { onSelect(perspective) },
            modifier = Modifier
                .weight(1f)
                .testTag(tag)
        )
    }
}

@Composable
private fun CameraPerspectiveOptions(
    selected: CameraPerspective,
    onSelect: (CameraPerspective) -> Unit,
    isRow: Boolean
) {
    if (isRow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CameraPerspectiveOptions(selected = selected, onSelect = onSelect)
        }
    } else {
        for (perspective in CameraPerspective.values()) {
            val tag = when (perspective) {
                CameraPerspective.FIRST_PERSON -> "camera_mode_fps"
                CameraPerspective.THIRD_PERSON_BACK -> "camera_mode_third_back"
                CameraPerspective.THIRD_PERSON_FRONT -> "camera_mode_third_front"
            }
            CameraOptionChip(
                label = perspective.label,
                isSelected = selected == perspective,
                onClick = { onSelect(perspective) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(tag)
            )
        }
    }
}

@Composable
private fun CameraOptionChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val border = if (isSelected) McColors.EmeraldGlow else McColors.OuterBorder
    val bg = if (isSelected) Color(0xFF24451C) else McColors.OreBgDeep

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .background(border)
            .padding(1.5.dp)
            .background(bg)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = Color(0xFF9DF284),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Black else FontWeight.SemiBold,
                color = if (isSelected) Color(0xFFDCFFE0) else McColors.TextLight,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GraphicsQualityOptions(
    selected: GraphicsQuality,
    onSelect: (GraphicsQuality) -> Unit,
    isRow: Boolean
) {
    if (isRow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (quality in GraphicsQuality.values()) {
                CameraOptionChip(
                    label = quality.label,
                    isSelected = selected == quality,
                    onClick = { onSelect(quality) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("graphics_quality_${quality.name.lowercase()}")
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (quality in GraphicsQuality.values()) {
                CameraOptionChip(
                    label = quality.label,
                    isSelected = selected == quality,
                    onClick = { onSelect(quality) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("graphics_quality_${quality.name.lowercase()}")
                )
            }
        }
    }
}
