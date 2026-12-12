package matrix.units.askmalkia.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun uniformRoundedShape(radius: Dp): Shape = RoundedCornerShape(
    topStart = radius,
    topEnd = radius,
    bottomEnd = radius,
    bottomStart = radius,
)

private val DefaultCornerRadius: Dp = 16.dp
private val DefaultButtonShape: Shape = uniformRoundedShape(DefaultCornerRadius)

@Composable
fun GlassButton(
    textContent: String,
    callback: () -> Unit,
    modifier: Modifier = Modifier,
    width: Float = 0.8f,
    maxWidth: Dp = with(LocalDensity.current) { 200.toDp() },
    cornerRadius: Dp = DefaultCornerRadius,
    shape: Shape = uniformRoundedShape(cornerRadius),
    filled: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedShape =
        if (cornerRadius == DefaultCornerRadius) shape else uniformRoundedShape(cornerRadius)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        val resolvedWidth = (this.maxWidth * width.coerceIn(0f, 1f)).coerceAtMost(maxWidth)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(resolvedWidth)
                .clip(resolvedShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                ) {
                    haptic.performHapticFeedback(
                        HapticFeedbackType.LongPress
                    )
                    callback()
                }
        ) {
            BorderRing(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(resolvedShape),
                borderColor = Color(0x11FFFFFF),
                shape = resolvedShape
            ) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(resolvedShape),
                    content = {
                        Text(
                            color = Color.White,
                            text = textContent,
                        )
                    },
                    filled = filled
                )
            }
        }
    }
}

@Composable
fun GlassButtonWithComposable(
    content: @Composable () -> Unit,
    callback: () -> Unit,
    modifier: Modifier = Modifier,
    width: Float = 0.8f,
    maxWidth: Dp = with(LocalDensity.current) { 500.toDp() },
    cornerRadius: Dp = DefaultCornerRadius,
    shape: Shape = uniformRoundedShape(cornerRadius),
    filled: Boolean = false,
    enabled: MutableState<Boolean>
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedShape =
        if (cornerRadius == DefaultCornerRadius) shape else uniformRoundedShape(cornerRadius)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        val resolvedWidth = (this.maxWidth * width.coerceIn(0f, 1f)).coerceAtMost(maxWidth)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(resolvedWidth)
                .clip(resolvedShape)
                .clickable(
                    enabled = enabled.value,
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                ) {
                    haptic.performHapticFeedback(
                        HapticFeedbackType.LongPress
                    )
                    callback()
                }
        ) {
            BorderRing(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(resolvedShape),
                borderColor = Color(0x11FFFFFF),
                shape = resolvedShape
            ) {
                if (enabled.value) {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(resolvedShape),
                        content = {
                            content()
                        },
                        filled = filled
                    )
                } else {
                    StraightLinearLoader(
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}