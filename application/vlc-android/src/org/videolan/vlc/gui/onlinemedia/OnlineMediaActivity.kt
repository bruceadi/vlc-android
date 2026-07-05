package org.videolan.vlc.gui.onlinemedia

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.vlc.media.MediaUtils
import java.io.IOException

/**
 * WebView-based activity for browsing online media served by the VAT backend.
 * The VAT backend runs a local HTTP server on port 6688.
 */
class OnlineMediaActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "OnlineMediaActivity"
        private const val SERVER_URL = "http://127.0.0.1:6688"
    }

    private lateinit var webView: WebView
    private var pendingPlayUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        setupWebView()
        startVatService()
        waitForServerAndLoad()
    }

    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                val path = request.url.path ?: return false

                Log.d(TAG, "URL loading: $url (path: $path)")

                return when {
                    path.startsWith("/play") -> {
                        // Use VLC's stream playback for /play URLs (same as Browse->Stream)
                        val playUrl = "$SERVER_URL$path?${request.url.query}"
                        Log.d(TAG, "Playing: $playUrl")
                        val mw = MLServiceLocator.getAbstractMediaWrapper(Uri.parse(playUrl))
                        mw.type = MediaWrapper.TYPE_STREAM
                        MediaUtils.openMedia(this@OnlineMediaActivity, mw)
                        true
                    }
                    path.startsWith("/playlist") -> {
                        // Open playlist in VLC player
                        val playlistUrl = "$SERVER_URL$path?${request.url.query}"
                        Log.d(TAG, "Opening playlist: $playlistUrl")
                        val mw = MLServiceLocator.getAbstractMediaWrapper(Uri.parse(playlistUrl))
                        mw.type = MediaWrapper.TYPE_STREAM
                        MediaUtils.openMedia(this@OnlineMediaActivity, mw)
                        true
                    }
                    path.startsWith("/cache") -> {
                        // Download the file
                        val cacheUrl = "$SERVER_URL$path?${request.url.query}"
                        Log.d(TAG, "Caching: $cacheUrl")
                        downloadFile(cacheUrl)
                        true
                    }
                    path == "/quit" -> {
                        finish()
                        true
                    }
                    else -> {
                        // Let WebView handle it (normal navigation)
                        false
                    }
                }
            }
        }
    }

    private fun startVatService() {
        val serviceIntent = android.content.Intent(this, VatService::class.java)
        startService(serviceIntent)
    }

    private fun waitForServerAndLoad() {
        Thread {
            Log.d(TAG, "Waiting for VAT server to be ready...")
            var attempts = 0
            while (cn.piczx.cppcon.VatBridge.serverReady() == 0 && attempts < 100) {
                Thread.sleep(100)
                attempts++
            }

            if (cn.piczx.cppcon.VatBridge.serverReady() == 1) {
                Log.d(TAG, "VAT server is ready after $attempts attempts")
                runOnUiThread {
                    webView.loadUrl("$SERVER_URL/folder?id=1")
                }
            } else {
                Log.e(TAG, "VAT server failed to start after $attempts attempts")
                runOnUiThread {
                    Toast.makeText(this, "Failed to start media server", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }.start()
    }

    private fun downloadFile(url: String) {
        CoroutineScope(Dispatchers.Main).launch {
            Toast.makeText(this@OnlineMediaActivity, "Starting download...", Toast.LENGTH_SHORT).show()

            withContext(Dispatchers.IO) {
                try {
                    val client = OkHttpClient()
                    val request = Request.Builder().url(url).build()
                    val response = client.newCall(request).execute()

                    if (!response.isSuccessful) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OnlineMediaActivity, "Download failed: ${response.code}", Toast.LENGTH_LONG).show()
                        }
                        return@withContext
                    }

                    // Get filename from response headers or URL
                    val fileName = extractFileName(response, url)
                    val mimeType = response.header("Content-Type") ?: "application/octet-stream"

                    // Save to Downloads folder
                    val contentValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }

                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                    uri?.let {
                        contentResolver.openOutputStream(it)?.use { outputStream ->
                            response.body?.byteStream()?.use { inputStream ->
                                inputStream.copyTo(outputStream)
                            }
                        }

                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OnlineMediaActivity, "Downloaded: $fileName", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: IOException) {
                    Log.e(TAG, "Download failed", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@OnlineMediaActivity, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun extractFileName(response: okhttp3.Response, url: String): String {
        // Try Content-Disposition header first
        val contentDisposition = response.header("Content-Disposition")
        if (contentDisposition != null && contentDisposition.contains("filename=")) {
            val fileName = contentDisposition.substringAfter("filename=").trim('"', ' ')
            if (fileName.isNotEmpty()) return fileName
        }

        // Fall back to URL path
        return Uri.parse(url).lastPathSegment ?: "download_${System.currentTimeMillis()}"
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
