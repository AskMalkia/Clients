package matrix.units.askmalkia.permissions

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.TransactionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import matrix.units.askmalkia.FfiSiwsClient
import matrix.units.askmalkia.ffiEncodeBase58
import matrix.units.askmalkia.serverUri
import uniffi.matrix_common.ChallengeResponse
import uniffi.matrix_common.VerifyResponse
import androidx.core.net.toUri
import matrix.units.askmalkia.AppNavigation
import matrix.units.askmalkia.CurrentWallet
import matrix.units.askmalkia.WALLET_CHAIN
import matrix.units.askmalkia.walletError
import matrix.units.askmalkia.MainActivity
import matrix.units.askmalkia.components.CenteredColumn

data class SiwsChallenge(
    val address: String,
    val nonce: String,
    val message: String,
    val expiresAt: String,
)

sealed interface SiwsUiState {
    data object SignedOut : SiwsUiState
    data object RequestingChallenge : SiwsUiState
    data class AwaitingSignature(val challenge: SiwsChallenge) : SiwsUiState
    data class Verifying(val challenge: SiwsChallenge) : SiwsUiState
    data class SignedIn(val session: VerifyResponse) : SiwsUiState
    data class Failed(val message: String) : SiwsUiState
}

interface SiwsBackend {
    suspend fun connectWallet(sender: ActivityResultSender): String
    suspend fun requestChallenge(address: String): SiwsChallenge
    suspend fun signMessage(sender: ActivityResultSender, address: String, message: String): String
    suspend fun verify(address: String, nonce: String, signature: String): VerifyResponse
}

interface SessionStore {
    fun save(session: VerifyResponse)
    fun load(): VerifyResponse?
    fun clear()
}

object InMemorySessionStore : SessionStore {
    @Volatile
    private var session: VerifyResponse? = null

    override fun save(session: VerifyResponse) {
        this.session = session
    }

    override fun load(): VerifyResponse? = session

    override fun clear() {
        session = null
    }
}

class WalletSiwsBackend(
) : SiwsBackend {
    private val client = FfiSiwsClient(serverUri())


    val identityUri: Uri = serverUri().toUri()
    val iconUri: Uri = "favicon.png".toUri()
    val identityName: String = "Ask Malkia"

    private val walletAdapter = MobileWalletAdapter(
        connectionIdentity = ConnectionIdentity(
            identityUri = identityUri,
            iconUri = iconUri,
            identityName = identityName,
        )
    ).apply {
        // Same chain as transactions: solana:localnet in debug builds.
        blockchain = WALLET_CHAIN
    }

    override suspend fun connectWallet(sender: ActivityResultSender): String =
        when (val result = walletAdapter.connect(sender)) {
            is TransactionResult.Success -> {
                val account = result.authResult.accounts.firstOrNull()
                    ?: error("Wallet returned no authorized accounts")
                ffiEncodeBase58(account.publicKey)
            }

            is TransactionResult.NoWalletFound ->
                error("No MWA compatible wallet app found on device.")

            is TransactionResult.Failure ->
                error(walletError(result.message, result.e))
        }

    override suspend fun requestChallenge(address: String): SiwsChallenge {
        val response: ChallengeResponse = client.requestChallenge(address)
        return SiwsChallenge(
            address = address,
            nonce = response.nonce,
            message = response.message,
            expiresAt = response.expiresAt,
        )
    }

    override suspend fun signMessage(
        sender: ActivityResultSender,
        address: String,
        message: String,
    ): String {
        val result = walletAdapter.transact(sender) { authResult ->
            val account = authResult.accounts.firstOrNull()
                ?: error("Wallet returned no authorized accounts")
            val publicKey = account.publicKey
            check(ffiEncodeBase58(publicKey) == address) {
                "Connected wallet account does not match challenge address"
            }
            signMessagesDetached(
                arrayOf(message.toByteArray(Charsets.UTF_8)),
                arrayOf(publicKey),
            )
        }

        return when (result) {
            is TransactionResult.Success -> {
                val signatureBytes = result.payload.messages
                    .firstOrNull()
                    ?.signatures
                    ?.firstOrNull()
                    ?: error("Wallet returned no signature")
                ffiEncodeBase58(signatureBytes)
            }

            is TransactionResult.NoWalletFound ->
                error("No MWA compatible wallet app found on device.")

            is TransactionResult.Failure ->
                error(walletError(result.message, result.e))
        }
    }

    override suspend fun verify(
        address: String,
        nonce: String,
        signature: String,
    ): VerifyResponse = client.verify(address, nonce, signature)
}

