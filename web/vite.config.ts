import { writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [
    react(),
    {
      // web.go embeds dist/, which must exist before the first build (for
      // `go vet` and the Go tests); a committed dist/.gitkeep guarantees it.
      name: 'keep-dist-placeholder',
      closeBundle() {
        writeFileSync('dist/.gitkeep', '');
      },
    },
  ],
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    // index.html is the landing page at / (ja/index.html for browsers that prefer
    // Japanese); app/index.html the app at /app/.
    rollupOptions: {
      input: {
        landing: resolve(import.meta.dirname, 'index.html'),
        landingJa: resolve(import.meta.dirname, 'ja/index.html'),
        app: resolve(import.meta.dirname, 'app/index.html'),
      },
    },
  },
  // `npm run dev` forwards the API to a server on :8080.
  server: {
    proxy: Object.fromEntries(['/api', '/mcp', '/oauth', '/.well-known'].map((p) => [p, 'http://localhost:8080'])),
  },
});
