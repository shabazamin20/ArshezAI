import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],

  resolve: {
    // "@" maps to the "src" folder — lets you write import "@/components/Foo"
    // instead of long relative paths like "../../components/Foo"
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },

  build: {
    // Output directly into Spring Boot's static resource folder.
    // When you run "mvn package", the frontend-maven-plugin runs "npm run build"
    // which writes files here, and Spring Boot serves them at the root URL.
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },

  server: {
    // During local development (npm run dev), proxy API calls to the Spring Boot server.
    // This avoids CORS issues and means you don't need to change any API URLs.
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
