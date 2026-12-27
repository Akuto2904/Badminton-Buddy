package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberCardSharer(): CardSharer? {
    val context = LocalContext.current
    return remember(context) { AndroidCardSharer(context) }
}

private class AndroidCardSharer(private val context: Context) : CardSharer {
    override suspend fun share(image: ImageBitmap, text: String): Boolean {
        val file = try {
            withContext(Dispatchers.IO) { SharedCardFiles.save(context, image.asAndroidBitmap()) }
        } catch (e: IOException) {
            logWarning("ShareCard", "Couldn't save the card: $e")
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.clipcapture", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The share sheet's own preview reads the image through the clip data.
        send.clipData = ClipData.newRawUri(null, uri)
        SharedCardFiles.clearLater(context)
        return try {
            context.startActivity(Intent.createChooser(send, null))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

/**
 * Shared images, kept only as long as the receiving app may need them: it can read the file a while after
 * the share sheet closes, so files are deleted once they are ten minutes old (by a timer, at the next
 * share, or at the next app start), not straight away.
 */
object SharedCardFiles {
    private val KEEP = 10.minutes
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun folder(context: Context) = File(context.cacheDir, "result_cards")

    internal fun save(context: Context, bitmap: Bitmap): File {
        clearOld(context)
        val folder = folder(context)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No folder for shared cards")
        val file = File(folder, "badminton-result-${System.currentTimeMillis()}.png")
        file.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed")
        }
        return file
    }

    internal fun clearLater(context: Context) {
        val app = context.applicationContext
        scope.launch {
            delay(KEEP)
            clearOld(app)
        }
    }

    /** Also called at app start, for files left when the app was closed before the timer ran out. */
    fun clearAtStart(context: Context) {
        val app = context.applicationContext
        scope.launch { clearOld(app) }
    }

    private fun clearOld(context: Context) {
        val cutoff = System.currentTimeMillis() - KEEP.inWholeMilliseconds
        folder(context).listFiles()?.forEach { if (it.lastModified() <= cutoff) it.delete() }
    }
}
