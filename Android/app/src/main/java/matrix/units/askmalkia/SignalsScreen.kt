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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import matrix.units.askmalkia.BuyDialog
import matrix.units.askmalkia.BuyTarget
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import matrix.units.askmalkia.CurrentWallet
import matrix.units.askmalkia.FfiStockSignal
import matrix.units.askmalkia.FfiTradeAction
import matrix.units.askmalkia.MainActivity
import matrix.units.askmalkia.RPC_URL
import matrix.units.askmalkia.components.DotsBackground
import matrix.units.askmalkia.components.GlassButton
import matrix.units.askmalkia.components.GlassSurface
import matrix.units.askmalkia.components.LargeText
import matrix.units.askmalkia.components.SmallText
import matrix.units.askmalkia.components.StraightLinearLoader
import matrix.units.askmalkia.ffiFetchSignals
import matrix.units.askmalkia.isAppInDebugMode

private val BuyColor = Color(0xFF3DDC84)
private val SellColor = Color(0xFFFF5A5F)
private val NeutralColor = Color.White.copy(alpha = 0.6f)

/** Cards (and the text above them) are never wider than this. */
private const val MaxCardWidthPx = 1000

/**
 * One card, with every string already formatted. Built once when the data
 * arrives, so scrolling does no formatting, and `@Immutable` lets Compose
 * skip cards whose data has not changed.
 */
@Immutable
private data class SignalUi(
    val key: String,
    val rank: String,
    val title: String,
    val subtitle: String,
    val action: FfiTradeAction,
    val pBuy: Float,
    val odds: String,
    val prices: String,
    val size: String,
    val news: String,
    val headline: String?,
    /** What the Buy button buys. */
    val buy: BuyTarget,
)

private sealed interface SignalsState {
    data object Loading : SignalsState

    @Immutable
    data class Loaded(
        val signals: List<SignalUi>,
        val kevStatus: String,
        val updatedAt: Long?,
    ) : SignalsState

    data class Failed(val message: String) : SignalsState
}

private fun FfiStockSignal.toUi() = SignalUi(
    key = ticker,
    rank = "#$rank",
    title = "$ticker · $onchainTicker",
    subtitle = listOfNotNull(companyName, industry)
        .filter { it.isNotBlank() }
        .joinToString(" · "),
    action = action,
    pBuy = pBuy.toFloat().coerceIn(0f, 1f),
    odds = "Buy ${percent(pBuy)} · Sell ${percent(pSell)}",
    prices = "Stock ${usd(stockPriceUsd)} · Token ${usd(tokenPriceUsd)} " +
            "(${signedPct(change24hPct)} 24h)",
    size = "Market cap ${usd(companyMarketCapUsd)} · DEX liquidity ${usd(dexLiquidityUsd)}",
    news = "News ${sentimentLabel.ifBlank { "n/a" }} " +
            "(${String.format(Locale.US, "%+.2f", sentimentScore)}) · $articlesScored articles",
    headline = headlines.firstOrNull()?.let { "“${it.headline}”" },
    buy = BuyTarget(
        mint = onchainAddress,
        symbol = onchainTicker,
        name = companyName,
    ),
)

