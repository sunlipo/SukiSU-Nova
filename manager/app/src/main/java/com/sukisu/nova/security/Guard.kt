package com.sukisu.nova.security

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.os.Debug
import android.util.Log
import com.sukisu.nova.BuildConfig
import com.sukisu.nova.R
import java.security.MessageDigest

/**
 * 防拆包 / 防重签 / 反调试。
 *
 * 核心思路：**Android 的 APK 只要被改动过，就必须重新签名**。所以「当前签名证书指纹 != 官方指纹」
 * 基本等价于「这不是官方构建」——把付费入口、隐身入口、卡密判定全部挂到这一层上，
 * 破解者必须同时挖掉所有调用点才能用。
 *
 * 这是「提高破解成本」，不是绝对防护。真正的强校验应当放在服务端：卡密 token 绑定签名指纹，
 * 换签名就拒绝下发授权。
 */
object Guard {
    private const val TAG = "Guard"

    /**
     * 官方签名证书的 SHA-256，逐字节 XOR [SEAL_MASK] 后存成 Int 数组。
     * 这样 `strings` / `grep` 抓不到明文指纹，得真正跑起来或读代码才能还原。
     */
    private val SEAL = intArrayOf(
        251, 211, 188, 129, 80, 106, 196, 87,
        26, 142, 73, 228, 53, 46, 94, 72,
        169, 47, 154, 255, 53, 174, 187, 153,
        152, 153, 184, 172, 71, 108, 142, 201,
    )
    private const val SEAL_MASK = 0x5A

    @Volatile
    private var verdict: Boolean? = null

    /**
     * 是否为官方构建。
     *
     * 拿不到签名信息时**放行**（fail-open）：宁可放过一个破解版，也不能把正常用户挡在门外。
     * 只有确实读到了「另一个证书」才判定为被篡改。
     */
    fun isGenuine(context: Context): Boolean {
        verdict?.let { return it }
        val result = runCatching { check(context) }.getOrElse {
            Log.w(TAG, "signature inspection failed", it)
            true
        }
        verdict = result
        return result
    }

    /** 仅供调试 / 自检时强制重算 */
    fun reset() {
        verdict = null
    }

    private fun check(context: Context): Boolean {
        // 自己开发用的 debug 构建不拦
        if (BuildConfig.DEBUG) return true

        // 正常 release 包不可能带 debuggable 标记；带上就说明清单被改过（常见破解手法：方便挂调试器）
        if (isDebuggable(context)) {
            Log.w(TAG, "debuggable flag on a release build")
            return false
        }

        // 注入调试器属于破解前的标准动作
        if (isDebuggerAttached()) {
            Log.w(TAG, "debugger attached")
            return false
        }

        val digests = signatureDigests(context) ?: return true
        if (digests.isEmpty()) return true

        val expected = expectedDigest()
        val matched = digests.any { runCatching { MessageDigest.isEqual(it, expected) }.getOrDefault(false) }
        if (!matched) Log.w(TAG, "package signature does not match the official build")
        return matched
    }

    /** 被篡改时给用户看的东西：不弹崩溃，明明白白告诉他是改过的包 */
    fun showTamperDialog(activity: Activity) {
        val fingerprint = actualFingerprint(activity)
        runCatching {
            AlertDialog.Builder(activity)
                .setTitle(R.string.tamper_title)
                .setMessage(activity.getString(R.string.tamper_message, fingerprint.ifBlank { "-" }))
                .setCancelable(false)
                .setPositiveButton(R.string.tamper_exit) { _, _ -> activity.finishAffinity() }
                .show()
        }
    }

    /** 当前包的实际签名指纹（大写十六进制）。只为让用户能把它发回来排查误判，不涉及官方指纹。 */
    fun actualFingerprint(context: Context): String = runCatching {
        signatureDigests(context)?.firstOrNull()
            ?.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
            .orEmpty()
    }.getOrDefault("")

    private fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /**
     * JDWP 调试器是否挂在本进程上。
     *
     * 只看 [Debug.isDebuggerConnected] 这类确定性的信号——不读 TracerPid：
     * 隐藏 root 的模块有可能 ptrace 目标进程，那会把正常用户误判成破解者。
     */
    private fun isDebuggerAttached(): Boolean = runCatching {
        Debug.isDebuggerConnected() || Debug.waitingForDebugger()
    }.getOrDefault(false)

    private fun expectedDigest(): ByteArray = ByteArray(SEAL.size) { (SEAL[it] xor SEAL_MASK).toByte() }

    @SuppressLint("PackageManagerGetSignatures", "DeprecatedApi")
    private fun signatureDigests(context: Context): List<ByteArray>? {
        val pm = context.packageManager
        val pkg = context.packageName
        val certs = ArrayList<Signature>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo ?: return null
            // 钥匙轮换过的包会同时带历史证书，任一命中即算官方
            signing.apkContentsSigners?.let { certs.addAll(it.asList()) }
            signing.signingCertificateHistory?.let { certs.addAll(it.asList()) }
        } else {
            @Suppress("DEPRECATION")
            val sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
            if (sigs != null) certs.addAll(sigs.asList())
        }
        return certs.map {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
        }
    }
}
