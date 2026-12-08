package com.example.dyparser

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class VideoInfo(val id: String, val title: String, val url: String)

object DouyinParser {

    private const val UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 " +
        "(KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 从分享文本中解析出视频信息 */
    suspend fun parse(shareText: String): VideoInfo = withContext(Dispatchers.IO) {
        // 1. 提取链接
        val link = Regex("https?://[A-Za-z0-9./?=&%_#-]+").find(shareText)?.value
            ?: error("没有在文本中找到链接")

        // 2. 跟随重定向，拿到视频 ID
        val finalUrl = client.newCall(
            Request.Builder().url(link).header("User-Agent", UA).build()
        ).execute().use { it.request.url.toString() }

        val id = Regex("/(?:video|note)/(\\d+)").find(finalUrl)?.groupValues?.get(1)
            ?: Regex("modal_id=(\\d+)").find(finalUrl)?.groupValues?.get(1)
            ?: error("无法从链接中识别视频 ID")

        // 3. 请求分享页，提取内嵌 JSON
        val html = client.newCall(
            Request.Builder()
                .url("https://www.iesdouyin.com/share/video/$id")
                .header("User-Agent", UA)
                .build()
        ).execute().use { it.body?.string().orEmpty() }

        val jsonStr = Regex(
            "window\\._ROUTER_DATA\\s*=\\s*(\\{.*?\\})\\s*</script>",
            RegexOption.DOT_MATCHES_ALL
        ).find(html)?.groupValues?.get(1)
            ?: error("页面结构可能已变化，没有找到视频数据")

        val loaderData = JSONObject(jsonStr).getJSONObject("loaderData")
        var item: JSONObject? = null
        for (key in loaderData.keys()) {
            val node = loaderData.optJSONObject(key) ?: continue
            val list = node.optJSONObject("videoInfoRes")?.optJSONArray("item_list")
            if (list != null && list.length() > 0) {
                item = list.getJSONObject(0)
                break
            }
        }
        item ?: error("没有找到视频信息（视频可能已删除或需要登录）")

        val title = item.optString("desc", id)
        val rawUrl = item.getJSONObject("video")
            .getJSONObject("play_addr")
            .getJSONArray("url_list")
            .getString(0)

        // 4. playwm = 有水印，play = 无水印
        VideoInfo(id, title, rawUrl.replace("playwm", "play"))
    }

    /** 下载视频到系统相册（Movies/DyParser） */
    suspend fun download(context: Context, info: VideoInfo): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "dy_${info.id}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/DyParser")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("无法创建文件")
        try {
            client.newCall(
                Request.Builder().url(info.url).header("User-Agent", UA).build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) error("下载失败：HTTP ${resp.code}")
                resolver.openOutputStream(uri)!!.use { out ->
                    resp.body!!.byteStream().copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
