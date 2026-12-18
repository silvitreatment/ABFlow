import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

const proxy = { '/admin': process.env.ABFLOW_ADMIN_API_TARGET ?? 'http://127.0.0.1:8080' };

export default defineConfig({
  plugins: [react()],
  optimizeDeps: { exclude: ['@electric-sql/pglite'] },
  worker: { format: 'es' },
  server: {
    proxy,
    fs: {
      allow: [
        fileURLToPath(new URL(".", import.meta.url)),
        fileURLToPath(new URL("../strategy-ci/example", import.meta.url)),
        fileURLToPath(new URL("../db/migrations", import.meta.url)),
      ],
    },
  },
  preview: { proxy },
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (/node_modules\/(?:@codemirror|@lezer|@uiw|codemirror)\//.test(id)) return "editor";
        },
      },
    },
  },
});
