package app.scanner

import android.content.*
import android.net.Uri
import android.net.wifi.*
import android.os.*
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.client.result.*

private fun wifiOf(s: Scan) = ResultParser.parseResult(
    com.google.zxing.Result(s.text, null, null, BarcodeFormat.QR_CODE)) as? WifiParsedResult

private fun urlOf(s: Scan): String? = s.text.trim().let {
    when {
        it.any(Char::isWhitespace) -> null
        it.startsWith("http://", true) || it.startsWith("https://", true) -> it
        it.startsWith("www.", true) -> "https://$it"
        else -> null
    }
}

fun titleFor(s: Scan) = wifiOf(s)?.let { "Wi-Fi: ${it.ssid}" } ?: s.text

fun iconFor(s: Scan) = when {
    wifiOf(s) != null -> Icons.Default.Wifi
    urlOf(s) != null -> Icons.Default.Link
    s.format in listOf("QR_CODE", "DATA_MATRIX", "AZTEC", "PDF_417") -> Icons.Default.QrCode
    else -> Icons.Default.ViewWeek
}

private fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

private fun Context.copy(text: String, secret: Boolean = false) {
    val clip = ClipData.newPlainText("Scan", text)
    if (secret && Build.VERSION.SDK_INT >= 24) clip.description.extras =
        PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) toast("Copied")
}

private fun Context.suggest(wifi: WifiParsedResult) {
    if (Build.VERSION.SDK_INT < 29) return
    val type = wifi.networkEncryption.uppercase()
    val password = wifi.password.orEmpty()
    runCatching {
        val b = WifiNetworkSuggestion.Builder().setSsid(wifi.ssid).setIsHiddenSsid(wifi.isHidden)
        when (type) {
            "NOPASS", "" -> {}
            "SAE", "WPA3" -> b.setWpa3Passphrase(password)
            "WPA", "WPA2" -> b.setWpa2Passphrase(password)
            else -> error("unsupported")
        }
        val manager = applicationContext.getSystemService(WifiManager::class.java)
        val list = listOf(b.build())
        manager.removeNetworkSuggestions(list)
        check(manager.addNetworkSuggestions(list) == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS)
    }.onSuccess { toast("Network suggested. Approve the system prompt or notification; Android connects when in range.") }
        .onFailure { toast("Couldn't add this network. Copy the password and join in Wi-Fi settings.") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultSheet(scan: Scan, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val wifi = wifiOf(scan)
    val url = urlOf(scan)
    ModalBottomSheet(onDismiss) {
        Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            Text(if (wifi != null) "Wi-Fi network" else if (url != null) "Link" else scan.format.replace('_', ' '),
                style = MaterialTheme.typography.titleLarge)
            SelectionContainer {
                Text(if (wifi == null) scan.text else
                    "Name: ${wifi.ssid}\nPassword: ${wifi.password ?: "None"}\nSecurity: ${wifi.networkEncryption}" +
                        if (wifi.isHidden) "\nHidden network" else "")
            }
            if (wifi != null) {
                if (Build.VERSION.SDK_INT >= 29) Button({ context.suggest(wifi) }) { Text("Connect") }
                wifi.password?.let { p -> OutlinedButton({ context.copy(p, true) }) { Text("Copy Password") } }
            } else {
                if (url != null) Button({
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())) }
                        .onFailure { context.toast("No browser found") }
                }) { Text("Open in Browser") }
                OutlinedButton({ context.copy(scan.text) }) { Text("Copy") }
            }
        }
    }
}
