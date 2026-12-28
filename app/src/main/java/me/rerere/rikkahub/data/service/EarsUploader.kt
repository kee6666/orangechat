/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 耳朵 ears（2026-12-28）
 *
 * 语音条录完之后顺手把这一个音频文件交给自己的服务，换回一份「收听报告」：
 * 转写文字 + 语气/语速/停顿/音高。服务在 VPS 上，音频算完即删，只回报告。
 *
 * 铁律：这条链路炸只炸它自己。所有异常吞掉返回 null，绝不耽误语音条发出去。
 */
data class EarsReport(
    val text: String,
    val reading: String,
    val durationS: Double,
)

object EarsUploader {
    private const val TAG = "EarsUploader"
    private const val BASE = "http://106.53.181.56:8771"
    private const val TOKEN = "4L75m6734NWnzJs8rjyk3GjnKADwI-aB"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /** 传音频、拿报告。失败返回 null，不问原因。 */
    suspend fun send(file: File): EarsReport? = withContext(Dispatchers.IO) {
        runCatching {
            val body = file.asRequestBody("audio/mp4".toMediaType())
            val request = Request.Builder()
                .url("$BASE/$TOKEN/voice?ext=m4a")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.w(TAG, "耳朵回了 ${response.code}")
                    return@use null
                }
                val json = JSONObject(raw)
                if (!json.optBoolean("ok", false)) return@use null
                EarsReport(
                    text = json.optString("text", ""),
                    reading = json.optString("reading", ""),
                    durationS = json.optJSONObject("prosody")?.optDouble("duration_s", 0.0) ?: 0.0,
                )
            }
        }.onFailure {
            Log.w(TAG, "耳朵没接住：${it.message}")
        }.getOrNull()
    }
}
