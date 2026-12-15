package matrix.units.askmalkia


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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import matrix.units.askmalkia.components.DotsBackground
import matrix.units.askmalkia.components.GlassButton
import matrix.units.askmalkia.components.GlassSurface
import matrix.units.askmalkia.components.HeadingText
import matrix.units.askmalkia.components.LargeText
import matrix.units.askmalkia.components.SmallText
import matrix.units.askmalkia.components.StraightLinearLoader

private val WalletBuyColor = Color(0xFF3DDC84)
private val WalletSellColor = Color(0xFFFF5A5F)
private val WalletNeutralColor = Color.White.copy(alpha = 0.6f)

/** Cards (and the text above them) are never wider than this. */
private const val WalletMaxCardWidthPx = 1000

/** One holding, every string already formatted (built once per fetch). */
@Immutable
private data class HoldingUi(
    val key: String,
    val symbol: String,
    val name: String,
    val amount: String,
    /** "≈ $1.23K", or null when there is no price for it. */
    val value: String?,
    val isXStock: Boolean,
    /** Kev's call, when this xStock is in the signals list. */
    val action: FfiTradeAction?,
    val detail: String?,
    /** What the Sell button sells; `null` for tokens that are not xStocks. */
    val sell: SellTarget?,
)

@Immutable
private data class WalletUi(
    val address: String,
    val sol: String,
    val xStocksValue: String?,
    val xStocks: List<HoldingUi>,
    val others: List<HoldingUi>,
    /** Set when the signals could not be loaded; holdings still show. */
    val signalsNote: String?,
)

private sealed interface WalletState {
    data object Loading : WalletState
    data class Loaded(val wallet: WalletUi) : WalletState
    data class Failed(val message: String) : WalletState
}

