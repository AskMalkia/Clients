package matrix.units.askmalkia


import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import matrix.units.askmalkia.components.CenteredColumn

@Serializable
object DashboardRoute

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
        startDestination = DashboardRoute,
    ) {
        composable<DashboardRoute> {
            DashboardScreen(mainActivity, navController)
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
    CenteredColumn(content = { Text("Dashboard") })
}