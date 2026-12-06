#!/system/bin/sh
# xdovosu 恢复守候进程
#
# 管理器被「隐身」卸载之后，机器上没有任何 App 能接收按键或暗码，
# 但这个脚本是 root 守护进程：开机由 /data/adb/service.d 拉起，
# 只需要读联系人库——root 查 ContentProvider 不受运行时权限限制。
#
# 命中「触发联系人」后：静默安装 /data/adb/xdovosu-hide/xdovosu.apk 并拉起管理器。
# 安装用 -r -d，配合卸载时的 pm uninstall -k，应用数据/卡密原样保留。

DATA=/data/adb/xdovosu-hide
APK=$DATA/xdovosu.apk
NAME_FILE=$DATA/trigger_name
MODE_FILE=$DATA/trigger_mode
PKG_FILE=$DATA/package
LOG=$DATA/watch.log
ULOG=/data/media/0/Download/xdovosu-hide.log
PIDFILE=$DATA/watch.pid
MAX_LOG=262144

log() {
  TS=$(date '+%F %T' 2>/dev/null || echo "uptime=$(cut -d' ' -f1 /proc/uptime 2>/dev/null)")
  echo "$TS $*" >>"$LOG" 2>/dev/null
  echo "$TS [守候] $*" >>"$ULOG" 2>/dev/null
}

# 刚装完包时 PackageManager 可能还没就绪，直接 am start 会 "unable to resolve"。
# 三种方式轮着试，最多约 16 秒。
launch_manager() {
  n=0
  while [ $n -lt 8 ]; do
    O=$(am start -n "$PKG/com.sukisu.nova.ui.MainActivity" 2>&1)
    case "$O" in
      *"Starting:"*) log "拉起成功（am start）"; return 0 ;;
    esac

    M=$(monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 2>&1)
    case "$M" in
      *"Events injected: 1"*) log "拉起成功（monkey）"; return 0 ;;
    esac

    P=$(am start --user 0 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p "$PKG" 2>&1)
    case "$P" in
      *"Starting:"*) log "拉起成功（MAIN/LAUNCHER）"; return 0 ;;
    esac

    n=$((n + 1))
    log "拉起尝试#$n 未成功：$(printf '%s' "$O" | tr '\n' '|' | cut -c1-160)"
    sleep 2
  done
  log "拉起最终失败（管理器已装好，请手动打开一次）"
  return 1
}

[ -f "$APK" ] || { log "退出：找不到恢复包 $APK"; exit 0; }
NAME=$(cat "$NAME_FILE" 2>/dev/null)
PKG=$(cat "$PKG_FILE" 2>/dev/null)
[ -n "$NAME" ] || { log "退出：触发名字为空"; exit 0; }
[ -n "$PKG" ] || { log "退出：包名为空"; exit 0; }

# 单实例：pid 文件里的进程必须真的是本脚本
if [ -f "$PIDFILE" ]; then
  OLD=$(cat "$PIDFILE" 2>/dev/null)
  if [ -n "$OLD" ] && [ -r "/proc/$OLD/cmdline" ] && tr '\0' ' ' <"/proc/$OLD/cmdline" 2>/dev/null | grep -q "watch.sh"; then
    exit 0
  fi
fi
echo $$ >"$PIDFILE"

mkdir -p /data/media/0/Download 2>/dev/null
log "守候启动 pid=$$ trigger=[$NAME] pkg=$PKG"

# Android 卸载 App 时会按 cgroup 杀掉整个进程组，凡是从管理器 su 会话里起来的进程都会陪葬。
# 这里尽力把自己挪到独立 cgroup；成功的话卸载后守候能活下来，不用重启。
for cg in /sys/fs/cgroup/xdovosu /sys/fs/cgroup/apps/xdovosu /dev/cgroup/xdovosu; do
  if mkdir -p "$cg" 2>/dev/null; then
    if echo $$ >"$cg/cgroup.procs" 2>/dev/null; then
      log "已脱离应用进程组（$cg）"
      break
    fi
  fi
done
case "$(cat /proc/$$/cgroup 2>/dev/null)" in
  *uid_*) log "警告：仍在应用 cgroup 内，需重启一次由开机钩子接管" ;;
  *) log "cgroup 检查通过" ;;
