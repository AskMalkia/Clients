package matrix.units.askmalkia


import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import matrix.units.askmalkia.Permissions.AppPermission
import matrix.units.askmalkia.Permissions.isPermissionGranted
import matrix.units.askmalkia.components.CenteredColumn

@Serializable
object RouteDashboard

@Serializable
object RouteDownloadLLM


@Serializable
object RouteListExtensions

@Serializable
data class RouteChat(
    val extension: String
)


@Serializable
data class ErrorRoute(
    val title: String = "Encountered Error",
    val error: String,
    //val imageID: Int = R.drawable.error,
    //val imageDescription: String = "",
    val buttonTextContent: String = "Ok",
)


@Composable
fun AppNavigation(
    mainActivity: MainActivity,
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = RouteDashboard,
    ) {
        composable<RouteDashboard> {
            DashboardScreen(mainActivity, navController)
        }

        composable<RouteListExtensions> {
            PluginsListScreen(navController = navController)
        }

        composable<RouteDownloadLLM> {
            ShowDownloadScreen(mainActivity, navController)
        }

        composable<RouteChat> { backStackEntry ->
            val routeData: RouteChat = backStackEntry.toRoute()
//            ChatScreen(
//                mainActivity = mainActivity,
//                navController = navController,
//                extensionName = routeData.extension
//            )
        }

        composable<ErrorRoute> { backStackEntry ->
            val routeData: ErrorRoute = backStackEntry.toRoute()

            ErrorPage(
                mainActivity,
                navController,
                title = routeData.title,
                body = routeData.error
            )
        }
    }
}


@Composable
fun DashboardScreen(mainActivity: MainActivity, navController: NavController) {
    CenteredColumn(content = {
        Text("Dashboard >>>>>>")
        Spacer(Modifier.height(20.dp))

//        VerifyExistingFileScreen(navController = navController)
    })
}


@Composable
fun ShowDownloadScreen(mainActivity: MainActivity, navController: NavController) {
    
//    val downloadController = remember {
//        DownloadController(
//            downloader = RustHttpDownloader()
//        )
//    }
//
//    CenteredColumn(content = {
//        Spacer(Modifier.height(20.dp))
//
//        DownloaderScreen(
//            controller = downloadController,
//            onNavigateToDashboard = {
//                navController.navigate(RouteDashboard) {
//                    popUpTo(RouteDownloadLLM) { inclusive = true }
//                }
//            },
//            navController = navController
//        )

//    })
}