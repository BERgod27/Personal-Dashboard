package com.bergod27.day

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.toClipEntry
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Files that the person picks, and the clipboard.

/** File managers don't agree on what a CSV file is, so nothing is left out. */
val ANY_FILE = arrayOf("*/*")
private const val MOST_BYTES = 30_000_000L

/** Opens the phone's file picker, or tells [say] what is in the way. */
fun <I> ActivityResultLauncher<I>.open(given: I, say: (String) -> Unit, turnedOff: String = "The phone’s Files app is turned off. Turn it on in Settings, Apps.") =
    try { launch(given) } catch (_: ActivityNotFoundException) { say(turnedOff) }

suspend fun Context.write(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
    } catch (_: IOException) {
        false
    }
}

/** null when it can't be read, or is far too large to be what was meant. */
suspend fun Context.read(uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        if ((contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0) > MOST_BYTES) null
        else contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
    } catch (_: IOException) {
        null
    }
}

/** False when the text is too long: Android can't pass on more than about a megabyte. */
suspend fun Clipboard.copy(name: String, text: String): Boolean = try {
    setClipEntry(ClipData.newPlainText(name, text).toClipEntry())
    true
} catch (_: RuntimeException) {
    false
}
