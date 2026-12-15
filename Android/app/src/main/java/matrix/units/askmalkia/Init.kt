package matrix.units.askmalkia

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import matrix.units.askmalkia.permissions.SiwsScreen

class MalkiaApplication : Application() {

    @Volatile
    var initResult: Result<Unit>? = null
        private set

    @Volatile
    var activeSession: StoredToken? = null
        private set

    override fun onCreate() {
        super.onCreate()

        try {
            val token = runBlocking {
                ffiInitApp(filesDir.absolutePath)
                ffiGetValidSiwsToken(address = null)
            }

            activeSession = token
            initResult = Result.success(Unit)
        } catch (e: Throwable) {
            activeSession = null
            initResult = Result.failure(e)
        }
    }
}

@Composable
fun Init(
    activityResultSender: ActivityResultSender,
    mainActivity: MainActivity,
) {
    val app = LocalContext.current.applicationContext as MalkiaApplication
    val initResult = app.initResult

    when {
        initResult == null -> {
            // Unreachable once onCreate completes
        }

        initResult.isSuccess -> {
            if (app.activeSession != null) {
                AppNavigation(mainActivity, activityResultSender)
            } else {
                SiwsScreen(
                    sender = activityResultSender,
                    mainActivity = mainActivity
                )
            }
        }

        else -> {
            val message = when (val error = initResult.exceptionOrNull()) {
                is FfiMatrixException -> error.uiMessage()
                else -> error?.message ?: "Unknown initialization error"
            }

            AppErrorPage(mainActivity, body = message)
        }
    }
}