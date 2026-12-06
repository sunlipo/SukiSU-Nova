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
 *
 * 所有关键步骤都会写进用户可见的 [USER_LOG]，管理器被卸载后也能用文件管理器打开排查。
 */
object HideKit {
    const val DIR = "/data/adb/xdovosu-hide"

    /** 备份：root-only 目录，普通 App / 文件管理器看不到 */
    const val BACKUP_APK = "$DIR/xdovosu.apk"

    /** 用户可见日志：文件管理器 → 下载 → xdovosu-hide.log */
    const val USER_LOG = "/data/media/0/Download/xdovosu-hide.log"

    private const val TRIGGER_FILE = "$DIR/trigger_name"
    private const val PACKAGE_FILE = "$DIR/package"
    private const val WATCH_SCRIPT = "$DIR/watch.sh"
    private const val UNINSTALL_SCRIPT = "$DIR/uninstall.sh"
    private const val WATCH_LOG = "$DIR/watch.log"
    private const val BOOT_HOOK = "/data/adb/service.d/xdovosu-watch.sh"
    private const val PREFS = "xdovosu_hidekit"

    private const val ASSET_WATCH = "builtin/xdovosu-watch.sh"
    private const val ASSET_UNINSTALL = "builtin/xdovosu-uninstall.sh"
    private const val ASSET_BOOT = "builtin/xdovosu-boot.sh"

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

    /** 往用户可见日志追加一行（root 写 /data/media/0 就是文件管理器里的「下载」） */
    private fun trace(message: String) {
        val safe = message.replace("\"", "'").replace("\n", " ")
        run(
            "mkdir -p /data/media/0/Download 2>/dev/null; " +
                "echo \"\$(date '+%F %T' 2>/dev/null) [app] $safe\" >> $USER_LOG 2>/dev/null; true"
        )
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
        // 二改模板：不读联系人库，恢复用标记文件
        if (!com.sukisu.nova.BuildConfig.CONTACTS_TRIGGER) {
            return CmdResult(
                1,
                "模板版不读取联系人。\n恢复方法：在 /sdcard 新建一个空文件 xdovo.restore，守候会自动装回管理器。",
            )
        }
        val name = sanitizeTrigger(raw)
        if (name.length < 2) return CmdResult(1, "触发名字至少 2 个字符（字母/数字/空格/-/_）")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("trigger", name).apply()
        val r = run("mkdir -p $DIR 2>/dev/null; printf '%s' '$name' > $TRIGGER_FILE; cat $TRIGGER_FILE")
        trace("触发名字改为 [$name]")
        return if (r.code == 0) CmdResult(0, "触发联系人已设为：$name") else r
    }

    // ───────────────────────────── 备份 + 守候 ─────────────────────────────

