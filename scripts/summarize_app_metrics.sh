#!/usr/bin/env bash
# 汇总后端日志中的 [METRICS] 行。
#
# 用法：
#   ./summarize_app_metrics.sh
#   ./summarize_app_metrics.sh /path/to/datamask.log
#   ./summarize_app_metrics.sh /path/to/datamask.log <taskId>
#
# 默认日志路径：$HOME/datamask-logs/datamask.log
# Windows Git Bash 下 $HOME 通常是 /c/Users/<用户名>。

set -u
LOG="${1:-$HOME/datamask-logs/datamask.log}"
TASK="${2:-}"

if [ ! -f "$LOG" ]; then
  echo "log not found: $LOG"
  exit 1
fi

filter_task() {
  if [ -n "$TASK" ]; then
    grep -F "task=$TASK"
  else
    cat
  fi
}

echo "===== target_summary ====="
echo -e "task\tparallelism\trows\telapsed_ms\trows_per_sec\tread_ms\tmask_ms\tread_mask_ms\tinsert_ms\tcommit_ms\tbatches\tbatch_size"
grep -o '\[METRICS\].*' "$LOG" \
  | tr -d '\r' \
  | grep 'type=target_summary' \
  | filter_task \
  | awk '{
      delete kv;
      for (i = 1; i <= NF; i++) {
        split($i, a, "=");
        if (length(a) == 2) kv[a[1]] = a[2];
      }
      printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n",
        kv["task"], kv["parallelism"], kv["rows"], kv["elapsed_ms"], kv["rows_per_sec"],
        kv["read_ms"], kv["mask_ms"], kv["read_mask_ms"], kv["insert_ms"], kv["commit_ms"],
        kv["batches"], kv["batch_size"];
    }'

echo ""
echo "===== target_worker ====="
echo -e "task\tworker\trange_lo\trange_hi\trows\tbatches\tread_ms\tmask_ms\tinsert_ms\tcommit_ms\ttotal_ms"
grep -o '\[METRICS\].*' "$LOG" \
  | tr -d '\r' \
  | grep 'type=target_worker ' \
  | filter_task \
  | awk '{
      delete kv;
      for (i = 1; i <= NF; i++) {
        split($i, a, "=");
        if (length(a) == 2) kv[a[1]] = a[2];
      }
      printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n",
        kv["task"], kv["worker"], kv["range_lo"], kv["range_hi"], kv["rows"], kv["batches"],
        kv["read_ms"], kv["mask_ms"], kv["insert_ms"], kv["commit_ms"], kv["total_ms"];
    }'

echo ""
echo "===== target_worker_error ====="
grep -o '\[METRICS\].*' "$LOG" \
  | tr -d '\r' \
  | grep 'type=target_worker_error' \
  | filter_task || true

echo ""
echo "===== index_plan ====="
grep -o '\[METRICS\].*' "$LOG" \
  | tr -d '\r' \
  | grep 'type=index_plan' \
  | filter_task || true

echo ""
echo "===== index_rebuild ====="
grep -o '\[METRICS\].*' "$LOG" \
  | tr -d '\r' \
  | grep 'type=index_rebuild' \
  | filter_task || true