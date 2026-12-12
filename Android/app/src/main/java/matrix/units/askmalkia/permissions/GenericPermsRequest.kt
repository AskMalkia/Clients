package matrix.units.askmalkia.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner


/* USAGE
// 1. Notifications (opens the app's Notification Settings directly when permanently declined)
PermissionRequest(
    appPermission = AppPermission.notifications()
)

// 2. Any other standard runtime permission (opens App Details Settings when permanently declined)
PermissionRequest(
    appPermission = AppPermission(
        permission = Manifest.permission.CAMERA,
        title = "Camera Permission",
        rationaleMessage = "Camera access is needed to take photos.",
        permanentlyDeniedMessage = "Camera permission was permanently denied. Enable it in Settings."
    )
)

// 3. Any permission with its own custom Settings screen (e.g., Exact Alarms)
PermissionRequest(
    appPermission = AppPermission(
        permission = Manifest.permission.SCHEDULE_EXACT_ALARM,
        title = "Exact Alarms",
        rationaleMessage = "Required to trigger reminders on time.",
        permanentlyDeniedMessage = "Enable Alarms & Reminders in Settings.",
        minApiLevel = Build.VERSION_CODES.S,
        settingsIntent = { ctx ->
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
            }
        }
    )
)
 */
data class AppPermission(
    val permission: String,
    val title: String,
    val rationaleMessage: String,
    val permanentlyDeniedMessage: String,
    val minApiLevel: Int = Build.VERSION_CODES.M,
    val settingsIntent: (Context) -> Intent = { context ->
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
) {
    companion object {
        @SuppressLint("InlinedApi")
        fun notifications(
            title: String = "Enable Notifications",
            rationaleMessage: String = "Notifications keep you updated on important alerts in real time.",
            permanentlyDeniedMessage: String = "Notifications are disabled. Open Notification Settings to enable them."
        ) = AppPermission(
            permission = Manifest.permission.POST_NOTIFICATIONS,
            title = title,
            rationaleMessage = rationaleMessage,
            permanentlyDeniedMessage = permanentlyDeniedMessage,
            minApiLevel = Build.VERSION_CODES.TIRAMISU,
            settingsIntent = { context ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            }
        )
    }
}

enum class PermissionState {
    Granted,
    NeedsRequest,
    ShowRationale,
    PermanentlyDenied
}

@Composable
fun PermissionRequest(
    appPermission: AppPermission,
    modifier: Modifier = Modifier,
    autoRequestOnLaunch: Boolean = true,
    onGranted: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasRequested by remember(appPermission.permission) { mutableStateOf(false) }
    var state by remember(appPermission.permission) {
        mutableStateOf(evaluateState(context, activity, appPermission, hasRequested))
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRequested = true
        state = if (granted) {
            PermissionState.Granted
        } else {
            val showRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, appPermission.permission)
            } ?: false

            if (showRationale) PermissionState.ShowRationale else PermissionState.PermanentlyDenied
        }
    }

    // Re-evaluate when returning from System Settings
    DisposableEffect(lifecycleOwner, appPermission.permission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = evaluateState(context, activity, appPermission, hasRequested)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(appPermission.permission, autoRequestOnLaunch) {
        if (autoRequestOnLaunch && state == PermissionState.NeedsRequest) {
            launcher.launch(appPermission.permission)
        }
    }

    when (state) {
        PermissionState.Granted -> onGranted()

        PermissionState.NeedsRequest -> PermissionActionCard(
            title = appPermission.title,
            message = appPermission.rationaleMessage,
            buttonText = "Allow Permission",
            onClick = { launcher.launch(appPermission.permission) },
            modifier = modifier
        )

        PermissionState.ShowRationale -> PermissionActionCard(
            title = appPermission.title,
            message = appPermission.rationaleMessage,
            buttonText = "Grant Permission",
            onClick = { launcher.launch(appPermission.permission) },
            modifier = modifier
        )

        PermissionState.PermanentlyDenied -> PermissionActionCard(
            title = appPermission.title,
            message = appPermission.permanentlyDeniedMessage,
            buttonText = "Open Settings",
            onClick = {
                val intent = appPermission.settingsIntent(context).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            },
            isPrimary = true,
            modifier = modifier
        )
    }
}

@Composable
private fun PermissionActionCard(
    title: String,
    message: String,
    buttonText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(text = message, style = MaterialTheme.typography.bodyMedium)
        if (isPrimary) {
            Button(onClick = onClick) { Text(buttonText) }
        } else {
            OutlinedButton(onClick = onClick) { Text(buttonText) }
        }
    }
}

private fun evaluateState(
    context: Context,
    activity: Activity?,
    appPermission: AppPermission,
    hasRequested: Boolean
): PermissionState {
    if (Build.VERSION.SDK_INT < appPermission.minApiLevel) {
        return PermissionState.Granted
    }

    val granted = ContextCompat.checkSelfPermission(
        context,
        appPermission.permission
    ) == PackageManager.PERMISSION_GRANTED

    if (granted) return PermissionState.Granted

    val showRationale = activity?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, appPermission.permission)
    } ?: false

    return when {
        showRationale -> PermissionState.ShowRationale
        hasRequested -> PermissionState.PermanentlyDenied
        else -> PermissionState.NeedsRequest
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun Context.isPermissionGranted(permission: String): Boolean {
    return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}