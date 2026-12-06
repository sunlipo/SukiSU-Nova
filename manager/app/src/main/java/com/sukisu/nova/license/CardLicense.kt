package com.sukisu.nova.license

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.sukisu.nova.ui.util.withNewRootShell
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Client for the standalone xdovo card-key service at [BASE_URL].
 *
 * Protocol (matches the server already running at :19081):
 *   POST /api/activate {card, device}          -> {ok, token, expiresAt, remainingSec, plan, error}
 *   POST /api/verify   {card, device, token}   -> {ok, expiresAt, remainingSec, error}
 */
object CardLicense {
    private const val BASE_URL = "http://xdovosu.top"
    private const val PREFS = "xdovosu_license"

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    data class Result(
        val ok: Boolean,
        val error: String?,
        val token: String?,
        val plan: String,
        val expiresAt: Long,
        val remainingSec: Long,
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Stable device identity: prefers the hardware serial (mainboard), falls back to
     * ANDROID_ID. The value is hashed and cached, so reinstalling the app on the same
     * device keeps the same id and the card stays bound.
     */
    fun deviceId(ctx: Context): String {
        val sp = prefs(ctx)
        sp.getString("device_id", null)?.takeIf { it.isNotBlank() }?.let { return it }
        val serial = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Build.getSerial() else Build.SERIAL
        }.getOrNull()
        val androidId = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        val raw = listOf(serial, androidId)
            .firstOrNull { !it.isNullOrBlank() && it != Build.UNKNOWN } ?: "unknown"
        val id = sha256("xdovosu:$raw").take(32)
        sp.edit().putString("device_id", id).apply()
        return id
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun activate(ctx: Context, card: String): Result {
        val payload = JSONObject()
            .put("card", card.trim())
            .put("device", deviceId(ctx))
            .toString()
        return runCatching {
            val request = Request.Builder()
                .url("$BASE_URL/api/activate")
                .post(payload.toRequestBody(jsonType))
                .build()
            client.newCall(request).execute().use { response ->
                val obj = JSONObject(response.body?.string().orEmpty())
                if (obj.optBoolean("ok")) {
                    val token = obj.optString("token", "")
                    val expiresAt = obj.optLong("expiresAt", 0L)
                    save(ctx, card.trim(), token, expiresAt)
                    Result(true, null, token, obj.optString("plan", ""), expiresAt, obj.optLong("remainingSec", 0L))
                } else {
                    Result(false, obj.optString("error", "激活失败"), null, "", 0L, 0L)
                }
            }
        }.getOrElse { Result(false, "无法连接到服务器", null, "", 0L, 0L) }
    }

    fun verify(ctx: Context): Result {
        val sp = prefs(ctx)
        val card = sp.getString("card", "").orEmpty()
        val token = sp.getString("token", "").orEmpty()
        if (card.isBlank() || token.isBlank()) {
            return Result(false, "未激活", null, "", 0L, 0L)
        }
        val payload = JSONObject()
            .put("card", card)
            .put("device", deviceId(ctx))
            .put("token", token)
            .toString()
        return runCatching {
            val request = Request.Builder()
                .url("$BASE_URL/api/verify")
                .post(payload.toRequestBody(jsonType))
                .build()
            client.newCall(request).execute().use { response ->
                val obj = JSONObject(response.body?.string().orEmpty())
                if (obj.optBoolean("ok")) {
                    val expiresAt = obj.optLong("expiresAt", 0L)
                    sp.edit().putLong("expires_at", expiresAt).apply()
                    Result(true, null, token, "", expiresAt, obj.optLong("remainingSec", 0L))
                } else {
                    Result(false, obj.optString("error", "校验失败"), null, "", 0L, 0L)
                }
            }
        }.getOrElse { Result(false, "无法连接到服务器", null, "", 0L, 0L) }
    }

    fun serverReachable(): Boolean = runCatching {
        val request = Request.Builder().url("$BASE_URL/admin").get().build()
        client.newCall(request).execute().use { it.code in 200..499 }
    }.getOrDefault(false)

    private fun save(ctx: Context, card: String, token: String, expiresAt: Long) {
        prefs(ctx).edit()
            .putString("card", card)
            .putString("token", token)
            .putLong("expires_at", expiresAt)
            .putBoolean("activated", true)
            .apply()

    }

    // ───────────────────────── 每次进入都要验证 ─────────────────────────
    //
    // 用户要求：不记住卡密，每次重进都重新输入。
    // 这里只用进程内标记，App 被杀掉/重启后自动失效。

    @Volatile
    private var sessionVerified = false

    fun markSessionVerified() {
        sessionVerified = true
    }

    fun isSessionVerified(): Boolean = sessionVerified
    fun isActivated(ctx: Context): Boolean {
        // 二改模板：不校验卡密，始终视为已授权
        if (!com.sukisu.nova.BuildConfig.LICENSE_ENABLED) return true
        // 被重签/改包的安装包一律视为未授权——这样即使破解者绕过了启动拦截，功能也开不起来
        if (!com.sukisu.nova.security.Guard.isGenuine(ctx)) return false
        val sp = prefs(ctx)
        if (!sp.getBoolean("activated", false)) return false
        val expiresAt = sp.getLong("expires_at", 0L)
        return expiresAt == 0L || expiresAt > System.currentTimeMillis()
    }

    fun activatedCard(ctx: Context): String = prefs(ctx).getString("card", "").orEmpty()

    fun savedExpiresAt(ctx: Context): Long = prefs(ctx).getLong("expires_at", 0L)

    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }
}
