#!/system/bin/sh
# xdovosu 卸载执行器
#
# 单独成文件而不是塞进一行命令：卸载会杀掉管理器自己，注释、日志、退出码
# 都需要在「进程已经没了」之后还能落到磁盘上，方便事后排查。

DATA=/data/adb/xdovosu-hide
PKG_FILE=$DATA/package
LOG=/data/media/0/Download/xdovosu-hide.log

log() { echo "$(date '+%F %T' 2>/dev/null || echo uptime=$(cut -d' ' -f1 /proc/uptime 2>/dev/null)) $*" >>"$LOG" 2>/dev/null; }

PKG=$(cat "$PKG_FILE" 2>/dev/null)
if [ -z "$PKG" ]; then
  log "卸载中止：$PKG_FILE 为空"
  exit 1
fi

mkdir -p /data/media/0/Download 2>/dev/null
log "------ 隐身开始 pkg=$PKG ------"
log "备份: $(ls -l "$DATA/xdovosu.apk" 2>/dev/null | tr -s ' ')"
log "触发名字: [$(cat "$DATA/trigger_name" 2>/dev/null)]"

sleep 2
log "执行 pm uninstall -k --user 0 $PKG"
pm uninstall -k --user 0 "$PKG" >>"$LOG" 2>&1
RC=$?
log "pm 退出码=$RC"

sleep 5
AFTER=$(pm path "$PKG" 2>&1)
log "卸载后 pm path -> $AFTER"
case "$AFTER" in
  *package:*) log "结论：仍然装着（卸载失败，管理器应该还在）" ;;
  *) log "结论：已卸载（管理器应该从系统里消失了）" ;;
esac

# 守候进程如果没在跑，这里补拉一次
if ! pgrep -f "$DATA/watch.sh" >/dev/null 2>&1; then
  log "守候进程不在，重新拉起"
  ( setsid sh "$DATA/watch.sh" </dev/null >>"$DATA/watch.log" 2>&1 & )
else
  log "守候进程在跑"
fi
