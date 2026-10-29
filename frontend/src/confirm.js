import { reactive } from 'vue'

export const confirmState = reactive({
  open: false,
  title: '',
  msg: '',        // 已转义的可信 HTML（由调用方用 esc() 拼装）
  danger: false,
  onOk: null
})

export function confirmDialog(title, msg, onOk, danger = false) {
  confirmState.title = title
  confirmState.msg = msg
  confirmState.danger = danger
  confirmState.onOk = onOk
  confirmState.open = true
}
