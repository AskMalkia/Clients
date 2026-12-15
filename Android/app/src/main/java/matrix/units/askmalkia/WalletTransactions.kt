package matrix.units.askmalkia

import android.net.Uri
import androidx.core.net.toUri
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.Blockchain
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.Solana
import com.solana.mobilewalletadapter.clientlib.TransactionResult
import com.solana.mobilewalletadapter.clientlib.protocol.JsonRpc20Client.JsonRpc20RemoteException

/**
 * The chain every wallet session is authorized for (SIWS and transactions):
 * "solana:localnet" in debug builds, "solana:mainnet" in release.
 *
 * `MobileWalletAdapter.blockchain` only offers Solana.Mainnet / Testnet /
 * Devnet (`Blockchain` is a sealed class), and Mobile Wallet Adapter itself
 * only defines those three. For localnet, the cluster stored in the library's
 * `Solana.Devnet` object is rewritten to "localnet", so the adapter
 * authorizes with "solana:localnet" (it builds the chain as "name:cluster").
 * This relies on the library's internals; it is debug-only for that reason.
 * A wallet may refuse this chain: the error then says so (code -7).
 */
val WALLET_CHAIN: Blockchain by lazy {
    if (isAppInDebugMode()) Solana.Devnet.withCluster("localnet") else Solana.Mainnet
}

/** Rewrites this chain's cluster in place (see [WALLET_CHAIN]). */
private fun Blockchain.withCluster(newCluster: String): Blockchain {
    val current = cluster
    // Found by value, not by name, so it still works if the field is renamed.
    val field = Blockchain::class.java.declaredFields.firstOrNull { f ->
        f.type == String::class.java &&
                runCatching { f.isAccessible = true; f.get(this) == current }.getOrDefault(false)
    } ?: error("Could not set the wallet chain to solana:$newCluster")
    field.set(this, newCluster)
    return this
}

/**
 * A failed wallet request as text: the library's description of what failed
 * (`TransactionResult.Failure.message`), the wallet's Mobile Wallet Adapter
 * error code when it sent one, and the exceptions behind it, so a failure is
 * never just "Wallet error".
 */
fun walletError(description: String, e: Throwable?): String {
    val parts = mutableListOf(description)

    var remote: JsonRpc20RemoteException? = null
    var cause = e
    while (cause != null && remote == null) {
        remote = cause as? JsonRpc20RemoteException
        cause = cause.cause
    }
    remote?.let {
        val meaning = when (it.code) {
            -1 -> "the wallet refused to authorize this app"
            -2 -> "the wallet could not use the transaction (it checks it on its own " +
                    "network, where a surfpool blockhash and balances do not exist)"

            -3 -> "signing was declined in the wallet"
            -7 -> "the wallet does not support the chain ${WALLET_CHAIN.fullName}"
            -32601 -> "the wallet does not support this request (sign-only signTransactions)"
            else -> it.message ?: "wallet error"
        }
        parts += "$meaning (code ${it.code})"
    }

    // Every exception in the chain, e.g. "TimeoutException ← SocketException: reset".
    val chain = generateSequence(e) { it.cause }
        .take(5)
        .joinToString(" ← ") { t ->
            t.javaClass.simpleName + (t.message?.takeIf { m -> m.isNotBlank() }?.let { ": $it" }
                ?: "")
        }
    if (chain.isNotEmpty()) parts += chain

    return parts.joinToString("\n")
}

/**
 * Signs transactions with the user's wallet app over Mobile Wallet Adapter,
 * on [WALLET_CHAIN]. Uses `signTransactions` (sign only).
 *
 * Sign only, never send: the app sends the signed bytes itself (to surfpool
 * in development), so the wallet never broadcasts them to mainnet.
 */
object WalletTransactions {
    private val identityUri: Uri = serverUri().toUri()
    private val iconUri: Uri = "favicon.png".toUri()
    private const val IDENTITY_NAME = "Ask Malkia"

    private val walletAdapter = MobileWalletAdapter(
        connectionIdentity = ConnectionIdentity(
            identityUri = identityUri,
            iconUri = iconUri,
            identityName = IDENTITY_NAME,
        )
    )
        .apply {
            blockchain = WALLET_CHAIN
        }


    /**
     * Returns `transaction` signed by the wallet. Fails if the wallet's
     * account is not `expectedAddress` (the signed-in wallet).
     */
    suspend fun signTransaction(
        sender: ActivityResultSender,
        expectedAddress: String,
        transaction: ByteArray,
    ): ByteArray {
        val result = walletAdapter.transact(sender) { authResult ->
            val account = authResult.accounts.firstOrNull()
                ?: error("Wallet returned no authorized accounts")
            check(ffiEncodeBase58(account.publicKey) == expectedAddress) {
                "The wallet's account is not the signed-in wallet"
            }
            signTransactions(arrayOf(transaction))
        }

        return when (result) {
            is TransactionResult.Success ->
                result.payload.signedPayloads.firstOrNull()
                    ?: error("Wallet returned no signed transaction")

            is TransactionResult.NoWalletFound ->
                error("No MWA compatible wallet app found on device.")

            is TransactionResult.Failure ->
                error(walletError(result.message, result.e))
        }
    }
}