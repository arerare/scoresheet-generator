import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    // The Ktor backend; run it with ./gradlew :backend:run -PskipFrontend
    proxy: { "/api": "http://localhost:8080" },
  },
});
