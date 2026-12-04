package com.bibgg.bhakti

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture

class SupabaseRepository {
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    val configured get() = baseUrl.startsWith("https://") && anonKey.isNotBlank()
    private val heartbeatExecutor = Executors.newSingleThreadScheduledExecutor()
    private var heartbeatTask: ScheduledFuture<*>? = null
    private var realtimeSocket: WebSocket? = null

    suspend fun fetchRingtones(): List<Ringtone> = withContext(Dispatchers.IO) {
        if (!configured) return@withContext sampleRingtones
        val request = Request.Builder().url("$baseUrl/rest/v1/ringtones?select=*&order=created_at.desc")
            .header("apikey", anonKey).header("Authorization", "Bearer $anonKey").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Supabase HTTP ${response.code}")
            val array = JSONArray(response.body?.string().orEmpty())
            buildList {
                for (i in 0 until array.length()) {
                    val row = array.getJSONObject(i)
                    add(Ringtone(row.optString("id"), row.optString("title"), row.optString("category"),
                        row.optString("mood"), row.optInt("duration_sec", 25), row.optString("audio_url"),
                        row.optString("tone_type", "Ringtone"), row.optInt("plays_count")))
                }
            }
        }
    }

    fun subscribe(onChange: () -> Unit): WebSocket? {
        if (!configured) return null
        val wsUrl = baseUrl.replaceFirst("https://", "wss://") + "/realtime/v1/websocket?apikey=${Uri.encode(anonKey)}&vsn=1.0.0"
        realtimeSocket = client.newWebSocket(Request.Builder().url(wsUrl).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val config = JSONObject().put("broadcast", JSONObject().put("ack", false).put("self", false))
                    .put("presence", JSONObject().put("key", ""))
                    .put("postgres_changes", JSONArray().put(JSONObject().put("event", "*").put("schema", "public").put("table", "ringtones")))
                webSocket.send(JSONObject().put("topic", "realtime:public:ringtones").put("event", "phx_join")
                    .put("payload", JSONObject().put("config", config).put("access_token", anonKey)).put("ref", "1").toString())
                heartbeatTask = heartbeatExecutor.scheduleAtFixedRate({
                    val heartbeat = JSONObject().put("topic", "phoenix").put("event", "heartbeat")
                        .put("payload", JSONObject()).put("ref", System.currentTimeMillis().toString())
                    webSocket.send(heartbeat.toString())
                }, 20, 25, TimeUnit.SECONDS)
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("postgres_changes") || text.contains("INSERT") || text.contains("UPDATE")) onChange()
            }
        })
        return realtimeSocket
    }

    fun close() {
        heartbeatTask?.cancel(true)
        realtimeSocket?.close(1000, "Activity closed")
        heartbeatExecutor.shutdownNow()
    }

    suspend fun incrementPlayCount(id: String) = withContext(Dispatchers.IO) {
        if (!configured) return@withContext
        val body = JSONObject().put("ringtone_id", id).toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$baseUrl/rest/v1/rpc/increment_play_count")
            .header("apikey", anonKey).header("Authorization", "Bearer $anonKey").post(body).build()
        client.newCall(request).execute().close()
    }
}
