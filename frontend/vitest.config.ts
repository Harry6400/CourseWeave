import { defineConfig } from 'vitest/config'
import { teacherAliases } from './vite.config'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => ({
  resolve: { alias: teacherAliases(mode), dedupe: ['vue'] },
  plugins: [vue()],
  test: {
    include: ['tests/**/*.test.ts', ...(mode === 'assessment' ? ['assessment/tests/**/*.test.ts'] : [])],
    environment: 'jsdom',
    globals: true,
    coverage: {
      provider: 'v8',
      reporter: ['text', 'html', 'json-summary'],
      include: [
        'src/api/**/*.ts',
        'src/teaching/api/**/*.ts',
        'src/stores/**/*.ts',
        'src/utils/**/*.ts',
        'src/router/**/*.ts',
      ],
    },
  },
}))
