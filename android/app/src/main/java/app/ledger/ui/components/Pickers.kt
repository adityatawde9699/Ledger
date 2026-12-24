package app.ledger.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

/** A file the user picked: its bytes, MIME type and display name. */
class PickedFile(val bytes: ByteArray, val mime: String, val name: String)

const val MAX_RECEIPT_BYTES = 5 * 1024 * 1024

fun Context.readPicked(uri: Uri, maxBytes: Int): PickedFile? {
    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment ?: "file"
    val mime = contentResolver.getType(uri) ?: "application/octet-stream"
    val bytes = contentResolver.openInputStream(uri)?.use { input ->
        val buffer = input.readNBytes(maxBytes + 1)
        if (buffer.size > maxBytes) return null
        buffer
    } ?: return null
    return PickedFile(bytes, mime, name)
}

/** Opens the system photo picker (images only); calls back with bytes and MIME type. */
@Composable
fun rememberReceiptPicker(onPicked: (ByteArray, String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val file = context.readPicked(uri, MAX_RECEIPT_BYTES)
        if (file == null) messenger.show("Receipt must be under 5 MB") else onPicked(file.bytes, file.mime)
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** Takes a photo with the camera app; calls back with the JPEG bytes. */
@Composable
fun rememberCameraCapture(onCaptured: (ByteArray) -> Unit): () -> Unit {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val path = pending ?: return@rememberLauncherForActivityResult
        val file = File(path)
        if (saved && file.exists()) {
            val bytes = file.readBytes()
            file.delete()
            if (bytes.size > MAX_RECEIPT_BYTES) messenger.show("That photo is over 5 MB. Try again with less zoom.")
            else onCaptured(bytes)
        }
        pending = null
    }
    return {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File.createTempFile("receipt", ".jpg", dir)
        pending = file.absolutePath
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        launcher.launch(uri)
    }
}

/** Opens the system file picker for the given MIME types. */
@Composable
fun rememberDocumentPicker(types: Array<String>, maxBytes: Int, onPicked: (PickedFile) -> Unit): () -> Unit {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val file = runCatching { context.readPicked(uri, maxBytes) }.getOrNull()
        if (file == null) messenger.show("That file is too large or couldn't be read.") else onPicked(file)
    }
    return { launcher.launch(types) }
}

/** Asks where to save a file (Downloads, Drive…) and writes [bytes] there. */
class FileSaver(private val launch: (String) -> Unit, private val setPending: (ByteArray) -> Unit) {
    fun save(name: String, bytes: ByteArray) { setPending(bytes); launch(name) }
}

@Composable
fun rememberFileSaver(mime: String, onSaved: () -> Unit = {}): FileSaver {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val holder = remember { arrayOfNulls<ByteArray>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val bytes = holder[0]
        holder[0] = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null }.getOrDefault(false)
        if (ok) { messenger.show("Saved"); onSaved() } else messenger.show("Couldn't save the file.")
    }
    return remember(launcher) { FileSaver({ launcher.launch(it) }, { holder[0] = it }) }
}