class SiwsViewModel(
    private val backend: SiwsBackend,
    private val sessionStore: SessionStore = InMemorySessionStore,
) : ViewModel() {

    private val _state = MutableStateFlow<SiwsUiState>(
        sessionStore.load()?.let { SiwsUiState.SignedIn(it) } ?: SiwsUiState.SignedOut
    )
    val state: StateFlow<SiwsUiState> = _state.asStateFlow()

    init {
        // A session restored from the store counts as signed in too.
        sessionStore.load()?.let { CurrentWallet.set(it.address) }
    }

    private fun launchStep(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = SiwsUiState.Failed(e.message ?: "Sign-in failed")
            }
        }
    }

    fun onConnect(sender: ActivityResultSender) = launchStep {
        _state.value = SiwsUiState.RequestingChallenge
        val address = backend.connectWallet(sender)
        val challenge = backend.requestChallenge(address)
        _state.value = SiwsUiState.AwaitingSignature(challenge)
    }

    fun onSign(sender: ActivityResultSender) {
        val challenge = (_state.value as? SiwsUiState.AwaitingSignature)?.challenge ?: return
        launchStep {
            _state.value = SiwsUiState.Verifying(challenge)
            val signature = backend.signMessage(sender, challenge.address, challenge.message)
            val session = backend.verify(challenge.address, challenge.nonce, signature)
            sessionStore.save(session)
            // Signed in: make the wallet address available app-wide.
            CurrentWallet.set(session.address)
            _state.value = SiwsUiState.SignedIn(session)
        }
    }

    fun onCancel() {
        _state.value = SiwsUiState.SignedOut
    }

    fun onRetry(sender: ActivityResultSender) = onConnect(sender)

    fun onSignOut() {
        sessionStore.clear()
        CurrentWallet.clear()
        _state.value = SiwsUiState.SignedOut
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> error("Context is not hosted inside a ComponentActivity")
}

@Composable
fun SiwsScreen(
    sender: ActivityResultSender,
    mainActivity: MainActivity,
    modifier: Modifier = Modifier,
    viewModel: SiwsViewModel = viewModel {
        SiwsViewModel(backend = WalletSiwsBackend())
    },
) {
    val uiState by viewModel.state.collectAsState()

    CenteredColumn(
        modifier = modifier
            .padding(8.dp),
    ) {
        when (val state = uiState) {
            SiwsUiState.SignedOut -> {

                Text(
                    text = "Sign In with Solana",
                    style = MaterialTheme.typography.headlineSmall,
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = "Connect a Solana wallet to request a sign-in challenge.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = { viewModel.onConnect(sender) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Connect Wallet")
                }
            }

            SiwsUiState.RequestingChallenge -> {

                Text(
                    text = "Sign In with Solana",
                    style = MaterialTheme.typography.headlineSmall,
                )

                Spacer(Modifier.height(8.dp))

                LoadingRow(label = "Connecting wallet and requesting challenge...")
            }

            is SiwsUiState.AwaitingSignature -> {

                Text(
                    text = "Sign In with Solana",
                    style = MaterialTheme.typography.headlineSmall,
                )

                Spacer(Modifier.height(8.dp))

                ChallengeCard(challenge = state.challenge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { viewModel.onSign(sender) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Sign Message")
                    }
                    OutlinedButton(
                        onClick = { viewModel.onCancel() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }
                }
            }

            is SiwsUiState.Verifying -> {

                Text(
                    text = "Sign In with Solana",
                    style = MaterialTheme.typography.headlineSmall,
                )

                Spacer(Modifier.height(8.dp))

                ChallengeCard(challenge = state.challenge)
                LoadingRow(label = "Verifying signature...")
            }

            is SiwsUiState.SignedIn -> {
//                Card(modifier = Modifier.fillMaxWidth()) {
//                    Column(
//                        modifier = Modifier.padding(16.dp),
//                        verticalArrangement = Arrangement.spacedBy(6.dp),
//                    ) {
//                        Text(
//                            text = "Signed In",
//                            style = MaterialTheme.typography.titleMedium,
//                        )
//                        Text(
//                            text = "Address: ${state.session.address}",
//                            style = MaterialTheme.typography.bodySmall,
//                            fontFamily = FontFamily.Monospace,
//                        )
//                        Text(
//                            text = "Expires: ${state.session.expiresAt}",
//                            style = MaterialTheme.typography.bodySmall,
//                        )
//                    }
//                }
//                OutlinedButton(
//                    onClick = { viewModel.onSignOut() },
//                    modifier = Modifier.fillMaxWidth(),
//                ) {
//                    Text("Sign Out")
//                }


                AppNavigation(mainActivity, activityResultSender = sender)
            }

            is SiwsUiState.Failed -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Sign-In Failed",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { viewModel.onRetry(sender) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Retry")
                    }
                    OutlinedButton(
                        onClick = { viewModel.onCancel() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Dismiss")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChallengeCard(challenge: SiwsChallenge) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Challenge",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "Address: ${challenge.address}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "Nonce: ${challenge.nonce}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "Expires: ${challenge.expiresAt}",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = challenge.message,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun LoadingRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}