import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // The SDK's default entry bundles an older XML parser. Build its published
  // source against the patched dependency instead of using that bundle.
  resolve: {
    alias: {
      'cos-js-sdk-v5': fileURLToPath(new URL('./node_modules/cos-js-sdk-v5/src/cos.js', import.meta.url)),
    },
  },
  server: {
    fs: { allow: [fileURLToPath(new URL('.', import.meta.url)), fileURLToPath(new URL('../desktop/transfer', import.meta.url)), fileURLToPath(new URL('../../../UI/GlesExpressive/library', import.meta.url))] },
    port: 3000,
    host: '127.0.0.1',
    cors: true
  }
})
