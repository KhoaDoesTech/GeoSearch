import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

export default defineConfig(({ mode }) => {
  // The server, for both `npm run dev` and `npm run preview`. start.ps1 and start.sh set GEOSEARCH_BACKEND_URL when it
  // runs on another port. See .env.example.
  const backend = loadEnv(mode, '.', 'GEOSEARCH_').GEOSEARCH_BACKEND_URL || 'http://localhost:8080'
  // Keeps the host of the page, so that the server sees its requests as coming from the same origin.
  const target = { target: backend, changeOrigin: false }
  const proxy = { '/api': target, '/scalar': target, '/openapi': target }

  return {
    plugins: [react()],
    // Another port: npm run dev -- --port 5174
    server: { port: 5173, proxy },
    preview: { proxy },
  }
})
