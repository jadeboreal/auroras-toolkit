package dev.aurora.toolkit.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import dev.aurora.toolkit.core.UriPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest

@Composable
fun VerifyFilePage() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var checksum by remember { mutableStateOf<String?>(null) }
    var expected by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen ->
        if (chosen != null) uri = chosen
    }

    LaunchedEffect(uri) {
        val selected = uri ?: return@LaunchedEffect
        name = null
        checksum = null
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                val digest = MessageDigest.getInstance("SHA-256")
                val input = context.contentResolver.openInputStream(selected) ?: throw java.io.IOException("Could not read the file")
                input.use {
                    val data = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = it.read(data)
                        if (count == -1) break
                        digest.update(data, 0, count)
                    }
                }
                UriPaths.displayName(context, selected) to digest.digest().joinToString("") { "%02x".format(it) }
            }
            name = result.first
            checksum = result.second
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Could not calculate the checksum"
        }
    }

    PageColumn("Verify file", "Calculate a SHA-256 checksum on this phone") {
        GlassCard {
            SiteButton("Choose file", { picker.launch(arrayOf("*/*")) })
            name?.let { Text(it) }
            if (uri != null && checksum == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { StatusBadge(it, Tone.BAD) }
            checksum?.let { actual ->
                Text(actual)
                SiteButton("Copy checksum", { clipboard.setText(AnnotatedString(actual)) })
                OutlinedTextField(expected, { expected = it }, label = { Text("Expected SHA-256") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                val comparison = expected.trim()
                if (comparison.matches(Regex("[A-Fa-f0-9]{64}"))) {
                    val match = actual.equals(comparison, ignoreCase = true)
                    StatusBadge(if (match) "Checksums match" else "Checksums differ", if (match) Tone.GOOD else Tone.BAD)
                }
            }
        }
    }
}
