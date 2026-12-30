package app.scanner

import android.os.Bundle
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) { App() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history by remember { context.history() }.collectAsState(emptyList())
    var showHistory by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Scan?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun found(scan: Scan) {
        if (result != null) return
        result = scan
        scope.launch { context.editHistory { listOf(scan) + it } }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val scan = withContext(Dispatchers.Default) { decodeImage(context, uri) }
            if (scan != null) found(scan)
            else Toast.makeText(context, "No code found. Try a sharper or cropped image.", Toast.LENGTH_LONG).show()
        }
    }
    BackHandler(showHistory) { showHistory = false }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (showHistory) "History" else "Scan a code") },
            actions = {
                if (showHistory) TextButton({ confirmClear = true }, enabled = history.isNotEmpty()) { Text("Clear all") }
                IconButton({ showHistory = !showHistory }) {
                    Icon(if (showHistory) Icons.Default.QrCodeScanner else Icons.Default.History,
                        if (showHistory) "Scanner" else "History")
                }
            })
    }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (!showHistory) ScannerScreen(
                paused = result != null,
                onScan = ::found,
                onGallery = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) })
            else if (history.isEmpty()) Text("Codes you scan will appear here.", Modifier.padding(24.dp))
            else LazyColumn {
                items(history) { scan ->
                    ListItem(
                        modifier = Modifier.clickable { result = scan },
                        leadingContent = { Icon(iconFor(scan), scan.format) },
                        headlineContent = { Text(titleFor(scan), maxLines = 1) },
                        supportingContent = { Text(DateUtils.getRelativeTimeSpanString(scan.time).toString()) },
                        trailingContent = {
                            IconButton({ scope.launch { context.editHistory { it - scan } } }) {
                                Icon(Icons.Default.Delete, "Delete")
                            }
                        })
                }
            }
        }
    }
    result?.let { ResultSheet(it) { result = null } }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear all history?") },
        confirmButton = {
            TextButton({ confirmClear = false; scope.launch { context.editHistory { emptyList() } } }) { Text("Clear all") }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
}
