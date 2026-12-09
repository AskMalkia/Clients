package matrix.units.askmalkia


import android.os.Debug
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private data class RamSnapshot(
    val nativeAllocatedMb: Double,
    val jvmUsedMb: Double,
    val totalPssMb: Double
)

private fun readRamSnapshot(): RamSnapshot {
    val nativeBytes = Debug.getNativeHeapAllocatedSize()

    val runtime = Runtime.getRuntime()
    val jvmUsedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)

    val debugInfo = Debug.MemoryInfo()
    Debug.getMemoryInfo(debugInfo)
    val totalPssKb = debugInfo.totalPss.coerceAtLeast(0)

    return RamSnapshot(
        nativeAllocatedMb = nativeBytes / (1024.0 * 1024.0),
        jvmUsedMb = jvmUsedBytes / (1024.0 * 1024.0),
        totalPssMb = totalPssKb / 1024.0
    )
}

@Composable
fun LiveRamUsageCard(
    modifier: Modifier = Modifier
) {
    var snapshot by remember { mutableStateOf(readRamSnapshot()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val next = withContext(Dispatchers.IO) {
                readRamSnapshot()
            }
            snapshot = next
            delay(1_000L)
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Live App RAM (1s)",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Total PSS: %.1f MB",
                    snapshot.totalPssMb
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Native (Rust/NDK): %.1f MB  |  JVM: %.1f MB",
                    snapshot.nativeAllocatedMb,
                    snapshot.jvmUsedMb
                ),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}