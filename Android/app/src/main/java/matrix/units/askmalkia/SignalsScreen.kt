package matrix.units.askmalkia.signals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import matrix.units.askmalkia.FfiSignals
import matrix.units.askmalkia.FfiStockSignal
import matrix.units.askmalkia.FfiTradeAction
import matrix.units.askmalkia.MainActivity
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import matrix.units.askmalkia.components.CenteredColumn
import matrix.units.askmalkia.components.DotsBackground
import matrix.units.askmalkia.components.GlassButtonWithComposable
import matrix.units.askmalkia.components.GlassSurface
import matrix.units.askmalkia.components.HeadingText
import matrix.units.askmalkia.components.LargeText
import matrix.units.askmalkia.components.SmallText
import matrix.units.askmalkia.components.StraightLinearLoader
import matrix.units.askmalkia.ffiFetchSignals
import matrix.units.askmalkia.isAppInDebugMode


private val BuyColor = Color(0xFF3DDC84)
private val SellColor = Color(0xFFFF5A5F)
private val NeutralColor = Color.White.copy(alpha = 0.6f)

private sealed interface SignalsState {
    data object Loading : SignalsState
    data class Loaded(val data: FfiSignals) : SignalsState
    data class Failed(val message: String) : SignalsState
}

/**
 * Kev's buy / sell / neutral calls for the top xStocks, from `/signals/full`.
 * Show it once SIWS has succeeded. Loads on first show; Refresh loads again
 * and keeps the current list on screen while it does.
 */
@Composable
fun SignalsScreen(
    mainActivity: MainActivity,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    var state by remember { mutableStateOf<SignalsState>(SignalsState.Loading) }
    var refreshKey by remember { mutableIntStateOf(0) }
    // GlassButtonWithComposable shows its loader while this is false.
    val refreshEnabled = remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey) {
        refreshEnabled.value = false
        val result = try {
            SignalsState.Loaded(ffiFetchSignals(isAppInDebugMode()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SignalsState.Failed(e.message ?: "Could not load the signals")
        }
        // A failed refresh keeps the list already on screen.
        if (result is SignalsState.Loaded || state !is SignalsState.Loaded) {
            state = result
        }
        refreshEnabled.value = true
    }

    Box(modifier = modifier.fillMaxSize()) {
        DotsBackground(modifier = Modifier.matchParentSize())

        CenteredColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            Spacer(Modifier.height(24.dp))
            HeadingText(text = "Kev signals")
            Spacer(Modifier.height(4.dp))
            SmallText(text = subtitle(state))
            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (val s = state) {
                    SignalsState.Loading -> StraightLinearLoader(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .padding(top = 32.dp),
                    )

                    is SignalsState.Failed -> LargeText(
                        text = s.message,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 32.dp),
                    )

                    is SignalsState.Loaded -> if (s.data.signals.isEmpty()) {
                        LargeText(
                            text = emptyMessage(s.data.kevStatus),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 32.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            items(s.data.signals, key = { it.ticker }) { signal ->
                                SignalCard(signal)
                            }
                        }
                    }
                }
            }

            GlassButtonWithComposable(
                content = { LargeText("Refresh") },
                callback = { refreshKey++ },
                enabled = refreshEnabled,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun SignalCard(signal: FfiStockSignal) {
    GlassSurface(
        percentage = 12,
        horizontalPadding = 16.dp,
        verticalPadding = 14.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // #1  AAPL · AAPLX           [SELL]
            //     Apple Inc.
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallText(text = "#${signal.rank}")
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    LargeText(
                        text = "${signal.ticker} · ${signal.onchainTicker}",
                        maxLines = 1,
                    )
                    SmallText(
                        text = listOfNotNull(signal.companyName, signal.industry)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        maxLines = 1,
                    )
                }
                ActionChip(signal.action)
            }

            ProbabilityBar(pBuy = signal.pBuy)
            SmallText(text = "Buy ${percent(signal.pBuy)} · Sell ${percent(signal.pSell)}")

            SmallText(
                text = "Stock ${usd(signal.stockPriceUsd)} · Token ${usd(signal.tokenPriceUsd)} " +
                        "(${signedPct(signal.change24hPct)} 24h)",
            )
            SmallText(
                text = "Market cap ${usd(signal.companyMarketCapUsd)} · " +
                        "DEX liquidity ${usd(signal.dexLiquidityUsd)}",
            )
            SmallText(
                text = "News ${signal.sentimentLabel.ifBlank { "n/a" }} " +
                        "(${String.format(Locale.US, "%+.2f", signal.sentimentScore)}) · " +
                        "${signal.articlesScored} articles",
            )
            signal.headlines.firstOrNull()?.let { h ->
                SmallText(text = "“${h.headline}”", maxLines = 2)
            }
        }
    }
}

@Composable
private fun ActionChip(action: FfiTradeAction) {
    val (label, color) = when (action) {
        FfiTradeAction.BUY -> "BUY" to BuyColor
        FfiTradeAction.SELL -> "SELL" to SellColor
        FfiTradeAction.NEUTRAL -> "NEUTRAL" to NeutralColor
    }
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.15f))
            .border(width = 1.dp, color = color.copy(alpha = 0.5f), shape = shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        SmallText(text = label, color = color)
    }
}

/** p(buy) on a bar: the green part is buy, the red track is sell. */
@Composable
private fun ProbabilityBar(pBuy: Double) {
    LinearProgressIndicator(
        progress = { pBuy.toFloat().coerceIn(0f, 1f) },
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp),
        color = BuyColor,
        trackColor = SellColor.copy(alpha = 0.5f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

// ---------------------------------------------------------------------------
// formatting
// ---------------------------------------------------------------------------

private fun subtitle(state: SignalsState): String = when (state) {
    SignalsState.Loading -> "Loading…"
    is SignalsState.Failed -> "Could not reach the server"
    is SignalsState.Loaded -> {
        val updated = state.data.updatedAt?.let { "Updated ${ago(it)}" } ?: "No calls yet"
        "$updated · ${state.data.signals.size} stocks"
    }
}

private fun emptyMessage(kevStatus: String): String = when {
    kevStatus == "loading" -> "Kev is still loading on the server. Try again shortly."
    kevStatus.startsWith("failed") -> "Kev is unavailable on the server."
    else -> "No signals yet. The first run is still in progress."
}

private fun ago(unixSeconds: Long): String {
    val seconds = (System.currentTimeMillis() / 1000 - unixSeconds).coerceAtLeast(0)
    return when {
        seconds < 60 -> "just now"
        seconds < 3600 -> "${seconds / 60} min ago"
        seconds < 86_400 -> "${seconds / 3600} h ago"
        else -> "${seconds / 86_400} d ago"
    }
}

private fun usd(value: Double?): String = when {
    value == null -> "n/a"
    value >= 1e12 -> String.format(Locale.US, "\$%.2fT", value / 1e12)
    value >= 1e9 -> String.format(Locale.US, "\$%.2fB", value / 1e9)
    value >= 1e6 -> String.format(Locale.US, "\$%.2fM", value / 1e6)
    value >= 1e3 -> String.format(Locale.US, "\$%.2fK", value / 1e3)
    else -> String.format(Locale.US, "\$%.2f", value)
}

private fun signedPct(value: Double?): String =
    value?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "n/a"

private fun percent(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)