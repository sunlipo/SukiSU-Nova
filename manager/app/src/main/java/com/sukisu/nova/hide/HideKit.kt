package com.sukisu.nova.hide

import android.content.Context
import com.sukisu.nova.ui.util.withNewRootShell
import java.io.File

/**
 * 管理器「隐身」：备份自身 APK，然后**真的把管理器卸载掉**。
 *
 * 为什么不是 7khide 那套假挂载：
 * 那种做法是骗内核「管理器不存在」，但本仓库的内核会把「看不见的管理器」判为已卸载并
 * 立刻作废管理器 uid（kernel/manager/throne_tracker.c 的 ksu_invalidate_manager_uid），
 * 于是管理器自己再也拿不到 root —— 靠 root 拉起的退出页、拨号监听也一起哑掉，
 * 一隐就锁死。真卸载没有这个副作用，而且系统层面查不到任何痕迹。
 *
 * 恢复：APK 会被复制到 /data/media/0/Download/xdovosu_restore.apk（文件管理器里的
 * 「下载」目录），点它覆盖安装即可。**装 APK 不需要 root**，所以这条路永远不会锁死。
 * 用 `pm uninstall -k` 卸载，应用数据（卡密、设置）会保留，重装后原样回来。
 */
object HideKit {
    /** 内部备份目录（root 可读写） */
    const val DIR = "/data/adb/xdovosu-hide"

    private const val BACKUP_INTERNAL = "$DIR/xdovosu.apk"

    /** 用户可见的备份（/data/media/0 就是普通 App 眼里的 /sdcard） */
    const val BACKUP_USER_DIR = "/data/media/0/Download"
    const val BACKUP_USER = "$BACKUP_USER_DIR/xdovosu_restore.apk"

    data class CmdResult(val code: Int, val output: String)

