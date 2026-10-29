import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发期把 /api 代理到后端，避免跨域，也无需在前端硬编码后端地址。
// 注意：该代理仅在 `npm run dev` 下生效；生产部署到公网时需另配 nginx 反向代理把 /api 转发到后端。
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8081',
        changeOrigin: true
      }
    }
  }
})
