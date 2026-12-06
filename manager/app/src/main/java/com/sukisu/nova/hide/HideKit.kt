package com.sukisu.nova.hide

import android.content.Context
import com.sukisu.nova.ui.util.withNewRootShell
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 管理器「隐身」：备份自身 APK 到 /data/adb，然后**真的把管理器卸载掉**；
 * 之后由一个 root 守候进程盯着联系人，命中「触发联系人」就把管理器静默装回来。
 *
 * 为什么不用 7khide 那套假挂载：本仓库内核会把「看不见的管理器」判为已卸载并作废管理器 uid
 * （kernel/manager/throne_tracker.c），而管理器是唯一不用进授权名单就能拿 root 的身份
 * （kernel/policy/allowlist.c），于是管理器自己失 root，靠它拉起的退出页/拨号监听全部哑掉。
 *
 * 为什么守候进程能活下来：它不是 App，是 root shell 脚本。开机由 /data/adb/service.d 拉起，
 * root 查 ContentProvider 不受运行时权限限制，也不需要 KSU 的授权弹窗（那个弹窗恰好在管理器里）。
 */
object HideKit {
    const val DIR = "/data/adb/xdovosu-hide"

    /** 备份：root-only 目录，普通 App / 文件管理器看不到 */
    const val BACKUP_APK = "$DIR/xdovosu.apk"

    private const val TRIGGER_FILE = "$DIR/trigger_name"
    private const val PACKAGE_FILE = "$DIR/package"
    private const val WATCH_SCRIPT = "$DIR/watch.sh"
    private const val WATCH_LOG = "$DIR/watch.log"
    private const val BOOT_HOOK = "/data/adb/service.d/xdovosu-watch.sh"
    private const val PREFS = "xdovosu_hidekit"
    private const val WATCH_ASSET = "builtin/xdovosu-watch.sh"

    const val DEFAULT_TRIGGER = "7788"

    data class CmdResult(val code: Int, val output: String)

    data class Backup(
        val ready: Boolean,
        val trigger: String,
        val bytes: Long,
        val raw: String,
    )

    // ───────────────────────────── root 执行 ─────────────────────────────

    private fun run(cmd: String): CmdResult = try {
        withNewRootShell {
            val result = newJob().add(cmd).to(ArrayList(), ArrayList()).exec()
            CmdResult(result.code, (result.out + result.err).joinToString("\n").trim())
        }
    } catch (t: Throwable) {
        CmdResult(-1, t.message ?: t.javaClass.simpleName)
    }

    // ───────────────────────────── 触发联系人 ─────────────────────────────

