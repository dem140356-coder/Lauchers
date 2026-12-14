package com.aura.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.model.ChatMessage
import com.aura.launcher.ui.theme.AuraColors

/**
 * Shows live AI conversation turns and execution traces without cluttering the launcher with suggestion chips.
 */
@Composable
fun ChatFeedSection(
    messages: List<ChatMessage>,
    assistantName: String,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        if (messages.isEmpty()) {
            Text(
                text = "Say \"$assistantName\" anytime — ready to handle everything hands-free.",
                color = AuraColors.TextSecondary.copy(alpha = 0.7f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            )
        } else {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatBubble(msg = msg, assistantName = assistantName)
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatMessage, assistantName: String) {
    val align = if (msg.isUser) Alignment.End else Alignment.Start
    val bubbleColor = if (msg.isUser) {
        AuraColors.Violet.copy(alpha = 0.35f)
    } else {
        AuraColors.CardGlass
    }
    val borderColor = if (msg.isUser) {
        AuraColors.Violet.copy(alpha = 0.6f)
    } else {
        AuraColors.Cyan.copy(alpha = 0.3f)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = align
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth(0.9f)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = if (msg.isUser) "You" else assistantName,
                    color = if (msg.isUser) AuraColors.Violet else AuraColors.Cyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = msg.text,
                    color = AuraColors.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                if (msg.actionTrace.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = msg.actionTrace.joinToString("\n"),
                            color = AuraColors.Emerald,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }
    }
}
