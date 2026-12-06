package com.sukisu.nova.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.sukisu.nova.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 自更新：拉取 [VERSION_URL]，比 versionCode 大就提示下载安装。
 *
 * version.json 格式：
 *   { "versionCode": 10001, "versionName": "1.0.1",
 *     "url": "http://xdovosu.top/dist/xxx.apk",
 *     "changelog": "修了什么" }
 */
object Updater {
    private const val VERSION_URL = "http://xdovosu.top/dist/version.json"

    @Volatile
    private var checked = false

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private data class Info(
        val versionCode: Int,
        val versionName: String,
        val url: String,
        val changelog: String,
    )

    /** 每次进程只检查一次；有新版才弹窗 */
    fun check(activity: Activity) {
        if (checked) return
        checked = true
        Thread {
            val info = runCatching { fetch() }.getOrNull() ?: return@Thread
            if (info.versionCode <= BuildConfig.VERSION_CODE) return@Thread
            val missingUrl = info.url.isBlank()
            activity.runOnUiThread {
                AlertDialog.Builder(activity)
                    .setTitle("发现新版本 ${info.versionName}")
                    .setMessage(
                        (if (info.changelog.isBlank()) "建议更新到最新版本。" else info.changelog) +
                            if (missingUrl) "\n\n（下载地址未配置）" else "",
                    )
                    .setPositiveButton("立即更新") { _, _ ->
                        if (!missingUrl) downloadAndInstall(activity, info)
                    }
                    .setNegativeButton("以后再说", null)
                    .show()
            }
        }.start()
    }

    private fun fetch(): Info {
        val req = Request.Builder().url(VERSION_URL).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            val obj = JSONObject(body)
            return Info(
                versionCode = obj.optInt("versionCode", 0),
                versionName = obj.optString("versionName", ""),
                url = obj.optString("url", ""),
                changelog = obj.optString("changelog", ""),
            )
        }
    }

    private fun downloadAndInstall(activity: Activity, info: Info) {
        val file = File(activity.cacheDir, "xdovosu-update.apk")
        Thread {
            val ok = runCatching {
                val req = Request.Builder().url(info.url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    resp.body?.byteStream()?.use { input ->
                        file.outputStream().use { out -> input.copyTo(out) }
                    }
                    file.length() > 1024 * 1024
                }
            }.getOrDefault(false)

            activity.runOnUiThread {
                if (!ok) {
                    AlertDialog.Builder(activity)
                        .setTitle("下载失败")
                        .setMessage("请检查网络，或到 xdovosu.top 手动下载。")
                        .setPositiveButton("知道了", null)
                        .show()
                    return@runOnUiThread
                }
                runCatching {
                    val uri: Uri = FileProvider.getUriForFile(
                        activity,
                        activity.packageName + ".fileprovider",
                        file,
                    )
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    activity.startActivity(intent)
                }.onFailure {
                    AlertDialog.Builder(activity)
                        .setTitle("无法启动安装器")
                        .setMessage("安装包已下载到：\n${file.absolutePath}")
                        .setPositiveButton("知道了", null)
                        .show()
                }
            }
        }.start()
    }
}
