package matrix.units.askmalkia.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

enum class VerticalPlacement {
    CENTER,
    TOP,
    BOTTOM
}

@Composable
fun CenteredColumn(
    modifier: Modifier = Modifier,
    verticalPlacement: VerticalPlacement = VerticalPlacement.CENTER,
    verticalArrangement: Arrangement.Vertical? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val arrangement = verticalArrangement ?: when (verticalPlacement) {
        VerticalPlacement.CENTER -> Arrangement.Center
        VerticalPlacement.TOP -> Arrangement.Top
        VerticalPlacement.BOTTOM -> Arrangement.Bottom
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = arrangement,
        content = content
    )
}