    fun triggerName(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("trigger", null)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_TRIGGER

    /** 联系人名只保留可见字符，去掉引号/换行，避免写进 shell 文件时被拆开 */
    private fun sanitizeTrigger(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }
            .trim()
            .take(24)

    fun saveTriggerName(ctx: Context, raw: String): CmdResult {
        val name = sanitizeTrigger(raw)
        if (name.length < 2) return CmdResult(1, "触发名字至少 2 个字符（字母/数字/空格/-/_）")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("trigger", name).apply()
        val r = run("mkdir -p $DIR 2>/dev/null; printf '%s' '$name' > $TRIGGER_FILE; cat $TRIGGER_FILE")
        return if (r.code == 0) CmdResult(0, "触发联系人已设为：$name") else r
    }

    // ───────────────────────────── 备份 + 守候 ─────────────────────────────

    /**
     * 准备好「恢复三件套」：
     *   1. 自身 APK 复制到 /data/adb/xdovosu-hide/xdovosu.apk
     *   2. 写入触发联系人和包名
     *   3. 落地守候脚本 + service.d 开机钩子
     */
    fun prepare(ctx: Context): CmdResult {
        val source = ctx.applicationInfo?.sourceDir ?: return CmdResult(1, "拿不到自身 APK 路径")
        val sourceLen = runCatching { File(source).length() }.getOrDefault(0L)
        val trigger = triggerName(ctx)

        val script = try {
            extractWatchScript(ctx)
        } catch (t: Throwable) {
            return CmdResult(-1, "释放守候脚本失败：${t.message ?: t.javaClass.simpleName}")
        }
        val hook = File(ctx.filesDir, "xdovosu-boot-watch.sh")
        runCatching {
            hook.writeText(
                "#!/system/bin/sh\n" +
                    "[ -f $WATCH_SCRIPT ] || exit 0\n" +
                    "( setsid sh $WATCH_SCRIPT </dev/null >/dev/null 2>&1 & )\n"
            )
        }

        val r = run(
            "mkdir -p $DIR 2>/dev/null; " +
                "cp -f '$source' '$BACKUP_APK' 2>/dev/null; " +
                "chmod 0644 '$BACKUP_APK' 2>/dev/null; " +
                "printf '%s' '$trigger' > $TRIGGER_FILE; " +
                "printf '%s' '${ctx.packageName}' > $PACKAGE_FILE; " +
                "cp -f '${script.absolutePath}' $WATCH_SCRIPT 2>/dev/null; " +
                "chmod 0755 $WATCH_SCRIPT 2>/dev/null; " +
                "mkdir -p /data/adb/service.d && cp -f '${hook.absolutePath}' $BOOT_HOOK && " +
                "chmod 0755 $BOOT_HOOK 2>/dev/null; " +
                "echo \"apk=$(stat -c%s '$BACKUP_APK' 2>/dev/null)\"; " +
                "echo \"trigger=$(cat $TRIGGER_FILE 2>/dev/null)\"; " +
                "echo \"watch=$(test -f $WATCH_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"boot=$(test -f $BOOT_HOOK && echo ok || echo missing)\""
        )

        val size = valueOf(r.output, "apk").toLongOrNull() ?: 0L
        val okSize = size > 0 && (sourceLen <= 0 || size == sourceLen)
        val okWatch = valueOf(r.output, "watch") == "ok"
        val okBoot = valueOf(r.output, "boot") == "ok"
        if (okSize && okWatch && okBoot) {
            return CmdResult(
                0,
                "恢复包已就绪（${size / 1024 / 1024} MB）\n触发联系人：$trigger\n守候脚本与开机钩子已安装",
            )
        }
        return CmdResult(
            if (r.code != 0) r.code else 1,
            buildString {
                append("准备失败：apk=").append(size).append("（源 ").append(sourceLen).append("）")
                append(" watch=").append(valueOf(r.output, "watch"))
                append(" boot=").append(valueOf(r.output, "boot"))
                if (r.output.isNotBlank()) append('\n').append(r.output)
            },
        )
    }

    private fun valueOf(output: String, key: String): String =
        output.lineSequence()
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.trim()
            .orEmpty()

    private fun extractWatchScript(ctx: Context): File {
        val out = File(ctx.filesDir, "xdovosu-watch.sh")
        val bytes = ctx.assets.open(WATCH_ASSET).use { input ->
            val buffer = ByteArrayOutputStream()
            input.copyTo(buffer)
            buffer.toByteArray()
        }
        out.writeBytes(toLf(bytes))
        out.setExecutable(true, false)
        return out
    }

    private fun toLf(src: ByteArray): ByteArray {
        if (src.none { it == CR }) return src
        val out = ByteArrayOutputStream(src.size)
        var i = 0
        while (i < src.size) {
            val b = src[i]
            if (b == CR) {
                out.write(LF.toInt())
                if (i + 1 < src.size && src[i + 1] == LF) i++
            } else {
                out.write(b.toInt())
            }
            i++
        }
        return out.toByteArray()
    }

    /** 启动守候进程（它自己会先等管理器被卸载，所以可以在卸载之前就起来） */
    fun startWatcher(): CmdResult = run(
        "mkdir -p $DIR 2>/dev/null; " +
            "pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1 || " +
            "( setsid sh $WATCH_SCRIPT </dev/null >/dev/null 2>&1 & ); " +
            "sleep 1; pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1 && echo '守候进程已启动' || echo '守候进程未启动'"
    )

    // ───────────────────────────── 卸载 ─────────────────────────────

    /**
     * 备份 → 起守候 → 2 秒后 `pm uninstall -k`（保留应用数据）。
     * setsid 脱离会话：卸载会杀掉自己这个进程，不脱离的话脚本会被一起收走。
     */
    fun hide(ctx: Context): CmdResult {
        val pkg = ctx.packageName
        val prep = prepare(ctx)
        if (prep.code != 0) return prep

        val watch = startWatcher()

        val uninstall = run(
            "( setsid sh -c 'sleep 2; pm uninstall -k --user 0 $pkg' </dev/null >/dev/null 2>&1 & ); " +
                "echo \"2 秒后卸载 $pkg（保留数据）\""
        )
        val output = buildString {
            append(prep.output).append('\n')
            append(watch.output).append('\n')
            append(uninstall.output.ifBlank { "已安排卸载" })
        }
        return if (uninstall.code == 0) CmdResult(0, output) else CmdResult(uninstall.code, output)
    }

    // ───────────────────────────── 清理旧引擎 ─────────────────────────────

    /** 清掉上一版 7khide 假挂载的残留（守护、假挂载、service.d 钩子），备份不动 */
    fun cleanupLegacyEngine(): CmdResult = run(
        ": > /data/adb/7khide/guard.disabled 2>/dev/null; " +
            "pkill -f 'bin/7khide' 2>/dev/null; " +
            "pkill -f 'serve-keepalive' 2>/dev/null; " +
            "pkill -f 'dial-watch.sh' 2>/dev/null; " +
            "pkill -f 'webserver.sh' 2>/dev/null; " +
            "for t in \$(grep 'base.apk' /proc/mounts 2>/dev/null | awk '{print \$2}'); do " +
            "umount \"\$t\" 2>/dev/null || umount -l \"\$t\" 2>/dev/null; done; " +
            "rm -f /data/adb/service.d/xdovosu-hide.sh 2>/dev/null; " +
            "echo '已清理旧隐身引擎'; true"
    )

    // ───────────────────────────── 自检 ─────────────────────────────

    fun backup(): Backup {
        val r = run(
            "echo \"apk=$(stat -c%s '$BACKUP_APK' 2>/dev/null)\"; " +
                "echo \"trigger=$(cat $TRIGGER_FILE 2>/dev/null)\"; " +
                "echo \"watch=$(test -f $WATCH_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"boot=$(test -f $BOOT_HOOK && echo ok || echo missing)\"; " +
                "echo \"running=$(pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1 && echo yes || echo no)\""
        )
        val size = valueOf(r.output, "apk").toLongOrNull() ?: 0L
        val trigger = valueOf(r.output, "trigger")
        return Backup(
            ready = size > 0 && valueOf(r.output, "watch") == "ok" && valueOf(r.output, "boot") == "ok",
            trigger = trigger,
            bytes = size,
            raw = r.output,
        )
    }

    fun diagnose(ctx: Context): String {
        val source = ctx.applicationInfo?.sourceDir.orEmpty()
        return run(
            "echo \"root=\$(id -u 2>/dev/null)\"; " +
                "echo \"src='$source' size=\$(stat -c%s '$source' 2>/dev/null)\"; " +
                "echo \"backup=\$(stat -c%s '$BACKUP_APK' 2>/dev/null)\"; " +
                "echo \"trigger=\$(cat $TRIGGER_FILE 2>/dev/null)\"; " +
                "echo \"watch-script=\$(test -x $WATCH_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"boot-hook=\$(test -x $BOOT_HOOK && echo ok || echo missing)\"; " +
                "echo \"watch-running=\$(pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1 && echo yes || echo no)\"; " +
                "echo \"contacts=\$(content query --uri content://com.android.contacts/data --projection display_name 2>/dev/null | grep -c display_name)\"; " +
                "echo \"--- watch.log ---\"; " +
                "tail -n 12 $WATCH_LOG 2>/dev/null"
        ).output.ifBlank { "自检没有输出（root 可能不可用）" }
    }

    private val CR: Byte = 13
    private val LF: Byte = 10
}
