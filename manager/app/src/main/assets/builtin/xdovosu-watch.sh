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
PKG_FILE=$DATA/package
LOG=$DATA/watch.log
MAX_LOG=262144

log() { echo "$(date '+%F %T' 2>/dev/null || echo uptime=$(cut -d' ' -f1 /proc/uptime 2>/dev/null)) $*" >>"$LOG" 2>/dev/null; }

[ -f "$APK" ] || exit 0
NAME=$(cat "$NAME_FILE" 2>/dev/null)
PKG=$(cat "$PKG_FILE" 2>/dev/null)
[ -n "$NAME" ] || exit 0
[ -n "$PKG" ] || exit 0

# 单实例：pid 文件里的进程必须真的是本脚本
PIDFILE=$DATA/watch.pid
if [ -f "$PIDFILE" ]; then
  OLD=$(cat "$PIDFILE" 2>/dev/null)
  if [ -n "$OLD" ] && [ -r "/proc/$OLD/cmdline" ] && tr '\0' ' ' <"/proc/$OLD/cmdline" 2>/dev/null | grep -q "xdovosu-watch"; then
    exit 0
  fi
fi
echo $$ >"$PIDFILE"

log "守候启动 pid=$$ trigger=[$NAME] pkg=$PKG"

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

  HIT=$(content query --uri content://com.android.contacts/data --projection display_name 2>/dev/null | grep -F "display_name=$NAME" | head -n 1)
  if [ -n "$HIT" ]; then
    log "命中联系人：$HIT"
    if pm install -r -d "$APK" >>"$LOG" 2>&1; then
      log "安装成功，拉起管理器"
      am start -n "$PKG/com.sukisu.nova.ui.MainActivity" >>"$LOG" 2>&1
      rm -f "$PIDFILE"
      exit 0
    fi
    log "安装失败，10 秒后重试"
    sleep 10
  fi

  HEARTBEAT=$((HEARTBEAT + 1))
  if [ $((HEARTBEAT % 240)) -eq 0 ]; then log "心跳 pid=$$"; fi

  if [ -f "$LOG" ] && [ "$(stat -c %s "$LOG" 2>/dev/null || echo 0)" -gt $MAX_LOG ]; then
    tail -c 65536 "$LOG" >"$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"
  fi

  sleep 5
done
