package com.sukisu.nova.hide

import android.content.Context
import com.sukisu.nova.ui.util.withNewRootShell
import java.io.File

/**
 * 管理器内置的「隐身」能力。
 *
 * 不安装任何 KSU 模块：运行时把 APK 内置的 hidekit 解压到 /data/adb/xdovosu-hide，
 * 再用 root 直接执行，所以模块列表里不会出现额外模块。
 */
object HideKit {
    const val DIR = "/data/adb/xdovosu-hide"
    private const val DATA = "/data/adb/7khide"
    private const val PREFS = "xdovosu_hidekit"
    const val DEFAULT_DIAL_CODE = "*#*#7788#*#*"

    data class CmdResult(val code: Int, val output: String)

    private fun run(cmd: String): CmdResult = withNewRootShell {
        val result = newJob().add(cmd).to(ArrayList(), ArrayList()).exec()
        CmdResult(result.code, (result.out + result.err).joinToString("\n").trim())
    }

    /** 解压内置 hidekit 并补齐执行权限（幂等） */
    fun ensureInstalled(ctx: Context): CmdResult {
        val zip = File(ctx.cacheDir, "xdovosu-hide-kit.zip")
        ctx.assets.open("builtin/xdovosu-hide-module.zip").use { input ->
            zip.outputStream().use { out -> input.copyTo(out) }
        }
        return run(
            "mkdir -p $DIR && rm -rf $DIR/* && " +
                "unzip -o '${zip.absolutePath}' -d $DIR >/dev/null 2>&1; " +
                // 兜底：若 zip 里混入 Windows 换行，先转成 LF，否则脚本变量会带 \r 导致 rc=126
                "for f in $DIR/*.sh; do tr -d '\\r' < \"\$f\" > \"\$f.tmp\" 2>/dev/null && mv \"\$f.tmp\" \"\$f\"; done; " +
                "chmod 0755 $DIR/*.sh $DIR/bin/7khide 2>/dev/null; " +
                "test -x $DIR/bin/7khide"
        )
    }

    fun isHidden(): Boolean {
        val out = run("chmod 0755 $DIR/bin/7khide 2>/dev/null; $DIR/bin/7khide status 2>&1").output
        return out.contains("state=hidden") || out.contains("已隐身")
    }

    fun dialCode(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("dial_code", DEFAULT_DIAL_CODE) ?: DEFAULT_DIAL_CODE

    /** 写入暗码到配置文件，并重启拨号监听 */
    fun saveDialCode(ctx: Context, raw: String): CmdResult {
        val code = raw.trim().replace("\"", "").replace("'", "").take(32)
        if (code.isEmpty()) return CmdResult(1, "暗码不能为空")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("dial_code", code).apply()
        run(
            "sed -i 's|^DIAL_CODE=.*|DIAL_CODE=\"$code\"|' $DIR/config.sh; " +
                "sed -i 's|^DIAL_ENABLE=.*|DIAL_ENABLE=1|' $DIR/config.sh; " +
                "sed -i 's|^DIAL_ACTION=.*|DIAL_ACTION=\"unhide\"|' $DIR/config.sh; " +
                "sed -i 's|^HIDE_DATA_ADB=.*|HIDE_DATA_ADB=0|' $DIR/config.sh"
        )
        return restartWatcher()
    }

    /** 隐藏期间 /data/adb 保持可见，拨号监听才能读到自己的脚本 */
    fun prepareConfig() = run(
        "sed -i 's|^HIDE_DATA_ADB=.*|HIDE_DATA_ADB=0|' $DIR/config.sh; " +
            "sed -i 's|^AUTO_HIDE_ON_BOOT=.*|AUTO_HIDE_ON_BOOT=0|' $DIR/config.sh"
    )

    fun hide(ctx: Context): CmdResult {
        val install = ensureInstalled(ctx)
        if (install.code != 0) return CmdResult(install.code, "内置组件解压失败：${install.output}")
        prepareConfig()
        val saved = saveDialCode(ctx, dialCode(ctx))
        if (saved.code != 0) return saved
        val r = run("cd $DIR && sh action.sh on 2>&1")
        // 脚本可能因为「已经隐身」分支里的非关键命令返回非 0，此时以实际状态为准
        if (r.code != 0 && isHidden()) {
            installBootHook(ctx)
            return CmdResult(0, r.output)
        }
        if (r.code == 0) installBootHook(ctx)
        return r
    }

    fun unhide(): CmdResult = run("cd $DIR && sh action.sh off 2>&1")

    /** 杀掉 system_server 触发框架级软重启：包管理重新扫描，隐藏立即生效，无需整机重启 */
    fun softRestart(): CmdResult = run(
        "pids=\$(pidof system_server 2>/dev/null); " +
            "[ -n \"\$pids\" ] && kill -9 \$pids 2>/dev/null; " +
            "killall -9 system_server 2>/dev/null; " +
            "echo \"system_server pids=\$pids\"; " +
            "true"
    )

    fun restartWatcher(): CmdResult = run(
        "pkill -f '$DIR/dial-watch.sh' 2>/dev/null; " +
            "( setsid sh $DIR/dial-watch.sh </dev/null >>$DATA/dial.log 2>&1 & ); true"
    )

    /** 开机自动起拨号监听（写入 KSU 的 service.d，不属于模块） */
    fun installBootHook(ctx: Context): CmdResult {
        val script = File(ctx.cacheDir, "xdovosu-hide-boot.sh")
        script.writeText(
            """
            #!/system/bin/sh
            # xdovosu 内置隐身：开机恢复拨号监听（由管理器写入，非模块）
            [ -f $DIR/dial-watch.sh ] || exit 0
            mkdir -p $DATA 2>/dev/null
            chmod 0755 $DIR/bin/7khide 2>/dev/null
            ( setsid sh $DIR/dial-watch.sh </dev/null >>$DATA/dial.log 2>&1 ) &
            """.trimIndent() + "\n"
        )
        return run(
            "mkdir -p /data/adb/service.d && " +
                "cp '${script.absolutePath}' /data/adb/service.d/xdovosu-hide.sh && " +
                "chmod 0755 /data/adb/service.d/xdovosu-hide.sh"
        )
    }

    fun removeBootHook(): CmdResult = run("rm -f /data/adb/service.d/xdovosu-hide.sh")
}