esac

if command -v content >/dev/null 2>&1; then
  log "content 命令可用"
else
  log "警告：系统没有 content 命令，联系人检测不可能成功"
fi

# 先等管理器真的被卸载（最多 120 秒）；如果没卸载就退出，不空转
i=0
while [ $i -lt 120 ]; do
  pm path "$PKG" >/dev/null 2>&1 || break
  sleep 1
  i=$((i + 1))
done
if pm path "$PKG" >/dev/null 2>&1; then
  log "管理器没有被卸载，守候退出"
  rm -f "$PIDFILE"
  exit 0
fi
log "管理器已卸载，开始监听联系人"

HEARTBEAT=0
while :; do
  if pm path "$PKG" >/dev/null 2>&1; then
    log "管理器已安装，守候退出"
    rm -f "$PIDFILE"
    exit 0
  fi

  MODE=$(cat "$MODE_FILE" 2>/dev/null)
  RAW=""
  COUNT=0
  HIT=""

  if [ "$MODE" = "file" ]; then
    # 模板模式：不碰联系人，只看标记文件
    if [ -f /data/media/0/xdovo.restore ]; then
      HIT="marker:/data/media/0/xdovo.restore"
    elif [ -f /data/media/0/Download/xdovo.restore ]; then
      HIT="marker:/data/media/0/Download/xdovo.restore"
    fi
  else
    RAW=$(content query --uri content://com.android.contacts/data --projection display_name 2>>"$LOG")
    COUNT=$(printf '%s\n' "$RAW" | grep -c "display_name=")
    HIT=$(printf '%s\n' "$RAW" | grep -F "display_name=$NAME" | head -n 1)
  fi

  if [ -n "$HIT" ]; then
    log "命中联系人：$HIT"
    # /data/adb 是 0700 root，安装器（installd）读不到里面的 APK（pm install 会以
    # 退出码 2 失败）。必须先拷到 /data/local/tmp 这种安装器能读的地方，再 chmod/chown。
    TMP=/data/local/tmp/xdovosu_restore.apk
    cp -f "$APK" "$TMP" 2>>"$LOG"
    chmod 0644 "$TMP" 2>/dev/null
    chown shell:shell "$TMP" 2>/dev/null
    log "已拷贝到 $TMP（$(stat -c%s "$TMP" 2>/dev/null) 字节）"

    OUT=$(pm install -r -d "$TMP" 2>&1)
    IRC=$?
    log "pm install 退出码=$IRC 输出=$(printf '%s' "$OUT" | tr '\n' '|' | cut -c1-400)"

    if [ "$IRC" -eq 0 ]; then
      log "安装成功，拉起管理器"
      rm -f "$TMP"
      rm -f /data/media/0/xdovo.restore /data/media/0/Download/xdovo.restore 2>/dev/null
      launch_manager
      rm -f "$PIDFILE"
      exit 0
    fi

    # 兜底：换 cmd package 再试一次（部分 ROM 上 pm install 的封装会失败）
    OUT2=$(cmd package install -r -d "$TMP" 2>&1)
    IRC2=$?
    log "cmd package install 退出码=$IRC2 输出=$(printf '%s' "$OUT2" | tr '\n' '|' | cut -c1-400)"
    if [ "$IRC2" -eq 0 ]; then
      log "安装成功（cmd package），拉起管理器"
      rm -f "$TMP"
      rm -f /data/media/0/xdovo.restore /data/media/0/Download/xdovo.restore 2>/dev/null
      launch_manager
      rm -f "$PIDFILE"
      exit 0
    fi

    log "安装失败，10 秒后重试"
    sleep 10
  fi

  HEARTBEAT=$((HEARTBEAT + 1))
  # 前几次每次都记一行，方便确认联系人到底能不能查到
  if [ $HEARTBEAT -le 3 ] || [ $((HEARTBEAT % 240)) -eq 0 ]; then
    log "轮询#$HEARTBEAT 联系人条目=$COUNT 要找=[$NAME]"
  fi

  if [ -f "$LOG" ] && [ "$(stat -c %s "$LOG" 2>/dev/null || echo 0)" -gt $MAX_LOG ]; then
    tail -c 65536 "$LOG" >"$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"
  fi

  sleep 5
done
