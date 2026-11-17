// e2e-smoke: браузерная дымовая проверка кабинета (issue #161).
//
// Запускать только через `bash scripts/e2e-smoke.sh` (поднимает чистый стенд) или
// вручную: `STOREOPS_WEB_URL=http://127.0.0.1:8081 npm run e2e`.
//
// Почему channel: 'chromium': отдельный бинарь headless_shell сегфолтится на ядре
// WSL2 5.10 (исследование — docs/e2e-chromium.md). Полный Chromium (новый headless)
// работает; dbus-строки в stderr безвредны.
//
// Набор намеренно минимальный: логин, меню, 9 справочников, отсутствие ошибок
// консоли, скриншоты. Мутации и негативные ветки — в jsdom-регрессе (#159).
import { chromium } from 'playwright-core';
import { mkdir } from 'node:fs/promises';
import { resolve } from 'node:path';

const WEB_URL = process.env.STOREOPS_WEB_URL ?? 'http://127.0.0.1:8081';
const USERNAME = process.env.STOREOPS_USER ?? 'admin';
const PASSWORD = process.env.STOREOPS_PASSWORD ?? 'Demo1234!';
const ARTIFACTS = resolve(process.env.STOREOPS_ARTIFACTS ?? 'artifacts/e2e');

/** Страницы справочников: пункт меню → ожидаемые строки (по живому сиду V200). */
const PAGES = [
  { slug: 'networks', menu: 'Сети', expect: ['NET-ALPHA', 'NET-BETA', 'NET-GAMMA'] },
  { slug: 'service-zones', menu: 'Зоны обслуживания', expect: ['Север'] },
  { slug: 'stores', menu: 'Магазины', expect: ['ALFA-001'] },
  { slug: 'equipment', menu: 'Оборудование', expect: ['ALFA-001-RF-01'] },
  { slug: 'sensors', menu: 'Датчики', expect: ['ALFA-001-RF-01-T1'] },
  { slug: 'contractors', menu: 'Подрядчики', expect: ['ООО «СервисПро»'] },
  { slug: 'contracts', menu: 'Договоры', expect: ['AL-2026/001'] },
  { slug: 'sla-policies', menu: 'SLA-политики', expect: ['SLA-CRITICAL'] },
  { slug: 'pm-plans', menu: 'Планы ППР', expect: ['Ежемесячное ППР холодильного оборудования'] },
];

async function main() {
  await mkdir(ARTIFACTS, { recursive: true });

  const browser = await chromium.launch({
    channel: 'chromium',
    headless: true,
    args: ['--no-sandbox', '--disable-dev-shm-usage'],
  });
  const context = await browser.newContext({
    viewport: { width: 1440, height: 1000 },
    locale: 'ru-RU',
  });
  const page = await context.newPage();
  page.setDefaultTimeout(15_000);

  const consoleErrors = [];
  page.on('pageerror', (error) => consoleErrors.push(String(error)));
  page.on('console', (msg) => {
    if (msg.type() === 'error' && !msg.text().includes('favicon')) {
      consoleErrors.push(msg.text());
    }
  });

  try {
    await page.goto(WEB_URL, { waitUntil: 'domcontentloaded' });
    await page.fill('input[autocomplete="username"]', USERNAME);
    await page.fill('input[autocomplete="current-password"]', PASSWORD);
    await page.click('button:has-text("Войти")');
    await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 20_000 });
    await page.waitForSelector('.ant-layout-sider');
    await page.waitForFunction(
      (name) => document.body.textContent?.includes(name) ?? false,
      'Системный администратор',
    );
    await page.screenshot({ path: resolve(ARTIFACTS, '00-dispatcher.png'), fullPage: true });

    const results = [];
    for (const [index, spec] of PAGES.entries()) {
      await page.getByRole('menuitem', { name: spec.menu, exact: true }).click();
      await page.waitForURL(`**/dispatcher/${spec.slug}`);
      // Ждём не «любую строку» (можно поймать таблицу предыдущей страницы), а ожидаемый контент.
      await page.waitForFunction(
        (needles) => {
          // Смотрим только таблицу: меню и заголовок содержат те же слова («ППР», «Сети»).
          const text = document.querySelector('.ant-table-tbody')?.textContent ?? '';
          return text.length > 0 && needles.every((needle) => text.includes(needle));
        },
        spec.expect,
        { timeout: 20_000 },
      );
      const rows = await page.$$eval('.ant-table-tbody tr', (trs) =>
        trs.map((tr) =>
          Array.from(tr.querySelectorAll('td')).map((td) => (td.textContent ?? '').trim()),
        ),
      );
      const nonEmpty = rows.filter((cells) => cells.length > 0);
      if (nonEmpty.length === 0) throw new Error(`${spec.menu}: таблица пуста`);
      await page.screenshot({
        path: resolve(ARTIFACTS, `${String(index + 1).padStart(2, '0')}-${spec.slug}.png`),
        fullPage: true,
      });
      results.push(`${spec.menu}: ${nonEmpty.length} строк — ok`);
    }

    if (consoleErrors.length > 0) {
      throw new Error(`ошибки консоли: ${consoleErrors.slice(0, 3).join(' | ')}`);
    }

    console.log(results.join('\n'));
    console.log(`E2E OK: ${PAGES.length} страниц; скриншоты — ${ARTIFACTS}`);
  } catch (error) {
    await page
      .screenshot({ path: resolve(ARTIFACTS, 'failure.png'), fullPage: true })
      .catch(() => undefined);
    console.error('E2E FAIL:', error instanceof Error ? error.message : String(error));
    console.error('URL:', page.url());
    const text = await page.textContent('body').catch(() => '');
    console.error('DOM:', (text ?? '').replace(/\s+/g, ' ').slice(0, 600));
    process.exitCode = 1;
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error('E2E FAIL:', error instanceof Error ? error.message : String(error));
  if (String(error).includes('Executable doesn\'t exist')) {
    console.error('Chromium не установлен: npx playwright install chromium');
  }
  process.exit(1);
});
