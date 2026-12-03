#!/usr/bin/env bash
# DataMask DB-side metrics collector.
#
# 在【云数据库服务器】上运行，每秒采样一次，输出 CSV。
#
# 用法：
#   chmod +x db_monitor.sh
#   MYSQL_CNF=~/.my.cnf ./db_monitor.sh 300
#   OUT_DIR=/var/log/datamask ./db_monitor.sh 300
#   DOCKER_CONTAINER=mysql ./db_monitor.sh 300
#
# 依赖：
#   - vmstat（procps）
#   - mysql 客户端
#   - pidstat（sysstat，可选；没有则 mysqld_cpu_pct 为空）
#
# 输出列：
#   timestamp,epoch_ms,cpu_us,cpu_sy,cpu_id,cpu_wa,cpu_st,cpu_busy_pct,
#   threads_running,threads_connected,lock_waits,com_insert,
#   bytes_received,bytes_sent,innodb_data_writes,innodb_os_log_written,
#   mysqld_cpu_pct,mem_available_mb

set -u

DURATION="${1:-300}"
OUT_DIR="${OUT_DIR:-./metrics}"
mkdir -p "$OUT_DIR"
OUT="$OUT_DIR/db_metrics_$(date +%Y%m%d_%H%M%S).csv"

MYSQL_BIN="${MYSQL_BIN:-mysql}"
MYSQL_ARGS=()
if [ -n "${MYSQL_CNF:-}" ]; then
  MYSQL_ARGS+=(--defaults-extra-file="$MYSQL_CNF")
fi

MYSQL_PID="$(pgrep -x mysqld 2>/dev/null | head -1 || true)"
if [ -z "$MYSQL_PID" ]; then
  MYSQL_PID="$(pgrep -x mariadbd 2>/dev/null | head -1 || true)"
fi

HAVE_PIDSTAT=0
command -v pidstat >/dev/null 2>&1 && HAVE_PIDSTAT=1

echo "timestamp,epoch_ms,cpu_us,cpu_sy,cpu_id,cpu_wa,cpu_st,cpu_busy_pct,threads_running,threads_connected,lock_waits,com_insert,bytes_received,bytes_sent,innodb_data_writes,innodb_os_log_written,mysqld_cpu_pct,mem_available_mb" > "$OUT"

cleanup() {
  echo ""
  echo "DB metrics saved to: $OUT"
  exit 0
}
trap cleanup INT TERM

echo "Collecting DB metrics for ${DURATION}s -> $OUT"
echo "MYSQL_BIN=$MYSQL_BIN MYSQL_PID=${MYSQL_PID:-unknown}"
[ -n "${DOCKER_CONTAINER:-}" ] && echo "DOCKER_CONTAINER=$DOCKER_CONTAINER"

START=$(date +%s)
while :; do
  now=$(date +%s)
  if [ "$DURATION" -gt 0 ] && [ $((now - START)) -ge "$DURATION" ]; then
    break
  fi

  ts=$(date '+%Y-%m-%d %H:%M:%S')
  epoch_ms=$(date +%s%3N)

  # CPU: us sy id wa st（取 vmstat 第二次采样，避免开机平均值）
  cpu=$(vmstat 1 2 2>/dev/null | tail -1 | awk '{print $13","$14","$15","$16","$17}')
  [ -z "$cpu" ] && cpu=",,,,"

  IFS=, read -r us sy id wa st <<< "$cpu"
  busy=""
  if [ -n "$us" ] && [ -n "$sy" ]; then
    busy=$(awk -v u="$us" -v s="$sy" 'BEGIN{printf "%.2f", u+s}')
  fi

  # MySQL 状态
  tr=""; tc=""; lw=""; ci=""; br=""; bs=""; idw=""; olw=""
  if command -v "$MYSQL_BIN" >/dev/null 2>&1; then
    status=$("$MYSQL_BIN" "${MYSQL_ARGS[@]}" -N -B -e "SHOW GLOBAL STATUS" 2>/dev/null \
      | awk -F'\t' '$1=="Threads_running" || $1=="Threads_connected" || $1=="Innodb_row_lock_waits" || $1=="Com_insert" || $1=="Bytes_received" || $1=="Bytes_sent" || $1=="Innodb_data_writes" || $1=="Innodb_os_log_written"' \
      || true)
    while IFS=$'\t' read -r k v; do
      case "$k" in
        Threads_running) tr="$v" ;;
        Threads_connected) tc="$v" ;;
        Innodb_row_lock_waits) lw="$v" ;;
        Com_insert) ci="$v" ;;
        Bytes_received) br="$v" ;;
        Bytes_sent) bs="$v" ;;
        Innodb_data_writes) idw="$v" ;;
        Innodb_os_log_written) olw="$v" ;;
      esac
    done <<< "$status"
  fi

  # mysqld 进程 CPU（可选）
  mysqld_cpu=""
  if [ -n "${DOCKER_CONTAINER:-}" ] && command -v docker >/dev/null 2>&1; then
    mysqld_cpu=$(docker stats --no-stream --format '{{.CPUPerc}}' "$DOCKER_CONTAINER" 2>/dev/null | tr -d '%')
  elif [ "$HAVE_PIDSTAT" -eq 1 ] && [ -n "$MYSQL_PID" ]; then
    mysqld_cpu=$(pidstat -p "$MYSQL_PID" 1 1 2>/dev/null | awk -v pid="$MYSQL_PID" '$3==pid {print $8}' | tail -1)
  fi

  mem_avail=$(free -m 2>/dev/null | awk '/^Mem:/{print $7}')

  echo "$ts,$epoch_ms,$us,$sy,$id,$wa,$st,$busy,$tr,$tc,$lw,$ci,$br,$bs,$idw,$olw,$mysqld_cpu,$mem_avail" >> "$OUT"
done

cleanup