/**
 * The signed-in wallet's holdings: SOL, then its xStocks (tagged with Kev's
 * call and a value when the stock is in the signals list), then other tokens.
 * Pull down to refresh.
 *
 * The wallet is the signed-in one from [CurrentWallet]. Each xStock can be
 * sold for USDC; the holdings refresh after a sale. Balances and sales both
 * use [rpcUrl], so they always see the same chain.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    mainActivity: MainActivity,
    navController: NavController,
    rpcUrl: String,
    modifier: Modifier = Modifier,
) {
    var state by remember { mutableStateOf<WalletState>(WalletState.Loading) }
    // The xStock whose Sell button was pressed; shows the dialog while set.
    var sellTarget by remember { mutableStateOf<SellTarget?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val maxCardWidth = with(LocalDensity.current) { WalletMaxCardWidthPx.toDp() }

    // Watched, so the screen follows sign-in and sign-out.
    val owner by CurrentWallet.addressFlow.collectAsState()

    LaunchedEffect(owner, rpcUrl, refreshKey) {
        val address = owner ?: run {
            fetching = false
            return@LaunchedEffect
        }
        fetching = true
        val result = try {
            coroutineScope {
                val balances = async { ffiWalletBalances(rpcUrl, address) }
                // Signals are optional: without them the holdings still show.
                val signals = async {
                    try {
                        Result.success(ffiFetchSignals(isAppInDebugMode()))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
                WalletState.Loaded(buildWallet(balances.await(), signals.await()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WalletState.Failed(e.message ?: "Could not load the wallet")
        }
        // A failed refresh keeps the wallet already on screen.
        if (result is WalletState.Loaded || state !is WalletState.Loaded) {
            state = result
        }
        fetching = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        DotsBackground(modifier = Modifier.matchParentSize())

        PullToRefreshBox(
            isRefreshing = fetching && state !is WalletState.Loading,
            onRefresh = { refreshKey++ },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
            ) {
                if (owner == null) {
                    item(key = "signed-out", contentType = "status") {
                        WalletMessage(
                            text = "Sign in with your wallet to see its holdings.",
                            maxWidth = maxCardWidth,
                        )
                    }
                    return@LazyColumn
                }

                when (val s = state) {
                    WalletState.Loading -> item(key = "loading", contentType = "status") {
                        StraightLinearLoader(
                            modifier = Modifier
                                .widthIn(max = maxCardWidth)
                                .fillMaxWidth(0.6f)
                                .padding(top = 32.dp),
                        )
                    }

                    is WalletState.Failed -> {
                        item(key = "failed", contentType = "status") {
                            WalletMessage(
                                text = "${s.message}\nPull down to try again.",
                                maxWidth = maxCardWidth,
                            )
                        }
                        // The signals do not depend on the wallet, so they
                        // stay reachable when the wallet fails to load.
                        item(key = "signals-button", contentType = "button") {
                            SignalsButton(navController, maxCardWidth)
                        }
                    }

                    is WalletState.Loaded -> {
                        val w = s.wallet

                        item(key = "summary", contentType = "summary") {
                            SummaryCard(w, Modifier.widthIn(max = maxCardWidth))
                        }

                        item(key = "signals-button", contentType = "button") {
                            SignalsButton(navController, maxCardWidth)
                        }

                        item(key = "xstocks-title", contentType = "section") {
                            SectionTitle("xStocks", maxCardWidth)
                        }
                        if (w.xStocks.isEmpty()) {
                            item(key = "xstocks-empty", contentType = "status") {
                                SmallText(
                                    text = "No xStocks in this wallet yet.",
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .widthIn(max = maxCardWidth)
                                        .fillMaxWidth(),
                                )
                            }
                        } else {
                            items(w.xStocks, key = { it.key }, contentType = { "holding" }) {
                                HoldingCard(
                                    holding = it,
                                    onSell = { target -> sellTarget = target },
                                    modifier = Modifier.widthIn(max = maxCardWidth),
                                )
                            }
                        }

                        if (w.others.isNotEmpty()) {
                            item(key = "others-title", contentType = "section") {
                                SectionTitle("Other tokens", maxCardWidth)
                            }
                            items(w.others, key = { it.key }, contentType = { "holding" }) {
                                HoldingCard(
                                    holding = it,
                                    onSell = {},
                                    modifier = Modifier.widthIn(max = maxCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    sellTarget?.let { target ->
        SellDialog(
            target = target,
            owner = owner,
            rpcUrl = rpcUrl,
            sender = mainActivity.activityResultSender,
            onDismiss = { sold ->
                sellTarget = null
                // Show the new balances: less of the xStock, more USDC.
                if (sold) refreshKey++
            },
        )
    }
}

@Composable
private fun SummaryCard(wallet: WalletUi, modifier: Modifier = Modifier) {
    GlassSurface(
        modifier = modifier,
        percentage = 12,
        horizontalPadding = 16.dp,
        verticalPadding = 14.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SmallText(text = wallet.address)
            HeadingText(text = wallet.sol)
            wallet.xStocksValue?.let { SmallText(text = it) }
            wallet.signalsNote?.let { SmallText(text = it) }
        }
    }
}

/** Opens the signals screen: Kev's buy / sell / neutral list of stocks. */
@Composable
private fun SignalsButton(navController: NavController, maxWidth: Dp) {
    GlassButton(
        textContent = "View xStocks",
        callback = {
            navController.navigate(RouteSignals)
        },
        // GlassButton's own cap is 200 px; let it use the card width instead.
        width = 1f,
        maxWidth = maxWidth,
        filled = true,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth(),
    )
}

