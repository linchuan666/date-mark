// 按钮级权限指令：v-permission="'datasource:add'"
// 若当前用户没有该权限串，则直接从 DOM 中移除该元素（按钮不可见）。
import { hasPerm } from '../store'

export default {
  mounted(el, binding) {
    if (!hasPerm(binding.value)) {
      el.parentNode && el.parentNode.removeChild(el)
    }
  }
}
