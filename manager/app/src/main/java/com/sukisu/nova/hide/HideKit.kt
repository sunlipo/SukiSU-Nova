package com.sukisu.nova.hide

import android.content.Context
import com.sukisu.nova.ui.util.withNewRootShell
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * 管理器内置的「隐身」能力。
 *
 * 不安装任何 KSU 模块：运行时把 APK 里内置的 hidekit 解压到 /data/adb/xdovosu-hide，
 * 再用 root 直接执行，所以模块列表里不会出现额外模块。
 *
 * 注意：脚本内部用 MODDIR 从 $0（脚本自身路径）推导所在目录，所以**必须用绝对路径**调用
 * （`sh /data/adb/xdovosu-hide/action.sh on`）。若用 `cd DIR && sh action.sh` 调用，
 * `$0` 只是 `action.sh`，MODDIR 会退化成 `action.sh`，进而 BIN 找不到 → 隐身永远失败。
 */
object HideKit {
    /** 解压后的脚本目录（root 可读写，且不会出现在模块列表里） */
    const val DIR = "/data/adb/xdovosu-hide"

    /** 运行数据目录（7khide 自己维护） */
    private const val DATA = "/data/adb/7khide"

    private const val PREFS = "xdovosu_hidekit"
    private const val ZIP_ASSET = "builtin/xdovosu-hide-module.zip"

    /** 内置组件版本；改了 zip 内容必须 +1，否则设备上不会重新解压 */
    private const val KIT_VERSION = "2"

    const val DEFAULT_DIAL_CODE = "*#*#7788#*#*"
    const val WEB_PORT = 18472
    const val WEB_PATH = "/gdtx"

    data class CmdResult(val code: Int, val output: String)

    fun exitUrl(): String = "http://127.0.0.1:$WEB_PORT$WEB_PATH/"

    // ───────────────────────────── root 执行 ─────────────────────────────

    private fun run(cmd: String): CmdResult = try {
        withNewRootShell {
            val result = newJob().add(cmd).to(ArrayList(), ArrayList()).exec()
            CmdResult(result.code, (result.out + result.err).joinToString("\n").trim())
        }
    } catch (t: Throwable) {
        // 拿不到 root / shell 崩溃时不要抛给 UI，直接当成失败返回
        CmdResult(-1, t.message ?: t.javaClass.simpleName)
    }

    // ───────────────────────────── 内置组件安装 ─────────────────────────────

    /**
     * 把 assets 里的 hidekit 解压到 App 私有目录（Java 侧完成，顺便把 .sh 的 CRLF 掰成 LF，
     * 避免脚本因 `\r` 报 rc=126），再用 root 复制到 [DIR]。
     *
     * 已经装好且版本一致时直接返回，避免每次隐藏都把正在运行的脚本目录重写一遍。
     */
    fun ensureInstalled(ctx: Context): CmdResult {
        if (run("test -x $DIR/bin/7khide && [ \"\$(cat $DIR/.kit-version 2>/dev/null)\" = \"$KIT_VERSION\" ]").code == 0) {
            return CmdResult(0, "内置组件已就绪")
        }
        val src = try {
            extractAsset(ctx)
        } catch (t: Throwable) {
            return CmdResult(-1, "解包内置组件失败：${t.message ?: t.javaClass.simpleName}")
        }
        val copy = run(
            "mkdir -p $DIR/bin $DIR/webroot 2>/dev/null; " +
                "cp -rf '${src.absolutePath}/bin' '${src.absolutePath}/webroot' '$DIR'/ 2>/dev/null; " +
                "cp -f '${src.absolutePath}'/*.sh '$DIR'/ 2>/dev/null; " +
                "cp -f '${src.absolutePath}/module.prop' '$DIR'/ 2>/dev/null; " +
                "chmod 0755 $DIR/*.sh $DIR/bin/7khide 2>/dev/null; " +
                "echo $KIT_VERSION > $DIR/.kit-version 2>/dev/null; " +
                "test -x $DIR/bin/7khide"
        )
        if (copy.code == 0) return CmdResult(0, "内置组件已安装")

        // 兜底：极少数机器上 root shell 读不到 App 私有目录，退回用设备端 unzip
        val zip = File(ctx.filesDir, "hidekit.zip")
        runCatching {
            ctx.assets.open(ZIP_ASSET).use { input ->
                zip.outputStream().use { out -> input.copyTo(out) }
            }
        }
        val alt = run(
            "mkdir -p $DIR && rm -rf $DIR/* 2>/dev/null; " +
                "unzip -o '${zip.absolutePath}' -d $DIR >/dev/null 2>&1; " +
                "for f in $DIR/*.sh; do tr -d '\\r' < \"\$f\" > \"\$f.tmp\" 2>/dev/null && mv \"\$f.tmp\" \"\$f\"; done; " +
                "chmod 0755 $DIR/*.sh $DIR/bin/7khide 2>/dev/null; " +
                "echo $KIT_VERSION > $DIR/.kit-version 2>/dev/null; " +
                "test -x $DIR/bin/7khide"
        )
        return if (alt.code == 0) {
            CmdResult(0, "内置组件已安装（unzip）")
        } else {
            CmdResult(
                if (alt.code != 0) alt.code else copy.code,
                listOf(copy.output, alt.output).filter { it.isNotBlank() }.joinToString("\n")
                    .ifBlank { "安装内置组件失败：无法写入 $DIR" },
            )
        }
    }

