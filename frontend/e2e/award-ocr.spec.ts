import { APIResponse, Browser, Page, expect, test } from './fixtures';

import {
  FRESH_PASSWORD,
  freshEmployee,
  seriousViolations,
  signIn,
  toStep,
  uniqueToken,
} from './helpers';

const PHONE = { width: 360, height: 780 };
/** The first upload after the stack starts waits for the virus scanner to warm up. */
const FIRST_SCAN_MS = 30_000;

interface Field {
  value: string;
  confidence: number;
  needsReview: boolean;
}

/** What the stubbed reading answers: still reading for the first polls, then this result. */
interface Reading {
  status: 'COMPLETED' | 'FAILED';
  fields: Record<string, Field>;
  pollsBefore: number;
}

function pdf(): Buffer {
  const content = Buffer.alloc(2048, 0x20);
  content.write(`%PDF-1.4\n% ${uniqueToken()}\n`);
  return content;
}

const sure = (value: string): Field => ({ value, confidence: 0.91, needsReview: false });
const unsure = (value: string): Field => ({ value, confidence: 0.54, needsReview: true });

/**
 * Stands in for the OCR engine, which the e2e stack runs without: the document list reports the reading as
 * pending until it ends, the extraction answers as the engine would.
 */
async function stubReading(page: Page, reading: Reading): Promise<void> {
  let polls = 0;
  let processedAt: string | null = null;
  await page.route(/\/api\/v1\/documents\/\d+\/extraction$/, (route) => {
    polls += 1;
    const done = polls > reading.pollsBefore;
    processedAt ??= done ? new Date().toISOString() : null;
    const documentId = Number(/documents\/(\d+)\//.exec(route.request().url())?.[1]);
    void route.fulfill({
      json: {
        documentId,
        status: done ? reading.status : 'PROCESSING',
        processedAt,
        confidence: done ? 0.8 : null,
        source: done ? 'OCR' : null,
        fields: done ? reading.fields : {},
      },
    });
  });
  await page.route(/\/api\/v1\/awards\/\d+\/documents$/, async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    let response: APIResponse;
    let documents: { processing?: unknown }[];
    try {
      response = await route.fetch();
      documents = (await response.json()) as { processing?: unknown }[];
    } catch {
      return;
    }
    const processing = processedAt
      ? { status: reading.status, processedAt }
      : { status: 'PENDING', processedAt: null };
    await route.fulfill({ response, json: documents.map((item) => ({ ...item, processing })) });
  });
}

async function uploadCertificate(browser: Browser, page: Page): Promise<void> {
  const email = await freshEmployee(browser, 'ocr');
  await signIn(page, email, FRESH_PASSWORD);
  page.on('dialog', (dialog) => void dialog.accept());
  await page.goto('/awards/new');
  await expect(page.getByTestId('upload-step')).toBeVisible();
  await page
    .getByTestId('upload-input')
    .setInputFiles({ name: 'gramota_2025.pdf', mimeType: 'application/pdf', buffer: pdf() });
  await expect(page).toHaveURL(/\/awards\/\d+\/edit$/, { timeout: FIRST_SCAN_MS });
}

