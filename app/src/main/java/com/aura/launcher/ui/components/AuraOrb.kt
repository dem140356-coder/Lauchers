package com.aura.launcher.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.model.AssistantState
import com.aura.launcher.ui.theme.AuraColors

/**
 * Futuristic animated AI core orb that reflects Aura's live cognitive state.
 */
@Composable
fun AuraOrb(
    state: AssistantState,
    assistantName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb")

    val speedMs = when (state) {
        AssistantState.LISTENING -> 900
        AssistantState.THINKING, AssistantState.EXECUTING -> 1100
        AssistantState.SPEAKING -> 750
        AssistantState.IDLE -> 2600
    }

    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(speedMs, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (state == AssistantState.IDLE) 7500 else 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val primaryColor = when (state) {
        AssistantState.IDLE -> AuraColors.Cyan
        AssistantState.LISTENING -> AuraColors.Emerald
        AssistantState.THINKING, AssistantState.EXECUTING -> AuraColors.Violet
        AssistantState.SPEAKING -> AuraColors.Amber
    }

    val secondaryColor = when (state) {
        AssistantState.LISTENING -> AuraColors.Cyan
        AssistantState.SPEAKING -> AuraColors.Cyan
        else -> AuraColors.Violet
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(148.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.size(148.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.34f * pulse

            // Ambient radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.36f), Color.Transparent),
                    center = center,
                    radius = baseRadius * 1.65f
                ),
                radius = baseRadius * 1.65f,
                center = center
            )

            // Voice spectrum: calm while idle, tall while listening or speaking
            val power = when (state) {
                AssistantState.IDLE -> 0.25f
                AssistantState.THINKING, AssistantState.EXECUTING -> 0.55f
                else -> 1f
            }
            val inner = baseRadius * 1.28f
            for (i in 0 until 48) {
                val angle = (i * 7.5f) * (Math.PI.toFloat() / 180f)
                val level = kotlin.math.abs(kotlin.math.sin((rotation * 3f + i * 47f) * Math.PI.toFloat() / 180f))
                val outer = inner + (2.dp.toPx() + 8.dp.toPx() * level * power)
                val dir = Offset(kotlin.math.cos(angle), kotlin.math.sin(angle))
                drawLine(
                    primaryColor.copy(alpha = 0.35f + 0.5f * level),
                    center + dir * inner, center + dir * outer,
                    strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round
                )
            }

            // Outer rotating HUD arc
            drawArc(
                brush = Brush.sweepGradient(listOf(primaryColor, secondaryColor, primaryColor)),
                startAngle = rotation,
                sweepAngle = 240f,
                useCenter = false,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                topLeft = Offset(center.x - baseRadius * 1.18f, center.y - baseRadius * 1.18f),
                size = androidx.compose.ui.geometry.Size(baseRadius * 2.36f, baseRadius * 2.36f)
            )

            // Counter-rotating inner arc
            drawArc(
                color = secondaryColor.copy(alpha = 0.7f),
                startAngle = -rotation * 1.4f,
                sweepAngle = 150f,
                useCenter = false,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                topLeft = Offset(center.x - baseRadius * 0.94f, center.y - baseRadius * 0.94f),
                size = androidx.compose.ui.geometry.Size(baseRadius * 1.88f, baseRadius * 1.88f)
            )

            // Core glass sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.55f),
                        secondaryColor.copy(alpha = 0.25f),
                        Color(0xFF0A0F1E)
                    ),
                    center = center,
                    radius = baseRadius * 0.78f
                ),
                radius = baseRadius * 0.78f,
                center = center
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (state == AssistantState.LISTENING) Icons.Rounded.Mic else Icons.Rounded.AutoAwesome,
                contentDescription = assistantName,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = when (state) {
                    AssistantState.IDLE -> "TAP TO SPEAK"
                    AssistantState.LISTENING -> "LISTENING"
                    AssistantState.THINKING -> "THINKING"
                    AssistantState.EXECUTING -> "ACTING"
                    AssistantState.SPEAKING -> "SPEAKING"
                },
                color = primaryColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        }
    }
}
