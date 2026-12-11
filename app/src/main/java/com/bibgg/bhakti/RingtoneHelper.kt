package com.bibgg.bhakti

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class ToneAction(val type: Int, val folder: String, val label: String) {
    CALL(RingtoneManager.TYPE_RINGTONE, "Ringtones", "कॉल रिंगटोन"),
    NOTIFICATION(RingtoneManager.TYPE_NOTIFICATION, "Notifications", "नोटिफिकेशन टोन"),
    ALARM(RingtoneManager.TYPE_ALARM, "Alarms", "अलार्म टोन"),
    SAVE(-1, "Music/Bibgg Bhakti", "डिवाइस में सेव")
}

class RingtoneHelper(private val context: Context) {
    private val client = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build()

    fun requestWriteSettings(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(context)) return true
        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return false
    }

    suspend fun saveOrSet(track: Ringtone, action: ToneAction): Uri = withContext(Dispatchers.IO) {
        require(track.audioUrl.isNotBlank()) { "ऑडियो लिंक उपलब्ध नहीं है।" }
        if (action != ToneAction.SAVE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context))
            error("सिस्टम सेटिंग अनुमति दें और फिर दोबारा कोशिश करें।")
        val bytes: ByteArray = if (track.audioUrl.startsWith("asset://")) {
            val assetPath = track.audioUrl.removePrefix("asset://").trimStart('/')
            context.assets.open(assetPath).use { it.readBytes() }
        } else {
            require(track.audioUrl.startsWith("https://")) { "सुरक्षित HTTPS ऑडियो लिंक उपलब्ध नहीं है।" }
            val request = Request.Builder().url(track.audioUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("डाउनलोड असफल: HTTP ${response.code}")
                response.body?.bytes() ?: error("ऑडियो खाली है।")
            }
        }
        require(bytes.isNotEmpty()) { "ऑडियो खाली है।" }
        val name = track.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(70).ifBlank { "Bhakti_Ringtone" } + ".mp3"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${action.folder}/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            put(MediaStore.Audio.Media.IS_RINGTONE, action == ToneAction.CALL)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, action == ToneAction.NOTIFICATION)
            put(MediaStore.Audio.Media.IS_ALARM, action == ToneAction.ALARM)
            put(MediaStore.Audio.Media.IS_MUSIC, action == ToneAction.SAVE)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: error("फोन में ऑडियो सेव नहीं हुआ।")
        try {
            resolver.openOutputStream(uri, "w")?.use { it.write(bytes) } ?: error("ऑडियो फाइल लिखी नहीं जा सकी।")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
        } catch (e: Exception) { resolver.delete(uri, null, null); throw e }
        if (action != ToneAction.SAVE) RingtoneManager.setActualDefaultRingtoneUri(context, action.type, uri)
        uri
    }
}