test.describe('suggestions from the certificate (3.2.4)', () => {
  test('ac4_1 ac4_2 ac4_5 the form fills the empty fields and marks them', async ({
    page,
    browser,
  }) => {
    await stubReading(page, {
      status: 'COMPLETED',
      pollsBefore: 1,
      fields: {
        titleUk: sure('Почесна грамота'),
        awardingOrganization: sure('Чернівецький національний університет'),
        awardDate: unsure('2025-05-14'),
      },
    });
    await uploadCertificate(browser, page);

    await expect(page.getByTestId('award-reading-busy')).toHaveText('Розпізнаємо документ…');
    await expect(page.getByTestId('award-title-uk')).toHaveValue('Почесна грамота');
    await expect(page.getByTestId('award-reading-busy')).toHaveCount(0);
    await expect(page.getByTestId('reading-mark-titleUk')).toHaveText(
      'Заповнено з документа · впевненість 91 %',
    );
    await expect(page.getByTestId('award-reading-summary')).toContainText('полів: 3');
    await expect(page.getByTestId('award-reading-summary')).toContainText('Перевірте: 1');
    await expect(page.getByTestId('award-reading-announcement')).toHaveText(
      'Заповнено з документа полів: 3',
    );

    await toStep(page, 2);
    await expect(page.getByTestId('award-organization')).toHaveValue(
      'Чернівецький національний університет',
    );
    await expect(page.getByTestId('reading-mark-awardDate')).toContainText(
      'Прочитано з низькою впевненістю: перевірте',
    );
    expect(await seriousViolations(page)).toEqual([]);

    await page.getByTestId('award-organization').fill('ЧНУ');
    await expect(page.getByTestId('reading-mark-awardingOrganization')).toHaveCount(0);
    await expect(page.getByTestId('award-reading-summary')).toContainText('полів: 2');
  });

  test('ac4_3 a failed reading leaves a plain form with one notice', async ({ page, browser }) => {
    await stubReading(page, { status: 'FAILED', pollsBefore: 0, fields: {} });
    await uploadCertificate(browser, page);

    await expect(page.getByTestId('award-reading-failed')).toHaveText(
      'Не вдалося розпізнати документ. Заповніть поля вручну.',
    );
    await expect(page.getByTestId('award-reading-failed')).toHaveCount(1);
    await expect(page.getByTestId('award-title-uk')).toHaveValue('gramota 2025');
    await expect(page.getByTestId('award-reading-summary')).toHaveCount(0);
  });

  test('ac4_4 a reload fills again until the draft is saved', async ({ page, browser }) => {
    await stubReading(page, {
      status: 'COMPLETED',
      pollsBefore: 0,
      fields: { titleUk: sure('Почесна грамота') },
    });
    await uploadCertificate(browser, page);
    await expect(page.getByTestId('award-title-uk')).toHaveValue('Почесна грамота');

    await page.reload();
    await expect(page.getByTestId('award-title-uk')).toHaveValue('Почесна грамота');
    await expect(page.getByTestId('reading-mark-titleUk')).toBeVisible();

    await page.getByTestId('award-title-uk').fill('');
    await page.getByTestId('award-title-tab-en').click();
    await page.getByTestId('award-title').fill('Letter of thanks');
    await page.getByTestId('award-save').click();
    await expect(page.getByTestId('award-form-message')).toBeVisible();
    await page.reload();

    await expect(page.getByTestId('award-title')).toHaveValue('Letter of thanks');
    await expect(page.getByTestId('award-title-uk')).toHaveValue('');
    await expect(page.getByTestId('reading-mark-titleUk')).toHaveCount(0);
    await expect(page.getByTestId('award-reading-busy')).toHaveCount(0);
  });

  test('ac4_5 the filled form passes axe on a phone in both schemes and languages', async ({
    page,
    browser,
  }) => {
    await page.setViewportSize(PHONE);
    await stubReading(page, {
      status: 'COMPLETED',
      pollsBefore: 0,
      fields: { titleUk: sure('Почесна грамота'), awardDate: unsure('2025-05-14') },
    });
    await uploadCertificate(browser, page);
    for (const language of ['uk', 'en']) {
      await page.evaluate((lang) => localStorage.setItem('lang', lang), language);
      await page.reload();
      await expect(page.getByTestId('reading-mark-titleUk')).toBeVisible();
      for (const scheme of ['light', 'dark'] as const) {
        await page.emulateMedia({ colorScheme: scheme });
        expect(await seriousViolations(page), `${language} ${scheme} step 1`).toEqual([]);
        await toStep(page, 2);
        await expect(page.getByTestId('reading-mark-awardDate')).toBeVisible();
        expect(await seriousViolations(page), `${language} ${scheme} step 2`).toEqual([]);
        await toStep(page, 1);
      }
    }
  });
});

