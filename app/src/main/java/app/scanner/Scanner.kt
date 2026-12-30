package app.scanner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.CameraSelector
import androidx.camera.core.resolutionselector.*
import androidx.camera.view.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.*
import java.util.concurrent.Executors

@Composable
fun ScannerScreen(paused: Boolean, onScan: (Scan) -> Unit, onGallery: () -> Unit) {
    val context = LocalContext.current
    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var asked by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { granted = it; asked = true }
    LifecycleResumeEffect(Unit) { granted = hasCamera(); onPauseOrDispose {} }
    LaunchedEffect(Unit) { if (!granted) request.launch(Manifest.permission.CAMERA) }

    Column(Modifier.fillMaxSize()) {
        if (granted) Camera(paused, onScan, Modifier.weight(1f))
        else Column(Modifier.weight(1f).padding(32.dp), Arrangement.Center) {
            Text("Camera access is off", style = MaterialTheme.typography.headlineSmall)
            Text("The camera is used only to read codes on this device. Nothing is uploaded. You can also scan an image from your gallery.",
                Modifier.padding(vertical = 16.dp))
            Button({ request.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            if (asked) TextButton({
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open settings") }
        }
        FilledTonalButton(onGallery, Modifier.fillMaxWidth().padding(16.dp)) { Text("Scan from Gallery") }
    }
}

@Composable
private fun Camera(paused: Boolean, onScan: (Scan) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val isPaused by rememberUpdatedState(paused)
    val callback by rememberUpdatedState(onScan)
    val executor = remember { Executors.newSingleThreadExecutor() }
    var front by remember { mutableStateOf(false) }
    // Pinch-to-zoom and tap-to-focus are on by default; preview auto-focus is continuous.
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
        }
    }
    DisposableEffect(owner) {
        var ignoreUntil = 0L
        controller.setImageAnalysisAnalyzer(executor) { image ->
            image.use {
                if (isPaused) {
                    ignoreUntil = System.currentTimeMillis() + 1500
                } else if (System.currentTimeMillis() > ignoreUntil) {
                    decodeFrame(it)?.let { scan ->
                        ignoreUntil = System.currentTimeMillis() + 1500
                        ContextCompat.getMainExecutor(context).execute { callback(scan) }
                    }
                }
            }
        }
        controller.bindToLifecycle(owner)
        onDispose { controller.clearImageAnalysisAnalyzer(); controller.unbind(); executor.shutdown() }
    }
    val zoom by controller.zoomState.observeAsState()
    val torch by controller.torchState.observeAsState()
    fun has(s: CameraSelector) = runCatching { controller.hasCamera(s) }.getOrDefault(false)

    Column(modifier) {
        AndroidView({ PreviewView(it).apply { this.controller = controller } }, Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({
                val next = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                if (has(next)) { controller.enableTorch(false); controller.cameraSelector = next; front = !front }
            }) { Icon(Icons.Default.Cameraswitch, "Flip camera") }
            Slider(zoom?.linearZoom ?: 0f, { controller.setLinearZoom(it) }, Modifier.weight(1f))
            val on = torch == androidx.camera.core.TorchState.ON
            IconButton({ controller.enableTorch(!on) },
                enabled = zoom != null && controller.cameraInfo?.hasFlashUnit() == true) {
                Icon(if (on) Icons.Default.FlashOn else Icons.Default.FlashOff, "Flashlight")
            }
        }
    }
}
