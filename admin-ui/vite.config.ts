import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";

const target = process.env.ABFLOW_ADMIN_API_TARGET ?? 'http://127.0.0.1:8080';
const proxy = { '/admin': target, '/v2': target, '/health': target };

function apiDocs(): Plugin {
  const assets = [
    ['openapi-spec.yaml', '../openapi-spec.yaml', 'application/yaml'],
    ['swagger/swagger-ui.css', './node_modules/swagger-ui-dist/swagger-ui.css', 'text/css'],
    ['swagger/swagger-ui-bundle.js', './node_modules/swagger-ui-dist/swagger-ui-bundle.js', 'text/javascript'],
  ];
  return {
    name: 'abflow-api-docs',
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const path = req.url?.split('?')[0];
        if (path === '/swagger' || path === '/swagger/') req.url = '/swagger/index.html';
        const asset = assets.find(([name]) => path === '/' + name);
        if (!asset) return next();
        res.setHeader('Content-Type', asset[2]);
        res.end(readFileSync(new URL(asset[1], import.meta.url)));
      });
    },
    generateBundle() {
      for (const [fileName, source] of assets) {
        this.emitFile({ type: 'asset', fileName, source: readFileSync(new URL(source, import.meta.url)) });
      }
    },
  };
}

export default defineConfig({
  plugins: [react(), apiDocs()],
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