/**
 * Kev's buy / sell / neutral calls for the top xStocks, from `/signals/full`.
 * Loads on first show; pull down to refresh. A failed refresh keeps the list
 * already on screen. Each card can buy its xStock with USDC.
 *

 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignalsScreen(
    mainActivity: MainActivity,
    navController: NavController,
    activityResultSender: ActivityResultSender,
    modifier: Modifier = Modifier,
) {
    var state by remember { mutableStateOf<SignalsState>(SignalsState.Loading) }
    val owner by CurrentWallet.addressFlow.collectAsState()
    // The xStock whose Buy button was pressed; shows the dialog while set.
    var buyTarget by remember { mutableStateOf<BuyTarget?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val maxCardWidth = with(LocalDensity.current) { MaxCardWidthPx.toDp() }

    LaunchedEffect(refreshKey) {
        fetching = true
        val result = try {
            val data = ffiFetchSignals(isAppInDebugMode())
            SignalsState.Loaded(
                signals = data.signals.map { it.toUi() },
                kevStatus = data.kevStatus,
                updatedAt = data.updatedAt,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SignalsState.Failed(e.message ?: "Could not load the signals")
        }
        if (result is SignalsState.Loaded || state !is SignalsState.Loaded) {
            state = result
        }
        fetching = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Full width, behind everything.
        DotsBackground(modifier = Modifier.matchParentSize())

        PullToRefreshBox(
            // The first load shows the linear loader instead of the spinner.
            isRefreshing = fetching && state !is SignalsState.Loading,
            onRefresh = { refreshKey++ },
            modifier = Modifier.fillMaxSize(),
        ) {
            // The list fills the screen so the pull works anywhere; each item
            // is capped at `maxCardWidth` and centred.
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
            ) {
                item(key = "subtitle", contentType = "subtitle") {
                    SmallText(
                        text = subtitle(state),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = maxCardWidth)
                            .fillMaxWidth(),
                    )
                }

                when (val s = state) {
                    SignalsState.Loading -> item(key = "loading", contentType = "status") {
                        StraightLinearLoader(
                            modifier = Modifier
                                .widthIn(max = maxCardWidth)
                                .fillMaxWidth(0.6f)
                                .padding(top = 32.dp),
                        )
                    }

                    is SignalsState.Failed -> item(key = "failed", contentType = "status") {
                        StatusMessage(
                            text = "${s.message}\nPull down to try again.",
                            maxWidth = maxCardWidth,
                        )
                    }

                    is SignalsState.Loaded -> if (s.signals.isEmpty()) {
                        item(key = "empty", contentType = "status") {
                            StatusMessage(
                                text = emptyMessage(s.kevStatus),
                                maxWidth = maxCardWidth,
                            )
                        }
                    } else {
                        items(
                            items = s.signals,
                            key = { it.key },
                            contentType = { "signal" },
                        ) { signal ->
                            SignalCard(
                                signal = signal,
                                onBuy = { buyTarget = it },
                                modifier = Modifier.widthIn(max = maxCardWidth),
                            )
                        }
                    }
                }
            }
        }
    }

    buyTarget?.let { target ->
        BuyDialog(
            target = target,
            owner = owner,
            rpcUrl = RPC_URL,
            sender = activityResultSender,
            onDismiss = { buyTarget = null },
        )
    }
}

@Composable
private fun StatusMessage(text: String, maxWidth: Dp) {
    LargeText(
        text = text,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .padding(top = 32.dp),
    )
}

@Composable
private fun SignalCard(
    signal: SignalUi,
    onBuy: (BuyTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        // GlassSurface adds fillMaxWidth after this, so the card fills the
        // width up to the cap.
        modifier = modifier,
        percentage = 12,
        horizontalPadding = 16.dp,
        verticalPadding = 14.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallText(text = signal.rank)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    LargeText(text = signal.title, maxLines = 1)
                    SmallText(text = signal.subtitle, maxLines = 1)
                }
                ActionChip(signal.action)
            }

            ProbabilityBar(pBuy = signal.pBuy)
            SmallText(text = signal.odds)
            SmallText(text = signal.prices)
            SmallText(text = signal.size)
            SmallText(text = signal.news)
            signal.headline?.let { SmallText(text = it, maxLines = 2) }

            GlassButton(
                textContent = "Buy ${signal.buy.symbol}",
                callback = { onBuy(signal.buy) },
                width = 1f,
                maxWidth = 240.dp,
                filled = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            )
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
private fun ProbabilityBar(pBuy: Float) {
    LinearProgressIndicator(
        progress = { pBuy },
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
        val updated = state.updatedAt?.let { "Updated ${ago(it)}" } ?: "No calls yet"
        "$updated · ${state.signals.size} stocks · pull to refresh"
    }
}

private fun emptyMessage(kevStatus: String): String = when {
    kevStatus == "loading" -> "Kev is still loading on the server. Pull down to try again."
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