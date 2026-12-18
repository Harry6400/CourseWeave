import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const target = process.env.COURSEWEAVE_BACKEND || 'http://127.0.0.1:8080'
export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    proxy: { '/api': target, '/uploads': target },
  },
})
