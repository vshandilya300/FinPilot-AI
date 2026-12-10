import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { proxy: { '/api/auth': 'http://localhost:8080', '/api/ai': 'http://localhost:8082', '/api/wallet': 'http://localhost:8081', '/api/transfers': 'http://localhost:8081', '/api/v1': 'http://localhost:8081' } },
})
