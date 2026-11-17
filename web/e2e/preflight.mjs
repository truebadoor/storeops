// Preflight e2e-smoke (issue #196): сборка chromium под пин playwright-core должна
// быть в кеше ДО подъёма стенда — иначе стенд поднимается впустую (~2–3 мин), а
// браузер падает сырой ошибкой Playwright. Грабля дрейфа кеша (#184): пин
// playwright-core 1.56.1 = chromium-1194, кеш уплыл на 1243. Запускается из
// scripts/e2e-smoke.sh до stand.sh up --fresh; вручную: node web/e2e/preflight.mjs.
import fs from 'node:fs';
import { chromium } from 'playwright-core';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { version } = require('playwright-core/package.json');

// Тот же расчёт пути, что делает launch({ channel: 'chromium' }) — путь из реестра
// сборок пина (env PLAYWRIGHT_BROWSERS_PATH и платформенный лейаут учитываются).
const executablePath = chromium.executablePath({ channel: 'chromium', headless: true });

if (fs.existsSync(executablePath)) {
  console.log(
    `e2e preflight: chromium под пин playwright-core@${version} — ok (${executablePath})`,
  );
} else {
  console.error('e2e preflight FAIL: сборка chromium под пин playwright-core отсутствует в кеше.');
  console.error(`  ожидается: ${executablePath}`);
  console.error(
    `  playwright-core@${version} (web/package.json) пинает эту сборку, а кеш ms-playwright дрейфовал (грабля #184).`,
  );
  console.error(`  исправление: cd web && npx playwright@${version} install chromium`);
  process.exit(1);
}
