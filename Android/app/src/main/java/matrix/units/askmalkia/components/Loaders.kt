package matrix.units.askmalkia.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import matrix.units.askmalkia.ui.theme.AccentColor
import matrix.units.askmalkia.ui.theme.PrimaryColor

@Composable
fun StraightLinearLoader(
    modifier: Modifier = Modifier,
    color: Color = PrimaryColor,
    trackColor: Color = AccentColor,
    height: Dp = 4.dp,
    gapSize: Dp = 0.dp,
    strokeCap: StrokeCap = StrokeCap.Round,
) {
    LinearProgressIndicator(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        color = color,
        trackColor = trackColor,
        gapSize = gapSize,
        strokeCap = strokeCap,
    )
}