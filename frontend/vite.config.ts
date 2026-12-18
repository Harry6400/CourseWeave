import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export function teacherAliases(mode: string) {
  const entry = mode === 'assessment' ? './assessment/routes.ts' : './src/router/assessment.disabled.ts'
  return { '@assessment-routes': fileURLToPath(new URL(entry, import.meta.url)) }
}

export default defineConfig(({ mode }) => {
  const assessment = mode === 'assessment'
  const target = process.env.COURSEWEAVE_BACKEND || (assessment ? 'http://127.0.0.1:8081' : 'http://127.0.0.1:8080')
  return {
    plugins: [vue()],
    resolve: { alias: teacherAliases(mode), dedupe: ['vue'] },
    build: { outDir: assessment ? 'dist-assessment' : 'dist' },
    server: {
      host: '127.0.0.1',
      proxy: {
        '/api': target, '/uploads': target,
        ...(assessment ? { '/ws/qa': { target, ws: true } } : {}),
      },
    },
  }
})
