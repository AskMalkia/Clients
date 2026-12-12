package matrix.units.askmalkia.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
fun TestComponents() {
    var statusText by remember { mutableStateOf("Tap a button") }

    val enabled = remember { mutableStateOf(true) }

    CenteredColumn {
        HeadingText(text = statusText)

        GlassButton(
            textContent = "Hello",
            callback = {},
        )

        StraightLinearLoader(
            modifier = Modifier.fillMaxWidth(0.7f),
        )

        GlassButtonWithComposable(
            content = { LargeText("Large Text Button") },
            callback = {
                val current = enabled.value;
                enabled.value = !current
            },
            enabled = enabled,
        )
    }
}


