// Android Kotlin/Java WebView Bridge example for setting ringtones from the app UI
// Add to AndroidManifest.xml:
// <uses-permission android:name="android.permission.INTERNET" />
// <uses-permission android:name="android.permission.WRITE_SETTINGS" tools:ignore="ProtectedPermissions" />
// <uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />

/*
import android.content.ContentValues
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.io.File
import java.net.URL

class RingtoneBridge(private val webView: WebView) {

    @JavascriptInterface
    fun setRingtone(title: String, audioUrl: String) {
        val context = webView.context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        }

        Thread {
            try {
                val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".mp3"
                val outFile = File(context.cacheDir, safeName)
                URL(audioUrl).openStream().use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.IS_RINGTONE, true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "Ringtones/Bibgg")
                        put(MediaStore.Audio.Media.IS_PENDING, 0)
                    }
                }

                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        outFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    RingtoneManager.setActualDefaultRingtoneUri(
                        context,
                        RingtoneManager.TYPE_RINGTONE,
                        itemUri
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }
}

// Register on WebView:
// webView.settings.javaScriptEnabled = true
// webView.addJavascriptInterface(RingtoneBridge(webView), "AndroidRingtone")
*/
