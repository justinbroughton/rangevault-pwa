package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.i18n.tr
import com.rangevault.ui.theme.RangeColors

enum class CoachArrowDirection {
    UP,
    DOWN,
    LEFT
}

/**
 * Reusable onboarding coachmark speech bubble with a directional pointer triangle.
 * Works identically across Android, iOS, and Web Compose Multiplatform layouts.
 */
@Composable
fun CoachmarkBubble(
    title: String,
    body: String,
    arrowDirection: CoachArrowDirection,
    arrowBias: Float = 0.5f,
    accentColor: Color = RangeColors.TacticalOrange,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    dismissLabel: String? = "Dismiss",
    onDismiss: (() -> Unit)? = null,
    showDontAskAgain: Boolean = false,
    dontAskAgainChecked: Boolean = false,
    onDontAskAgainChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val surfaceBg = MaterialTheme.colorScheme.surface
    val clampedBias = arrowBias.coerceIn(0.08f, 0.92f)

    @Composable
    fun HorizontalArrow(pointingUp: Boolean) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val tipX = size.width * clampedBias
            val halfW = 10.dp.toPx()
            val path = Path().apply {
                if (pointingUp) {
                    moveTo(tipX, 0f)
                    lineTo(tipX - halfW, size.height)
                    lineTo(tipX + halfW, size.height)
                } else {
                    moveTo(tipX, size.height)
                    lineTo(tipX - halfW, 0f)
                    lineTo(tipX + halfW, 0f)
                }
                close()
            }
            drawPath(path, color = surfaceBg)
            drawPath(path, color = accentColor, style = Stroke(width = 1.6.dp.toPx()))
        }
    }

    @Composable
    fun BubbleCard(cardModifier: Modifier = Modifier) {
        Surface(
            modifier = cardModifier.then(
                if (onPrimaryAction != null && primaryActionLabel == null) {
                    Modifier.clickable(onClick = onPrimaryAction)
                } else Modifier
            ),
            shape = RoundedCornerShape(14.dp),
            color = surfaceBg,
            shadowElevation = 8.dp,
            tonalElevation = 4.dp,
            border = BorderStroke(1.5.dp, accentColor)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (showDontAskAgain && onDontAskAgainChanged != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDontAskAgainChanged(!dontAskAgainChecked) }
                    ) {
                        Checkbox(
                            checked = dontAskAgainChecked,
                            onCheckedChange = onDontAskAgainChanged
                        )
                        Text(
                            text = tr("Don't ask me again", "No volver a preguntar"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (primaryActionLabel != null || (dismissLabel != null && onDismiss != null)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dismissLabel != null && onDismiss != null) {
                            TextButton(onClick = onDismiss) {
                                Text(dismissLabel)
                            }
                        }
                        if (primaryActionLabel != null && onPrimaryAction != null) {
                            Spacer(Modifier.width(6.dp))
                            Button(
                                onClick = onPrimaryAction,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(primaryActionLabel, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    when (arrowDirection) {
        CoachArrowDirection.UP -> {
            Column(modifier = modifier) {
                HorizontalArrow(pointingUp = true)
                BubbleCard(Modifier.fillMaxWidth())
            }
        }
        CoachArrowDirection.DOWN -> {
            Column(modifier = modifier) {
                BubbleCard(Modifier.fillMaxWidth())
                HorizontalArrow(pointingUp = false)
            }
        }
        CoachArrowDirection.LEFT -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(modifier = Modifier.width(10.dp).height(24.dp)) {
                    val path = Path().apply {
                        moveTo(0f, size.height / 2f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(path, color = surfaceBg)
                    drawPath(path, color = accentColor, style = Stroke(width = 1.6.dp.toPx()))
                }
                Box(modifier = Modifier.weight(1f)) {
                    BubbleCard(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
