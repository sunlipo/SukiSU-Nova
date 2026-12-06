#!/system/bin/sh
# xdovosu 开机钩子（由 ksud 在 late_start service 阶段以 root 执行）
#
# 为什么卸载要放到这里：
#   Android 卸载 App 时会按 cgroup 杀整个进程组，凡是从管理器 su 会话里起来的进程
#   （守候、卸载脚本）都会陪葬。从 init 这里执行卸载，紧接着拉起的守候进程就不在
#   被杀的组里，能活下来 —— 于是不需要「卸载完再手动重启一次」。

D=/data/adb/xdovosu-hide
LOG=/data/media/0/Download/xdovosu-hide.log

[ -f "$D/watch.sh" ] || exit 0
mkdir -p /data/media/0/Download 2>/dev/null

log() { echo "$(date '+%F %T' 2>/dev/null || echo uptime=$(cut -d' ' -f1 /proc/uptime 2>/dev/null)) $*" >>"$LOG" 2>/dev/null; }

log "[开机] 钩子执行"

if [ -f "$D/armed" ]; then
  PKG=$(cat "$D/package" 2>/dev/null)
  rm -f "$D/armed"
  if [ -n "$PKG" ]; then
    log "[开机] armed，执行卸载 $PKG"
    sleep 3
    pm uninstall -k --user 0 "$PKG" >>"$LOG" 2>&1
    log "[开机] 卸载退出码=$? 现在 pm path=$(pm path "$PKG" 2>&1)"
  else
    log "[开机] armed 但包名为空，跳过卸载"
  fi
fi

if pm path "$(cat "$D/package" 2>/dev/null)" >/dev/null 2>&1; then
  log "[开机] 管理器还在，守候不需要启动"
  exit 0
fi

log "[开机] 启动守候"
( setsid sh "$D/watch.sh" </dev/null >>"$D/watch.log" 2>&1 & )
