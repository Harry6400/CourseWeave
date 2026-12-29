import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

function cliZip() {
  const script = fileURLToPath(new URL('../cli/package_cli.py', import.meta.url))
  return execFileSync(process.platform === 'win32' ? 'python' : 'python3', ['-B', script])
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue(), {
    name: 'wenshu-cli',
    configureServer(server) {
      server.middlewares.use('/wenshu-cli.zip', (_req, res) => {
        res.setHeader('Content-Type', 'application/zip')
        res.end(cliZip())
      })
    },
    generateBundle() {
      this.emitFile({ type:'asset', fileName:'wenshu-cli.zip', source:cliZip() })
    },
  }],
  server: {
    host: '0.0.0.0',
    allowedHosts: ['smartcourse.nat200.top', '.natapp.cc', '.nat200.top'],
    proxy: {
      '/api': {
        target: process.env.COURSE_PROXY || 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/uploads': {
        target: process.env.COURSE_PROXY || 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
      '/ws': {
        target: process.env.COURSE_PROXY || 'http://127.0.0.1:8080',
        changeOrigin: true,
        ws: true,
      },
    },
  },
})
