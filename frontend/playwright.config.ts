import { defineConfig, devices } from "@playwright/test";

const liveStack = process.env.E2E_LIVE_STACK === "true";
const baseURL =
  process.env.PLAYWRIGHT_BASE_URL ||
  (liveStack ? "http://localhost:3000" : "http://localhost:4173");

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  retries: process.env.CI ? 1 : 0,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    baseURL,
    trace: "on-first-retry",
  },
  projects: [
    {
      name: "mobile-chromium",
      use: {
        ...devices["Pixel 7"],
        viewport: { width: 375, height: 812 },
      },
    },
  ],
  ...(liveStack
    ? {}
    : {
        webServer: {
          command: "npm run preview -- --host 127.0.0.1 --port 4173",
          port: 4173,
          reuseExistingServer: !process.env.CI,
        },
      }),
});