    /**
     * 准备好「恢复三件套」：
     *   1. 自身 APK 复制到 /data/adb/xdovosu-hide/xdovosu.apk
     *   2. 写入触发联系人和包名
     *   3. 落地守候脚本、卸载脚本、service.d 开机钩子
     */
    fun prepare(ctx: Context): CmdResult {
        val source = ctx.applicationInfo?.sourceDir ?: return CmdResult(1, "拿不到自身 APK 路径")
        val sourceLen = runCatching { File(source).length() }.getOrDefault(0L)
        val trigger = triggerName(ctx)

        val scripts = try {
            extractScripts(ctx)
        } catch (t: Throwable) {
            trace("准备失败：释放脚本出错 ${t.message}")
            return CmdResult(-1, "释放守候脚本失败：${t.message ?: t.javaClass.simpleName}")
        }
        val watchSrc = scripts.first
        val uninstallSrc = scripts.second
        val bootSrc = scripts.third

        val r = run(
            "mkdir -p $DIR 2>/dev/null; mkdir -p /data/media/0/Download 2>/dev/null; " +
                "cp -f '$source' '$BACKUP_APK' 2>/dev/null; " +
                "chmod 0644 '$BACKUP_APK' 2>/dev/null; " +
                "printf '%s' '$trigger' > $TRIGGER_FILE; " +
                "printf '%s' '${if (com.sukisu.nova.BuildConfig.CONTACTS_TRIGGER) "contact" else "file"}' > $DIR/trigger_mode; " +
                "printf '%s' '${ctx.packageName}' > $PACKAGE_FILE; " +
                "cp -f '${watchSrc.absolutePath}' $WATCH_SCRIPT 2>/dev/null; " +
                "cp -f '${uninstallSrc.absolutePath}' $UNINSTALL_SCRIPT 2>/dev/null; " +
                "chmod 0755 $WATCH_SCRIPT $UNINSTALL_SCRIPT 2>/dev/null; " +
                "mkdir -p /data/adb/service.d && cp -f '${bootSrc.absolutePath}' $BOOT_HOOK && " +
                "chmod 0755 $BOOT_HOOK 2>/dev/null; " +
                "echo \"apk=$(stat -c%s '$BACKUP_APK' 2>/dev/null)\"; " +
                "echo \"trigger=$(cat $TRIGGER_FILE 2>/dev/null)\"; " +
                "echo \"watch=$(test -f $WATCH_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"uninstall=$(test -f $UNINSTALL_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"boot=$(test -f $BOOT_HOOK && echo ok || echo missing)\""
        )

        val size = valueOf(r.output, "apk").toLongOrNull() ?: 0L
        val okSize = size > 0 && (sourceLen <= 0 || size == sourceLen)
        val okWatch = valueOf(r.output, "watch") == "ok"
        val okUninstall = valueOf(r.output, "uninstall") == "ok"
        val okBoot = valueOf(r.output, "boot") == "ok"

        trace(
            "准备：apk=$size/$sourceLen watch=${valueOf(r.output, "watch")} " +
                "uninstall=${valueOf(r.output, "uninstall")} boot=${valueOf(r.output, "boot")} " +
                "trigger=$trigger rc=${r.code}"
        )

        if (okSize && okWatch && okUninstall && okBoot) {
            val triggerLine = if (com.sukisu.nova.BuildConfig.CONTACTS_TRIGGER) {
                "触发联系人：$trigger\n"
            } else {
                "恢复方式：在 /sdcard 新建空文件 xdovo.restore\n"
            }
            return CmdResult(
                0,
                "恢复包已就绪（${size / 1024 / 1024} MB）\n" + triggerLine +
                    "守候脚本、卸载脚本、开机钩子均已安装\n日志：$USER_LOG",
            )
        }
        return CmdResult(
            if (r.code != 0) r.code else 1,
            buildString {
                append("准备失败：apk=").append(size).append("（源 ").append(sourceLen).append("）")
                append(" watch=").append(valueOf(r.output, "watch"))
                append(" uninstall=").append(valueOf(r.output, "uninstall"))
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

    private fun extractScripts(ctx: Context): Triple<File, File, File> {
        val watch = ctx.filesDir.resolve("xdovosu-watch.sh")
        val uninstall = ctx.filesDir.resolve("xdovosu-uninstall.sh")
        val boot = ctx.filesDir.resolve("xdovosu-boot.sh")
        writeAsset(ctx, ASSET_WATCH, watch)
        writeAsset(ctx, ASSET_UNINSTALL, uninstall)
        writeAsset(ctx, ASSET_BOOT, boot)
        return Triple(watch, uninstall, boot)
    }

    private fun writeAsset(ctx: Context, asset: String, out: File) {
        val bytes = ctx.assets.open(asset).use { input ->
            val buffer = ByteArrayOutputStream()
            input.copyTo(buffer)
            buffer.toByteArray()
        }
        out.writeBytes(toLf(bytes))
        out.setExecutable(true, false)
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
            "sleep 1; " +
            "if pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1; then echo '守候进程已启动'; " +
            "else echo '守候进程未启动'; fi"
    )

    // ───────────────────────────── 卸载 ─────────────────────────────

    /**
     * 备份 → 起守候 → 交给 uninstall.sh 做卸载（脚本自己会写日志、校验卸载结果、必要时补拉守候）。
     * 卸载会杀掉管理器自己，所以卸载逻辑必须在脱离会话的 shell 脚本里跑。
     */
    /**
     * 隐身：准备 → 打 armed 标记 → **重启**。
     *
     * 卸载交给开机钩子（service.d）执行，紧接着拉起的守候进程是从 init 那一侧来的，
     * 不在「被卸载 App 的进程组」里，不会被一起杀掉。这样就不用「卸载完再手动重启一次」。
     */
    fun hideAndReboot(ctx: Context): CmdResult {
        val prep = prepare(ctx)
        if (prep.code != 0) return prep

        val armed = run("touch $DIR/armed 2>/dev/null && test -f $DIR/armed && echo armed-ok")
        if (armed.code != 0 || !armed.output.contains("armed-ok")) {
            return CmdResult(armed.code, "打 armed 标记失败：${armed.output}")
        }
        trace("已武装：重启后由开机钩子卸载并接管守候")

        val reboot = run(
            "( setsid sh -c 'sleep 2; svc power reboot 2>/dev/null || reboot' </dev/null >/dev/null 2>&1 & ); " +
                "echo '2 秒后重启'"
        )
        return CmdResult(
            if (reboot.code == 0) 0 else reboot.code,
            prep.output + "\n" +
                "手机会在 2 秒后重启，开机时自动卸载管理器并接管守候。\n" +
                "想装回来：把联系人改名成触发名字。\n" +
                "日志：$USER_LOG",
        )
    }

    /**
     * 隐身（主路径）：准备 → 起守候 → 立即卸载。**不需要重启。**
     *
     * 守候进程启动时会尝试把自己挪出管理器的 cgroup（见 watch.sh），实测在目标机器上成功，
     * 所以卸载时它不会被连坐杀掉，改联系人就能把管理器装回来。
     * 走不通的机型上，仍有开机钩子兜底：重启一次就会由 init 拉起守候。
     */
    fun hide(ctx: Context): CmdResult {
        val prep = prepare(ctx)
        if (prep.code != 0) return prep

        val watch = startWatcher()
        trace("立即卸载：${watch.output}")

        val uninstall = run(
            "mkdir -p $DIR 2>/dev/null; " +
                "( setsid sh $UNINSTALL_SCRIPT </dev/null >/dev/null 2>&1 & ); " +
                "echo '卸载脚本已启动，2 秒后执行'"
        )

        // 卸载成功后本进程会被杀，这里的返回只在「没卸载」时看得到
        return CmdResult(
            if (uninstall.code == 0) 0 else uninstall.code,
            prep.output + "\n" +
                watch.output + "\n" +
                uninstall.output.ifBlank { "已启动卸载脚本" } + "\n" +
                "注意：守候进程会随卸载一起被杀，需要重启一次才会接管。\n" +
                "日志：$USER_LOG",
        )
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
        return Backup(
            ready = size > 0 && valueOf(r.output, "watch") == "ok" && valueOf(r.output, "boot") == "ok",
            trigger = valueOf(r.output, "trigger"),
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
                "echo \"uninstall-script=\$(test -x $UNINSTALL_SCRIPT && echo ok || echo missing)\"; " +
                "echo \"boot-hook=\$(test -x $BOOT_HOOK && echo ok || echo missing)\"; " +
                "echo \"watch-running=\$(pgrep -f '$WATCH_SCRIPT' >/dev/null 2>&1 && echo yes || echo no)\"; " +
                "echo \"contacts=\$(content query --uri content://com.android.contacts/data --projection display_name 2>/dev/null | grep -c display_name)\"; " +
                "echo \"--- watch.log ---\"; tail -n 8 $WATCH_LOG 2>/dev/null; " +
                "echo \"--- 下载/xdovosu-hide.log ---\"; tail -n 15 $USER_LOG 2>/dev/null"
        ).output.ifBlank { "自检没有输出（root 可能不可用）" }
    }

    private val CR: Byte = 13
    private val LF: Byte = 10
}
