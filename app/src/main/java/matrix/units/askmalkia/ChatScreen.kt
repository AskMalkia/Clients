package matrix.units.askmalkia

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import matrix.units.askmalkia.components.CenteredColumn

@Composable
fun ChatScreen(mainActivity: MainActivity, navController: NavController) {
    CenteredColumn() { Text("Chat Screen") }
}