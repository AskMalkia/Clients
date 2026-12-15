package matrix.units.askmalkia


import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.serialization.Serializable
import matrix.units.askmalkia.components.CenteredColumn
import matrix.units.askmalkia.signals.SignalsScreen

@Serializable
object RouteDashboard

@Serializable
object RouteSignals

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
    mainActivity: MainActivity, activityResultSender: ActivityResultSender
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = RouteDashboard,
    ) {
        composable<RouteDashboard> {
            DashboardScreen(mainActivity, navController)
        }

        composable<RouteSignals> {
            SignalsScreen(mainActivity, navController, activityResultSender = activityResultSender)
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


    WalletScreen(
        mainActivity = mainActivity,
        navController = navController,
        rpcUrl = "http://localhost:8899"
    )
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