import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    // While developing, the browser talks to Vite (5173). Vite forwards every /api/... request to
    // the Spring Boot server (8080). Because the browser only ever sees ONE origin, there are no
    // CORS problems, and api/client.ts can simply call "/api/...".
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
  // `npm test` (Vitest): runs src/**/*.test.ts(x) in a simulated browser (jsdom).
  test: {
    environment: "jsdom",
    setupFiles: ["./src/test/setup.ts"],
    css: false,
  },
});
