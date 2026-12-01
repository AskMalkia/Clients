package matrix.units.askmalkia

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.runBlocking

class MalkiaApplication : Application() {

    @Volatile
    var initResult: Result<Unit>? = null
        private set

    override fun onCreate() {
        super.onCreate()

        try {
            runBlocking {
                ffiInitApp(filesDir.absolutePath)
            }

            initResult = Result.success(Unit)

        } catch (e: Throwable) {
            initResult = Result.failure(e)
        }
    }
}

@Composable
fun Init(mainActivity: MainActivity, paddingValues: PaddingValues) {
    val app =
        LocalContext.current.applicationContext as MalkiaApplication

    val initResult = app.initResult

    when {
        initResult == null -> {
            // should never happen if runBlocking completed
        }

        initResult.isSuccess -> {
            AppNavigation(mainActivity)
        }

        else -> {
            val message = when (val error = initResult.exceptionOrNull()) {
                is FfiMatrixException -> error.uiMessage()
                else -> error?.message ?: "Unknown initialization error"
            }

            AppErrorPage(mainActivity, body = message)

//            when (val error = initResult.exceptionOrNull()) {
//                is RustFfiException.AppStorageAlreadyInitialized -> {
//                    AppNavigation(mainActivity)
//                }
//
//                is RustFfiException -> {
//                    ShowAppError(error, mainActivity)
//                }
//            }
        }
    }
}