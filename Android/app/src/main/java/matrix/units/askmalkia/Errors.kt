package matrix.units.askmalkia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import matrix.units.askmalkia.components.CenteredColumn

@Composable
fun AppErrorPage(
    mainActivity: MainActivity,
    title: String = "Encountered an error!",
    body: String,
) {
    CenteredColumn {
        Text(title, fontSize = 20.sp)
        Spacer(Modifier.height(20.dp))
        Text(body)
    }
}


@Composable
fun ErrorPage(
    mainActivity: MainActivity,
    navController: NavController,
    title: String = "Encountered an error!",
    body: String
) {
    CenteredColumn {
        Text(title, fontSize = 20.sp)
        Spacer(Modifier.height(20.dp))
        Text(body)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErrorBottomSheet(
    modifier: Modifier = Modifier,
    title: String = "Details",
    body: String
) {
    var showSheet by remember { mutableStateOf(true) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            CenteredColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                TextButton(
                    onClick = { showSheet = false },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close")
                }
            }
        }
    }
}
