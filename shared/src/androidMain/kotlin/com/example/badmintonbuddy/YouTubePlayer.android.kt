package com.example.badmintonbuddy

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun YouTubePlayer(videoId: String, title: String, modifier: Modifier) {
    val context = LocalContext.current
    val useExternalPlayer = isLikelyEmulator()

    Column(modifier = modifier) {
        if (useExternalPlayer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Inline playback may be unavailable on this emulator.",
                        textAlign = TextAlign.Center
                    )
                    TextButton(onClick = { context.openYouTubeVideo(videoId) }) {
                        Text("Open in YouTube App")
                    }
                }
            }
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        setBackgroundColor(Color.BLACK)

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            loadWithOverviewMode = true
                            useWideViewPort = true
                        }

                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = WebViewClient()
                        webChromeClient = TransparentPosterChromeClient()
                        contentDescription = title
                        loadYouTubeVideo(videoId)
                    }
                },
                update = { webView ->
                    if (webView.tag != videoId) {
                        webView.loadYouTubeVideo(videoId)
                    }
                    webView.contentDescription = title
                },
                onRelease = { webView ->
                    webView.stopLoading()
                    webView.destroy()
                }
            )

            TextButton(
                onClick = { context.openYouTubeVideo(videoId) },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Open in YouTube App")
            }
        }
    }
}

/**
 * A plain WebChromeClient returns null from getDefaultVideoPoster(), so Chromium draws its built-in
 * placeholder glyph in the top-left of the <video> element until the first frame. A transparent
 * 1x1 poster lets the black page background (and then the YouTube frame) show instead.
 */
private class TransparentPosterChromeClient : WebChromeClient() {
    override fun getDefaultVideoPoster(): Bitmap =
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }
}

private fun isLikelyEmulator(): Boolean =
    Build.FINGERPRINT.startsWith("generic") ||
        Build.MODEL.contains("Emulator", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.HARDWARE.contains("ranchu", ignoreCase = true)

private fun Context.openYouTubeVideo(videoId: String) {
    val videoUri = Uri.parse("https://www.youtube.com/watch?v=$videoId")
    val intent = Intent(Intent.ACTION_VIEW, videoUri)
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

private fun WebView.loadYouTubeVideo(videoId: String) {
    if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) return

    tag = videoId
    val embedHtml = """
        <!doctype html>
        <html>
          <head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
            <style>
              html, body { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #000; }
              iframe { display: block; width: 100%; height: 100%; border: 0; }
            </style>
          </head>
          <body>
            <iframe
              src="https://www.youtube.com/embed/$videoId?autoplay=1&amp;playsinline=1&amp;rel=0"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
              allowfullscreen>
            </iframe>
          </body>
        </html>
    """.trimIndent()

    loadDataWithBaseURL(
        "https://${context.packageName.lowercase()}/",
        embedHtml,
        "text/html",
        "utf-8",
        null
    )
}