    private fun extractAsset(ctx: Context): File {
        val dir = File(ctx.filesDir, "hidekit")
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs()
        ZipInputStream(ctx.assets.open(ZIP_ASSET).buffered()).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = File(dir, entry.name)
                    out.parentFile?.mkdirs()
                    val bytes = readEntry(zin)
                    out.writeBytes(if (entry.name.endsWith(".sh")) toLf(bytes) else bytes)
                    if (entry.name.endsWith(".sh") || entry.name == "bin/7khide") {
                        out.setExecutable(true, false)
                    }
                }
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
        return dir
    }

    private fun readEntry(zin: ZipInputStream): ByteArray {
        val buffer = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        while (true) {
            val n = zin.read(buffer)
            if (n <= 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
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

    // ───────────────────────────── 配置 ─────────────────────────────

    fun dialCode(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("dial_code", DEFAULT_DIAL_CODE)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_DIAL_CODE

    /** 暗码只允许拨号盘里真实存在的字符，顺便杜绝 shell 注入 */
    private fun sanitizeDialCode(raw: String): String =
        raw.filter { it.isDigit() || it == '*' || it == '#' || it == '+' }.take(24)

    /** 把 UI 里的暗码 / 固定开关写进 config.sh（幂等） */
    fun applyConfig(ctx: Context): CmdResult {
        val code = sanitizeDialCode(dialCode(ctx)).ifBlank { DEFAULT_DIAL_CODE }
        return run(
            "sed -i 's|^DIAL_CODE=.*|DIAL_CODE=\"$code\"|' $DIR/config.sh 2>/dev/null; " +
                "sed -i 's|^DIAL_ENABLE=.*|DIAL_ENABLE=1|' $DIR/config.sh 2>/dev/null; " +
                "sed -i 's|^DIAL_ACTION=.*|DIAL_ACTION=\"unhide\"|' $DIR/config.sh 2>/dev/null; " +
                "sed -i 's|^HIDE_DATA_ADB=.*|HIDE_DATA_ADB=0|' $DIR/config.sh 2>/dev/null; " +
                "sed -i 's|^AUTO_HIDE_ON_BOOT=.*|AUTO_HIDE_ON_BOOT=0|' $DIR/config.sh 2>/dev/null; " +
                "sed -i 's|^EXPIRE_MINUTES=.*|EXPIRE_MINUTES=0|' $DIR/config.sh 2>/dev/null; " +
                "grep -E '^(DIAL_CODE|DIAL_ENABLE|DIAL_ACTION)=' $DIR/config.sh 2>/dev/null; " +
                "true"
        )
    }

    /** 写入暗码到配置文件，并重启拨号监听 */
    fun saveDialCode(ctx: Context, raw: String): CmdResult {
        val code = sanitizeDialCode(raw)
        if (code.length < 4) return CmdResult(1, "暗码至少 4 位（只能是数字、*、#、+）")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("dial_code", code).apply()
        val install = ensureInstalled(ctx)
        if (install.code != 0) return install
        val cfg = applyConfig(ctx)
        if (cfg.code != 0) return CmdResult(cfg.code, cfg.output)
        return restartWatcher()
    }

    // ───────────────────────────── 隐身 / 解除 ─────────────────────────────

    /**
     * 隐身状态。
     *
     * [marked] 只代表 `state` 文件写着 hidden —— 重启后挂载消失、状态文件却还在，
     * 这时 marked=true 但内核早就重新认主了。**是否真的生效只看 [hidden]**（内核校验 + 假件挂载数）。
     */
    data class Status(
        val hidden: Boolean,
        val marked: Boolean,
        val mounts: Int,
        val raw: String,
    )

    fun status(): Status {
        val raw = run("chmod 0755 $DIR/bin/7khide 2>/dev/null; timeout 15 $DIR/bin/7khide status 2>&1").output
        val mounts = run("grep -c base.apk /proc/mounts 2>/dev/null")
            .output.trim().toIntOrNull() ?: 0
        val marked = raw.contains("state=hidden")
        val verified = raw.contains("✅ 已隐身") && mounts > 0
        return Status(hidden = verified, marked = marked, mounts = mounts, raw = raw)
    }

    fun isHidden(): Boolean = status().hidden

    /** 只清状态、不做任何挂载动作（面板显示「上次的记录」用） */
    fun isMarkedHidden(): Boolean = status().marked

    /**
     * 真正把管理器藏起来。
     *
     * 关键在于 `action.sh on` 在「状态已是 hidden」时会直接早退（只检查退出页），而重启/装新包之后
     * 挂载其实已经没了 —— 所以这里必须自己校验，并依次升级修复手段：
     * action.sh → reassert → unhide 后完整重来。
     */
    fun hide(ctx: Context): CmdResult {
        // 隐身是高价值功能，二次打包的包直接不给用
        if (!com.sukisu.nova.security.Guard.isGenuine(ctx)) {
            return CmdResult(1, "非官方版本，功能已停用")
        }
        val install = ensureInstalled(ctx)
        if (install.code != 0) return CmdResult(install.code, "内置组件不可用：${install.output}")
        applyConfig(ctx)

        val log = StringBuilder()

        fun attempt(title: String, cmd: String) {
            log.append("» ").append(title).append('\n')
            log.append(run(cmd).output.ifBlank { "(无输出)" }).append('\n')
        }

        attempt("action.sh on", "sh $DIR/action.sh on 2>&1")
        ensureGuard()
        if (status().hidden) return done(ctx, log)

        // 状态说已隐身、实际没盖住 —— 用二进制自带的修复命令重新挂
        attempt(
            "reassert（重新挂载）",
            "timeout 40 $DIR/bin/7khide reassert 2>&1",
        )
        if (status().hidden) return done(ctx, log)

        // 最后兜底：解除干净再完整隐一次
        attempt(
            "解除后重新隐身",
            "timeout 20 $DIR/bin/7khide unhide 2>&1; sleep 1; " +
                "timeout 25 $DIR/bin/7khide hide --minutes 0 " +
                "--web-port $WEB_PORT --web-path $WEB_PATH 2>&1",
        )
        ensureGuard()
        val final = status()
        if (final.hidden) return done(ctx, log)

        log.append("» 最终状态\n").append(final.raw.ifBlank { "(status 无输出)" })
        return CmdResult(1, log.toString().trim())
    }

    private fun done(ctx: Context, log: StringBuilder): CmdResult {
        installBootHook(ctx)
        return CmdResult(0, log.toString().trim())
    }

    /** 显式修复：只做重新挂载 */
    fun repair(): CmdResult = run(
        "timeout 40 $DIR/bin/7khide reassert 2>&1"
    )

    fun unhide(): CmdResult = run("sh $DIR/action.sh off 2>&1")

    /** 守护进程是挂载能一直活着的前提（它一死，假件挂载就跟着没了） */
    private fun ensureGuard(): CmdResult = run(
        "mkdir -p $DATA 2>/dev/null; " +
            "pgrep -f 'bin/7khide guard' >/dev/null 2>&1 || " +
            "( setsid $DIR/bin/7khide guard --detach --interval 2 </dev/null >>$DATA/serve.log 2>&1 & ); " +
            "true"
    )

    /** 杀掉 system_server 触发框架级软重启：包管理重新扫描，隐藏/恢复立即生效，无需整机重启 */
    fun softRestart(): CmdResult = run(
        "pids=\$(pidof system_server 2>/dev/null); " +
            "[ -n \"\$pids\" ] && kill -9 \$pids 2>/dev/null; " +
            "killall -9 system_server 2>/dev/null; " +
            "echo \"system_server pids=\$pids\"; " +
            "true"
    )

    fun restartWatcher(): CmdResult = run(
        "pkill -f '$DIR/dial-watch.sh' 2>/dev/null; " +
            "mkdir -p $DATA 2>/dev/null; " +
            "( setsid sh $DIR/dial-watch.sh </dev/null >>$DATA/dial.log 2>&1 & ); " +
            "echo \"暗码已保存，拨号监听已重启\""
    )

    /** 开机自动起拨号监听（写入 KSU 的 service.d，不属于模块） */
    fun installBootHook(ctx: Context): CmdResult {
        val script = File(ctx.cacheDir, "xdovosu-hide-boot.sh")
        runCatching {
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
        }
        return run(
            "mkdir -p /data/adb/service.d && " +
                "cp -f '${script.absolutePath}' /data/adb/service.d/xdovosu-hide.sh && " +
                "chmod 0755 /data/adb/service.d/xdovosu-hide.sh"
        )
    }

    fun removeBootHook(): CmdResult = run("rm -f /data/adb/service.d/xdovosu-hide.sh")

    // ───────────────────────────── 自检 ─────────────────────────────

    /**
     * 一次性把「隐身到底卡在哪」需要看的都抓出来，展示在面板日志里。
     * 用户报「没效果」时这段输出就是诊断依据。
     */
    fun diagnose(): String = run(
        "echo \"root=\$(id -u 2>/dev/null)\"; " +
            "echo \"kit=\$(cat $DIR/.kit-version 2>/dev/null)\"; " +
            "echo \"bin=\$(test -x $DIR/bin/7khide && echo ok || echo missing)\"; " +
            "echo \"status=\$(timeout 6 $DIR/bin/7khide status 2>&1)\"; " +
            "echo \"license=\$(sh $DIR/license.sh status 2>&1)\"; " +
            "echo \"manager-prefs=\$(test -r /data/data/me.xdovosu.love/shared_prefs/xdovosu_license.xml && echo readable || echo unreadable)\"; " +
            "echo \"keepalive=\$(pgrep -f serve-keepalive >/dev/null 2>&1 && echo running || echo stopped)\"; " +
            "echo \"guard=\$(pgrep -f 'bin/7khide guard' >/dev/null 2>&1 && echo running || echo stopped)\"; " +
            "echo \"webserver=\$(pgrep -f webserver.sh >/dev/null 2>&1 && echo running || echo stopped)\"; " +
            "echo \"dialwatch=\$(pgrep -f dial-watch >/dev/null 2>&1 && echo running || echo stopped)\"; " +
            "echo \"telephony=\$(pm list features 2>/dev/null | grep -c android.hardware.telephony)\"; " +
            "echo \"uiautomator=\$(test -x /system/bin/uiautomator && echo ok || echo missing)\"; " +
            "echo \"fakes=\$(grep -c base.apk /proc/mounts 2>/dev/null)\"; " +
            "echo \"action-log:\"; " +
            "tail -n 8 $DATA/action.log 2>/dev/null"
    ).output.ifBlank { "自检没有输出（root 可能不可用）" }

    private val CR: Byte = 13
    private val LF: Byte = 10
}