test.describe('new award layout (9.2.16)', () => {
  const READ = {
    status: 'COMPLETED' as const,
    pollsBefore: 0,
    fields: { titleUk: sure('Почесна грамота'), awardDate: unsure('2025-05-14') },
  };

  test('ac1 the document sits left of the form with the read fields outlined', async ({
    page,
    browser,
  }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await stubReading(page, READ);
    await uploadCertificate(browser, page);

    const pane = page.getByTestId('award-document-pane');
    await expect(pane).toBeVisible();
    await expect(page.getByTestId('award-ready')).toHaveCount(0);
    await expect(page.getByTestId('award-read-titleUk')).toContainText('Почесна грамота');
    await expect(page.getByTestId('award-read-awardDate')).toHaveClass(/read-field--check/);
    const field = page.locator('mat-form-field', { has: page.getByTestId('award-title-uk') });
    await expect(field).toHaveClass(/award-form__field--filled/);
    const paneBox = (await pane.boundingBox())!;
    const formBox = (await page.locator('.award-form__fields').boundingBox())!;
    expect(paneBox.x + paneBox.width).toBeLessThanOrEqual(formBox.x);

    await page.getByTestId('award-read-awardDate').click();
    await expect(page.getByTestId('award-date')).toBeFocused();
    expect(await seriousViolations(page)).toEqual([]);
  });

  test('ac2 ac3 without a document the ready panel follows what is entered', async ({
    page,
    browser,
  }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    const email = await freshEmployee(browser, 'ready');
    await signIn(page, email, FRESH_PASSWORD);
    await page.goto('/awards/new');
    await page.getByTestId('upload-skip').click();

    const ready = page.getByTestId('award-ready');
    await expect(ready).toBeVisible();
    await expect(page.getByTestId('award-ready-count')).toHaveText('0 з 4 обов’язкових полів');
    const readyBox = (await ready.boundingBox())!;
    const formBox = (await page.locator('.award-form__fields').boundingBox())!;
    expect(formBox.x + formBox.width).toBeLessThanOrEqual(readyBox.x);

    await page.getByTestId('award-title-tab-en').click();
    await expect(page.getByTestId('award-title-uk')).toBeHidden();
    await page.getByTestId('award-title').fill(`Letter of thanks ${uniqueToken()}`);
    await expect(page.getByTestId('award-ready-count')).toHaveText('1 з 4 обов’язкових полів');
    await expect(page.getByTestId('award-ready-card')).toContainText('Letter of thanks');

    await page.getByTestId('award-ready-go-awardingOrganization').click();
    await expect(page.getByTestId('award-organization')).toBeFocused();
    await page.getByTestId('award-category').click();
    await page.getByTestId('award-category').fill('міністерства');
    await expect(page.getByTestId('category-option-13')).toContainText('Національний');
    await page.getByTestId('category-option-13').click();
    await expect(page.getByTestId('award-category')).toHaveValue('Відзнака міністерства');
    await expect(page.getByTestId('award-ready-count')).toHaveText('2 з 4 обов’язкових полів');
    await expect(ready.getByTestId('award-submit')).toBeVisible();
    expect(await seriousViolations(page)).toEqual([]);
  });

  test('ac6 a phone stacks the document above the form', async ({ page, browser }) => {
    await page.setViewportSize(PHONE);
    await stubReading(page, READ);
    await uploadCertificate(browser, page);

    const pane = page.getByTestId('award-document-pane');
    await expect(pane).toBeVisible();
    const paneBox = (await pane.boundingBox())!;
    const formBox = (await page.locator('.award-form__fields').boundingBox())!;
    expect(paneBox.y + paneBox.height).toBeLessThanOrEqual(formBox.y);
    expect(paneBox.width).toBeLessThanOrEqual(PHONE.width);
  });
});
