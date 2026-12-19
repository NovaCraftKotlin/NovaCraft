package com.example.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.engine.ChatCommandEngine
import com.example.game.engine.ChatMessage
import com.example.game.engine.ChatMessageKind
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine

/**
 * Modern Minecraft Bedrock Ore UI Chat & Commands overlay.
 * Supports normal player chat and slash commands (/time, /give, /tp, /help, /clear)
 * while keeping the live world visible behind a translucent dark frame.
 */
@Composable
fun ChatDialog(
    messages: List<ChatMessage>,
    playerName: String,
    onSubmitMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    var inputState by remember { mutableStateOf(TextFieldValue("")) }
    val listState = rememberLazyListState()
    val suggestions = remember(inputState.text) {
        ChatCommandEngine.suggest(inputState.text)
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    fun submitCurrent() {
        val raw = inputState.text.trim()
        if (raw.isEmpty()) return
        GameSoundEngine.play(GameSound.UI_CLICK)
        onSubmitMessage(raw)
        inputState = TextFieldValue("")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x660B0C0E))
            .safeDrawingPadding()
            .imePadding()
            .testTag("chat_dialog")
    ) {
        // Click outside backdrop dismisses chat cleanly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clickable(enabled = false, onClick = {})
                .background(McColors.OuterBorder)
                .padding(2.dp)
                .background(Color(0xEB222429))
                .border(1.dp, Color(0xFF565A64))
        ) {
            // ---------------- HEADER BAR ----------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1A1B20))
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = McColors.EmeraldGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    MinecraftShadowText(
                        text = "Chat & Commands",
                        color = McColors.TextLight,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = playerName,
                        color = McColors.TextMuted,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(Color(0xFF282A30))
                            .border(1.dp, Color(0xFF42454E))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                onClearChat()
                            }
                            .testTag("chat_clear_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 32.dp)
                                .background(Color(0xFF2B2D34))
                                .border(1.dp, Color(0xFF4A4D57)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear Chat",
                                tint = McColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    MinecraftCloseButton(
                        onClick = {
                            GameSoundEngine.play(GameSound.UI_CLICK)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("close_chat_button")
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF41444D))
            )

            // ---------------- MESSAGE LOG WELL ----------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 210.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .background(Color(0xD9121316))
                    .border(1.dp, Color(0xFF3A3D45))
            ) {
                if (messages.isEmpty()) {
                    Text(
                        text = "No messages yet. Try /time set night, /give diamond 64, or /tp 0 ~ 0.",
                        color = McColors.TextMuted,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(12.dp)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("chat_message_list"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            ChatMessageRow(message = msg)
                        }
                    }
                }
            }

            // ---------------- QUICK COMMAND & AUTOCOMPLETE STRIP ----------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                suggestions.forEachIndexed { idx, chipText ->
                    val isCompleteCommand = chipText.startsWith("/help") ||
                        chipText.startsWith("/clear") ||
                        chipText.startsWith("/time set ") ||
                        chipText == "/time query"
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                val nextText = if (chipText.endsWith(" ") || isCompleteCommand) chipText else "$chipText "
                                inputState = TextFieldValue(
                                    text = nextText,
                                    selection = TextRange(nextText.length)
                                )
                            }
                            .testTag("chat_suggestion_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF2D3038))
                                .border(1.dp, Color(0xFF50545E))
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = chipText.trimEnd(),
                                color = if (chipText.startsWith("/")) Color(0xFF9DF284) else McColors.TextLight,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // ---------------- INPUT BAR & SEND BUTTON ----------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Quick slash button
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .background(McColors.OuterBorder)
                        .padding(1.5.dp)
                        .background(Color(0xFF474A54))
                        .padding(1.5.dp)
                        .background(Color(0xFF2B2D34))
                        .clickable {
                            GameSoundEngine.play(GameSound.UI_CLICK)
                            if (!inputState.text.startsWith("/")) {
                                val next = "/" + inputState.text
                                inputState = TextFieldValue(next, TextRange(next.length))
                            }
                        }
                        .testTag("chat_slash_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "/",
                        color = McColors.EmeraldGlow,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black
                    )
                }

                // Recessed Ore UI text field
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .background(McColors.OuterBorder)
                        .padding(1.5.dp)
                        .background(Color(0xFF121316))
                        .border(
                            1.dp,
                            if (inputState.text.startsWith("/")) McColors.EmeraldGlow else Color(0xFF454852)
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputState.text.isEmpty()) {
                        Text(
                            text = "Type chat or /time, /give, /tp...",
                            color = Color(0xFF7B7F8C),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    BasicTextField(
                        value = inputState,
                        onValueChange = { if (it.text.length <= 160) inputState = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = if (inputState.text.startsWith("/")) Color(0xFFBDF7AA) else McColors.TextLight,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        ),
                        cursorBrush = SolidColor(McColors.EmeraldGlow),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input")
                    )
                }

                // Emerald Ore UI Send Button
                val canSend = inputState.text.isNotBlank()
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 76.dp, minHeight = 48.dp)
                        .background(McColors.OuterBorder)
                        .padding(2.dp)
                        .background(if (canSend) Color(0xFF5CD645) else Color(0xFF4A4D57))
                        .padding(1.5.dp)
                        .background(if (canSend) Color(0xFF3C8527) else Color(0xFF2D2F36))
                        .clickable(enabled = canSend, onClick = { submitCurrent() })
                        .padding(horizontal = 10.dp)
                        .testTag("chat_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (canSend) Color.White else Color(0xFF7D818D),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "SEND",
                            color = if (canSend) Color.White else Color(0xFF7D818D),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(1.dp))
        }
    }
}

@Composable
private fun ChatMessageRow(message: ChatMessage) {
    val bgColor = when (message.kind) {
        ChatMessageKind.PLAYER -> Color(0x552A2D35)
        ChatMessageKind.SYSTEM -> Color(0x441B3318)
        ChatMessageKind.ERROR -> Color(0x553B1A1A)
    }
    val accentColor = when (message.kind) {
        ChatMessageKind.PLAYER -> McColors.GoldAccent
        ChatMessageKind.SYSTEM -> McColors.EmeraldGlow
        ChatMessageKind.ERROR -> Color(0xFFFF6B66)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(width = 3.dp, height = 10.dp)
                .background(accentColor)
        )
        Text(
            text = buildAnnotatedString {
                if (message.kind == ChatMessageKind.PLAYER && !message.sender.isNullOrBlank()) {
                    withStyle(
                        SpanStyle(
                            color = McColors.GoldAccent,
                            fontWeight = FontWeight.Black
                        )
                    ) {
                        append("<${message.sender}> ")
                    }
                    withStyle(SpanStyle(color = McColors.TextLight)) {
                        append(message.text)
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = when (message.kind) {
                                ChatMessageKind.SYSTEM -> Color(0xFFA8F596)
                                ChatMessageKind.ERROR -> Color(0xFFFF9A95)
                                ChatMessageKind.PLAYER -> McColors.TextLight
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    ) {
                        append(message.text)
                    }
                }
            },
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
