import { fileURLToPath } from 'node:url';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// Dev container (DEC-DEVENV, 17): the server listens on every interface of the container so the port published
// on 127.0.0.1 of the host reaches it; file watching polls when the bind mount does not deliver inotify events
// (Docker Desktop on macOS / Windows). The dev container sets CHOKIDAR_USEPOLLING=true; VITE_USE_POLLING is an alias.
const usePolling =
  process.env.CHOKIDAR_USEPOLLING === 'true' || process.env.VITE_USE_POLLING === 'true';

export default defineConfig({
  plugins: [react()],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  server: {
    host: true, // 0.0.0.0 inside the container; the host publishes only 127.0.0.1:5173
    port: 5173,
    strictPort: true,
    watch: usePolling ? { usePolling: true, interval: 300 } : undefined,
    proxy: {
      // Same-origin in dev and prod: relative URLs everywhere, no CORS configuration in Spring.
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: false,
        // UC-01 import is synchronous (13.6); a 20-file batch with OCR can take minutes.
        timeout: 600_000,
        proxyTimeout: 600_000,
      },
    },
  },
  preview: { host: true, port: 4173, strictPort: true, proxy: { '/api': 'http://localhost:8080' } },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    sourcemap: true,
    assetsDir: 'assets',
    target: 'baseline-widely-available',
    // fonts always ship as files: an inlined data: font is blocked by the CSP font-src 'self' (17.2)
    assetsInlineLimit: (file: string) => (/\.woff2?$/.test(file) ? false : undefined),
  },
});
