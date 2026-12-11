package matrix.units.askmalkia
//
//import androidx.compose.foundation.layout.Box
//import androidx.compose.foundation.layout.Spacer
//import androidx.compose.foundation.layout.fillMaxSize
//import androidx.compose.foundation.layout.height
//import androidx.compose.material3.CircularProgressIndicator
//import androidx.compose.material3.Text
//import androidx.compose.runtime.Composable
//import androidx.compose.runtime.LaunchedEffect
//import androidx.compose.runtime.getValue
//import androidx.compose.runtime.mutableStateOf
//import androidx.compose.runtime.remember
//import androidx.compose.runtime.setValue
//import androidx.compose.ui.Alignment
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.unit.dp
//import androidx.navigation.NavController
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.withContext
//import matrix.units.askmalkia.components.CenteredColumn
//
//@Composable
//fun VerifyExistingFileScreen(
//    navController: NavController,
//    modifier: Modifier = Modifier
//) {
//    var resultText by remember { mutableStateOf<String?>(null) }
//
//    LaunchedEffect(Unit) {
//        try {
//            withContext(Dispatchers.IO) {
//                verifyExistingFile()
//            }
//
//            navController.navigate(RouteListExtensions) {
//                popUpTo(0) { inclusive = true }
//            }
//        } catch (err: FfiMatrixException) {
//            when (err) {
//                is FfiMatrixException.Action -> navController.navigate(RouteDownloadLLM)
//                else -> resultText = err.message ?: "Verification failed"
//            }
//        }
//    }
//
//    CenteredColumn() {
//        val text = resultText
//        if (text == null) {
//            CircularProgressIndicator()
//            Spacer(Modifier.height(10.dp))
//            Text("Verifying File")
//        } else {
//            Text(text = text)
//        }
//    }
//}