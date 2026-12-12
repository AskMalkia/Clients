package matrix.units.askmalkia.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class VerticalPlacement {
    CENTER,
    TOP,
    BOTTOM
}


@Composable
fun CenteredColumn(
    modifier: Modifier = Modifier,
    verticalPlacement: VerticalPlacement = VerticalPlacement.CENTER,
    spacing: Dp = 12.dp,
    verticalArrangement: Arrangement.Vertical? = null,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedArrangement = verticalArrangement ?: when (verticalPlacement) {
        VerticalPlacement.CENTER -> Arrangement.spacedBy(spacing, Alignment.CenterVertically)
        VerticalPlacement.TOP -> Arrangement.spacedBy(spacing, Alignment.Top)
        VerticalPlacement.BOTTOM -> Arrangement.spacedBy(spacing, Alignment.Bottom)
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = resolvedArrangement,
        content = content,
    )
}