@Composable
private fun SectionTitle(text: String, maxWidth: Dp) {
    LargeText(
        text = text,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

@Composable
private fun HoldingCard(
    holding: HoldingUi,
    onSell: (SellTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier,
        percentage = 12,
        horizontalPadding = 16.dp,
        verticalPadding = 14.dp,
        filled = holding.isXStock,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    LargeText(text = holding.symbol, maxLines = 1)
                    SmallText(text = holding.name, maxLines = 1)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    LargeText(text = holding.amount, maxLines = 1)
                    holding.value?.let { SmallText(text = it, maxLines = 1) }
                }
            }
            if (holding.action != null || holding.detail != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    holding.action?.let {
                        WalletActionChip(it)
                        Spacer(Modifier.width(8.dp))
                    }
                    holding.detail?.let { SmallText(text = it, maxLines = 1) }
                }
            }
            holding.sell?.let { target ->
                GlassButton(
                    textContent = "Sell ${target.symbol}",
                    callback = { onSell(target) },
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
}

@Composable
private fun WalletActionChip(action: FfiTradeAction) {
    val (label, color) = when (action) {
        FfiTradeAction.BUY -> "BUY" to WalletBuyColor
        FfiTradeAction.SELL -> "SELL" to WalletSellColor
        FfiTradeAction.NEUTRAL -> "NEUTRAL" to WalletNeutralColor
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

@Composable
private fun WalletMessage(text: String, maxWidth: Dp) {
    LargeText(
        text = text,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .padding(top = 32.dp),
    )
}

// ---------------------------------------------------------------------------
// building the display model
// ---------------------------------------------------------------------------

private val Stablecoins = setOf("USDC", "USDT")

private fun buildWallet(balances: FfiWalletBalances, signals: Result<FfiSignals>): WalletUi {
    // Signals by token mint, to tag the xStocks this wallet holds.
    val byMint: Map<String, FfiStockSignal> = signals.getOrNull()
        ?.signals
        ?.associateBy { it.onchainAddress }
        .orEmpty()

    var xStocksTotal = 0.0
    var pricedCount = 0
    val xStocks = mutableListOf<HoldingUi>()
    val others = mutableListOf<HoldingUi>()

    for (t in balances.tokens) {
        val signal = byMint[t.mint]
        val symbol = t.symbol ?: signal?.onchainTicker ?: shortAddress(t.mint)
        // An xStock: in the signals list, or a Token-2022 token named like one.
        val isXStock = signal != null ||
                (t.isToken2022 && (symbol.endsWith("x") || symbol.endsWith("X")))

        val price = when {
            signal?.tokenPriceUsd != null -> signal.tokenPriceUsd
            symbol.uppercase() in Stablecoins -> 1.0
            else -> null
        }
        val value = price?.let { t.uiAmountValue * it }
        if (isXStock && value != null) {
            xStocksTotal += value
            pricedCount++
        }

        val holding = HoldingUi(
            key = t.tokenAccount,
            symbol = symbol,
            name = t.name ?: signal?.companyName ?: "Unknown token",
            amount = formatAmount(t.uiAmount),
            value = value?.let { "≈ ${walletUsd(it)}" },
            isXStock = isXStock,
            action = signal?.action,
            detail = signal?.let { "Buy ${walletPercent(it.pBuy)} · rank #${it.rank}" },
            sell = if (isXStock) {
                SellTarget(
                    mint = t.mint,
                    symbol = symbol,
                    name = t.name ?: signal?.companyName ?: symbol,
                    held = t.uiAmount,
                )
            } else {
                null
            },
        )
        if (isXStock) xStocks += holding else others += holding
    }

    return WalletUi(
        address = shortAddress(balances.owner),
        sol = String.format(Locale.US, "%.4f SOL", balances.sol),
        xStocksValue = if (pricedCount > 0) {
            "xStocks ≈ ${walletUsd(xStocksTotal)} ($pricedCount priced)"
        } else {
            null
        },
        xStocks = xStocks,
        others = others,
        signalsNote = signals.exceptionOrNull()?.let {
            "Signals unavailable, so no prices or calls: ${it.message ?: "unknown error"}"
        },
    )
}

private fun shortAddress(address: String): String =
    if (address.length > 10) "${address.take(4)}…${address.takeLast(4)}" else address

/** "25" / "0.0123" / "1,234.57": at most 6 decimals, no trailing zeros. */
private fun formatAmount(uiAmount: String): String {
    val v = uiAmount.toBigDecimalOrNull() ?: return uiAmount
    val scaled = if (v.abs() >= BigDecimal(1000)) {
        v.setScale(2, RoundingMode.DOWN)
    } else {
        v.setScale(6, RoundingMode.DOWN).stripTrailingZeros()
    }
    return String.format(Locale.US, "%,." + scaled.scale().coerceAtLeast(0) + "f", scaled)
}

private fun walletUsd(value: Double): String = when {
    value >= 1e12 -> String.format(Locale.US, "\$%.2fT", value / 1e12)
    value >= 1e9 -> String.format(Locale.US, "\$%.2fB", value / 1e9)
    value >= 1e6 -> String.format(Locale.US, "\$%.2fM", value / 1e6)
    value >= 1e3 -> String.format(Locale.US, "\$%.2fK", value / 1e3)
    else -> String.format(Locale.US, "\$%.2f", value)
}

private fun walletPercent(p: Double): String = String.format(Locale.US, "%.0f%%", p * 100)