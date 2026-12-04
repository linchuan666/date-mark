#!/usr/bin/env bash
# 汇总 db_monitor.sh 生成的 CSV。
#
# 用法：
#   ./summarize_db_metrics.sh metrics/db_metrics_20261203_120000.csv
#
# 输出：
#   - 采样数、时间范围
#   - DB CPU 平均/峰值（us+sy）
#   - wa 平均/峰值
#   - Threads_running 平均/峰值、Threads_connected 峰值
#   - 锁等待增量、Com_insert 增量、网络字节增量
#   - mysqld 进程 CPU 平均/峰值、可用内存最小值

set -u

MODE="all"
if [ "${1:-}" = "--active" ]; then
  MODE="active"
  shift
fi

IN="${1:-}"
if [ -z "$IN" ] || [ ! -f "$IN" ]; then
  echo "usage: $0 [--active] <db_metrics.csv>"
  echo "  --active  只统计 com_insert 发生变化的任务窗口（推荐压测对比用）"
  exit 1
fi

SOURCE="$IN"
TMP=""
if [ "$MODE" = "active" ]; then
  RANGE=$(awk -F',' '
    NR > 1 {
      if ($12 != prev) {
        if (first == "") first = NR;
        last = NR;
      }
      prev = $12;
    }
    END {
      if (first == "") print "";
      else print first "," last;
    }' "$IN")

  if [ -z "$RANGE" ]; then
    echo "no active window: com_insert never changed in this CSV"
    exit 1
  fi

  FIRST="${RANGE%,*}"
  LAST="${RANGE#*,}"
  TMP=$(mktemp)
  trap 'rm -f "$TMP"' EXIT
  head -1 "$IN" > "$TMP"
  sed -n "${FIRST},${LAST}p" "$IN" >> "$TMP"
  SOURCE="$TMP"
  echo "active_window_lines=${FIRST}-${LAST}"
fi

awk -F',' '
NR==1 { next }
{
  n++;
  if (n == 1) first_ts = $1;
  last_ts = $1;

  if ($8 != "") { cpu_sum += $8; cpu_n++; if (cpu_max == "" || $8 > cpu_max) cpu_max = $8; }
  if ($6 != "") { wa_sum += $6; wa_n++; if (wa_max == "" || $6 > wa_max) wa_max = $6; }
  if ($9 != "") { tr_sum += $9; tr_n++; if (tr_max == "" || $9 > tr_max) tr_max = $9; }
  if ($10 != "" && (tc_max == "" || $10 > tc_max)) tc_max = $10;

  if ($11 != "") { if (lw_first == "") lw_first = $11; lw_last = $11; }
  if ($12 != "") { if (ci_first == "") ci_first = $12; ci_last = $12; }
  if ($13 != "") { if (br_first == "") br_first = $13; br_last = $13; }
  if ($14 != "") { if (bs_first == "") bs_first = $14; bs_last = $14; }

  if ($17 != "") { mc_sum += $17; mc_n++; if (mc_max == "" || $17 > mc_max) mc_max = $17; }
  if ($18 != "") { if (mem_min == "" || $18 < mem_min) mem_min = $18; }
}
END {
  printf "samples=%d\n", n;
  printf "time_start=%s\n", first_ts;
  printf "time_end=%s\n", last_ts;
  if (cpu_n) printf "db_cpu_avg_pct=%.2f\ndb_cpu_peak_pct=%.2f\n", cpu_sum/cpu_n, cpu_max;
  if (wa_n)  printf "wa_avg_pct=%.2f\nwa_peak_pct=%.2f\n", wa_sum/wa_n, wa_max;
  if (tr_n)  printf "threads_running_avg=%.2f\nthreads_running_peak=%.0f\n", tr_sum/tr_n, tr_max;
  if (tc_max != "") printf "threads_connected_peak=%.0f\n", tc_max;
  if (lw_first != "") printf "lock_waits_delta=%.0f\n", lw_last - lw_first;
  if (ci_first != "") printf "com_insert_delta=%.0f\n", ci_last - ci_first;
  if (br_first != "") printf "bytes_received_delta=%.0f\n", br_last - br_first;
  if (bs_first != "") printf "bytes_sent_delta=%.0f\n", bs_last - bs_first;
  if (mc_n) printf "mysqld_cpu_avg_pct=%.2f\nmysqld_cpu_peak_pct=%.2f\n", mc_sum/mc_n, mc_max;
  if (mem_min != "") printf "mem_available_min_mb=%.0f\n", mem_min;
}
' "$SOURCE"