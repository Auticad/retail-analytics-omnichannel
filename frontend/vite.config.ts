import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [react()],
  // Sviluppo e JAR unico: l'app React vive sotto /app/ (Thymeleaf resta su /).
  // Demo su GitHub Pages: https://<utente>.github.io/<repository>/
  base: mode === 'demo' ? (process.env.DEMO_BASE ?? '/retail-analytics/') : '/app/',
  server: {
    proxy: {
      // le chiamate a /api vanno a Spring Boot (retail-analytics usa la porta 8081)
      '/api': 'http://localhost:8081',
      // fase 7: login e logout sono pagine di Spring; il cookie di sessione vale per localhost su ogni porta
      '/login': 'http://localhost:8081',
      '/logout': 'http://localhost:8081',
      '/css': 'http://localhost:8081',
      // restyling con Tabler: il CSS della pagina di login di Spring arriva dal webjar
      '/webjars': 'http://localhost:8081',
    },
  },
}))