    data class Backup(
        val ready: Boolean,
        val userPath: String,
        val internalPath: String,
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

    // ───────────────────────────── 备份 ─────────────────────────────

    /**
     * 把当前安装的 APK 复制到两处：内部（给脚本/诊断用）和 Download（给用户点安装）。
     * 复制后用 `stat -c%s` 和本地文件长度比对，长度不一致就是没拷完。
     */
    fun prepare(ctx: Context): CmdResult {
        val source = ctx.applicationInfo?.sourceDir
            ?: return CmdResult(1, "拿不到自身 APK 路径")
        val sourceLen = runCatching { File(source).length() }.getOrDefault(0L)

        val r = run(
            "mkdir -p $DIR 2>/dev/null; " +
                "mkdir -p '$BACKUP_USER_DIR' 2>/dev/null; " +
                "cp -f '$source' '$BACKUP_INTERNAL' 2>/dev/null; " +
                "cp -f '$source' '$BACKUP_USER' 2>/dev/null; " +
                "chmod 0644 '$BACKUP_INTERNAL' '$BACKUP_USER' 2>/dev/null; " +
                "echo \"src=$(stat -c%s '$source' 2>/dev/null)\"; " +
                "echo \"internal=$(stat -c%s '$BACKUP_INTERNAL' 2>/dev/null)\"; " +
                "echo \"user=$(stat -c%s '$BACKUP_USER' 2>/dev/null)\""
        )
        val internal = statOf(r.output, "internal")
        val user = statOf(r.output, "user")

        fun ok(size: Long) = size > 0 && (sourceLen <= 0 || size == sourceLen)
        if (ok(internal) && ok(user)) {
            return CmdResult(0, "恢复包已备份到 $BACKUP_USER（${user / 1024 / 1024} MB）")
        }
        return CmdResult(
            if (r.code != 0) r.code else 1,
            listOf(
                "备份失败：内部=$internal 下载目录=$user 源=$sourceLen",
                r.output,
            ).filter { it.isNotBlank() }.joinToString("\n"),
        )
    }

    private fun statOf(output: String, key: String): Long =
        output.lineSequence()
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.trim()
            ?.toLongOrNull() ?: 0L

    fun backup(): Backup {
        val r = run(
            "echo \"internal=$(stat -c%s '$BACKUP_INTERNAL' 2>/dev/null)\"; " +
                "echo \"user=$(stat -c%s '$BACKUP_USER' 2>/dev/null)\""
        )
        val internal = statOf(r.output, "internal")
        val user = statOf(r.output, "user")
        return Backup(
            ready = internal > 0 && user > 0,
            userPath = BACKUP_USER,
            internalPath = BACKUP_INTERNAL,
            bytes = maxOf(internal, user),
            raw = r.output,
        )
    }

    // ───────────────────────────── 卸载 ─────────────────────────────

    /**
     * 备份确认无误之后，延迟 2 秒把自己卸载掉（`-k` 保留数据），
     * 用 setsid 脱离当前会话，避免卸载把自己这个进程杀掉时把脚本一起带走。
     */
    fun hide(ctx: Context): CmdResult {
        val pkg = ctx.packageName
        val prep = prepare(ctx)
        if (prep.code != 0) return prep

        val uninstall = run(
            "mkdir -p $DIR 2>/dev/null; " +
                "( setsid sh -c 'sleep 2; pm uninstall -k --user 0 $pkg' </dev/null >/dev/null 2>&1 & ); " +
                "echo \"将在 2 秒后卸载 $pkg（保留数据）\""
        )
        return if (uninstall.code == 0) {
            CmdResult(0, prep.output + "\n" + uninstall.output.ifBlank { "已安排卸载" })
        } else {
            CmdResult(uninstall.code, prep.output + "\n卸载命令失败：" + uninstall.output)
        }
    }

    // ───────────────────────────── 清理旧引擎 ─────────────────────────────

    /**
     * 清掉上一版的 7khide 假挂载引擎留下的东西：它会把管理器变成「内核不认」，
     * 而那个状态正是导致 root 丢失的元凶。备份文件和其他内容不动。
     */
    fun cleanupLegacyEngine(): CmdResult = run(
        // 停守护，否则它会继续把假件盖回去
        ": > /data/adb/7khide/guard.disabled 2>/dev/null; " +
            "pkill -f 'bin/7khide' 2>/dev/null; " +
            "pkill -f 'serve-keepalive' 2>/dev/null; " +
            "pkill -f 'dial-watch.sh' 2>/dev/null; " +
            "pkill -f 'webserver.sh' 2>/dev/null; " +
            // 摘掉残留的假件挂载
            "for t in \$(grep 'base.apk' /proc/mounts 2>/dev/null | awk '{print \$2}'); do " +
            "umount \"\$t\" 2>/dev/null || umount -l \"\$t\" 2>/dev/null; done; " +
            // 删脚本，但保留 APK 备份
            "rm -f $DIR/*.sh $DIR/module.prop 2>/dev/null; " +
            "rm -rf $DIR/bin $DIR/webroot 2>/dev/null; " +
            "rm -f /data/adb/service.d/xdovosu-hide.sh 2>/dev/null; " +
            "echo '已清理旧隐身引擎'" +
            "; true"
    )

    // ───────────────────────────── 自检 ─────────────────────────────

    fun diagnose(ctx: Context): String {
        val source = ctx.applicationInfo?.sourceDir.orEmpty()
        return run(
            "echo \"root=\$(id -u 2>/dev/null)\"; " +
                "echo \"pkg=${ctx.packageName}\"; " +
                "echo \"src='$source'\"; " +
                "echo \"src-size=\$(stat -c%s '$source' 2>/dev/null)\"; " +
                "echo \"backup-internal=\$(stat -c%s '$BACKUP_INTERNAL' 2>/dev/null)\"; " +
                "echo \"backup-user=\$(stat -c%s '$BACKUP_USER' 2>/dev/null)\"; " +
                "echo \"download-dir=\$(test -d '$BACKUP_USER_DIR' && echo ok || echo missing)\"; " +
                "echo \"legacy-guard=\$(pgrep -f 'bin/7khide' >/dev/null 2>&1 && echo running || echo stopped)\"; " +
                "echo \"fakes=\$(grep -c base.apk /proc/mounts 2>/dev/null)\"; " +
                "echo \"appid=\$(cmd package list packages 2>/dev/null | grep -c ${ctx.packageName})\""
        ).output.ifBlank { "自检没有输出（root 可能不可用）" }
    }
}
