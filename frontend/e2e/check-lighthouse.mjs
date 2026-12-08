import { execFileSync } from "node:child_process";
import process from "node:process";

const targetUrl = process.env.LIGHTHOUSE_URL || "http://localhost:3000/login";

const raw = execFileSync(
  "npx",
  [
    "--yes",
    "lighthouse",
    targetUrl,
    "--only-categories=accessibility",
    "--output=json",
    "--quiet",
    '--chrome-flags=--headless --no-sandbox --disable-gpu',
  ],
  { encoding: "utf8", maxBuffer: 10 * 1024 * 1024 },
);

const report = JSON.parse(raw);
const score = Math.round((report.categories?.accessibility?.score ?? 0) * 100);
console.log(`Lighthouse accessibility score for ${targetUrl}: ${score}/100`);

if (score < 90) {
  console.error(`Accessibility score ${score} is below required threshold 90.`);
  process.exit(1);
}
