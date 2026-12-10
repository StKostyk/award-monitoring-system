import { expect, test } from './fixtures';

import {
  DEMO_PASSWORD,
  FRESH_PASSWORD,
  freshEmployee,
  kyivDay,
  openNewAward,
  pastDay,
  SEED,
  seriousViolations,
  settled,
  signedInAs,
  signIn,
  signOut,
  storedCopies,
  submitWithoutDocuments,
  toStep,
  toggleLanguage,
  uniqueToken,
} from './helpers';

type Page = import('@playwright/test').Page;

const { employee } = SEED;
async function fillComplete(page: Page, title: string, date: string): Promise<void> {
  await page.getByTestId('award-title-uk').fill(title);
  await chooseCategory(page, 13);
  await toStep(page, 2);
  await page.getByTestId('award-organization').fill('Міністерство освіти і науки України');
  await page.getByTestId('award-date').fill(date);
}

async function openAwards(page: Page): Promise<void> {
  const loaded = page.waitForResponse(
    (response) =>
      response.request().method() === 'GET' && /\/api\/v1\/awards\?/.test(response.url()),
  );
  await clickMyAwards(page);
  await loaded;
}

/** Clicks «Мої нагороди» in the side menu, opening the drawer first on a phone. */
async function clickMyAwards(page: Page): Promise<void> {
  const link = page.getByTestId('nav-awards');
  await page
    .locator('mat-sidenav')
    .evaluate((drawer) =>
      Promise.all(drawer.getAnimations().map((animation) => animation.finished)),
    );
  if (!(await link.isVisible())) {
    await page.getByTestId('nav-toggle').click();
  }
  await link.click();
}

async function chooseCategory(page: Page, id: number): Promise<void> {
  await page.getByTestId('award-category').click();
  await page.getByTestId(`category-option-${id}`).click();
}

test.describe('award drafts and submission on a phone', () => {
  test.use({ viewport: { width: 360, height: 740 } });

  test.beforeEach(async ({ page }) => {
    page.on('dialog', (dialog) => void dialog.accept());
    await signIn(page, employee, DEMO_PASSWORD);
    await expect(page.getByTestId('nav-toggle')).toBeVisible();
  });

  test('ac1_1 ac1_5 ac1_9 a draft is saved, completed and submitted', async ({ page }) => {
    const title = `Грамота МОН ${uniqueToken()}`;
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await expect(page).toHaveURL(/\/awards\/new$/);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
      360,
    );

    await page.getByTestId('award-title-uk').fill(title);
    await page.getByTestId('award-save').click();
    await expect(page.getByTestId('award-form-message')).toContainText('Чернетку збережено');
    await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);

    await openAwards(page);
    const row = page.getByTestId('award-item').filter({ hasText: title });
    await expect(row.getByTestId('award-status')).toContainText('Чернетка');

    await row.locator('a').click();
    await expect(page.getByTestId('award-title-uk')).toHaveValue(title);
    await toStep(page, 3);
    await page.getByTestId('award-submit').click();
    await expect(page.getByTestId('award-form-error')).toContainText('заповніть категорію');

    await chooseCategory(page, 13);
    await toStep(page, 2);
    await page.getByTestId('award-organization').fill('Міністерство освіти і науки України');
    await page.getByTestId('award-date').fill(pastDay());
    await submitWithoutDocuments(page);

    await expect(page.getByTestId('award-submitted-text')).toContainText(
      'Подано на розгляд секретарю факультету',
    );
    await expect(page.getByTestId('award-submitted-name')).toContainText(title);
    await openAwards(page);
    await expect(
      page.getByTestId('award-item').filter({ hasText: title }).getByTestId('award-status'),
    ).toContainText('На розгляді');
  });

  test('ac1_10 an interrupted form is offered back and leaving asks first', async ({ page }) => {
    const title = `Подяка ректора ${Date.now()}`;
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill(title);
    await toStep(page, 2);
    await page.getByTestId('award-organization').fill('ЧНУ');
    await expect.poll(() => storedCopies(page)).toBeGreaterThan(0);

    await page.reload();
    await expect(page.getByTestId('restore-offer')).toContainText('Відновити незбережені зміни?');
    await page.getByTestId('restore-accept').click();
    await expect(page.getByTestId('award-title-uk')).toHaveValue(title);

    await clickMyAwards(page);
    await page.getByTestId('confirm-cancel').click();
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await expect(page).toHaveURL(/\/awards\/new$/);
    await expect(page.getByTestId('award-title-uk')).toHaveValue(title);

    await clickMyAwards(page);
    await page.getByTestId('confirm-accept').click();
    await expect(page).toHaveURL(/\/awards$/);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await expect(page.getByTestId('restore-offer')).toHaveCount(0);
  });

  test('ac1_10 f4 signing out removes the unsaved copy', async ({ page }) => {
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill(`Подяка декана ${uniqueToken()}`);
    await expect.poll(() => storedCopies(page)).toBeGreaterThan(0);

    await signOut(page);
    await page.getByTestId('confirm-accept').click();
    await expect(page).toHaveURL(/localhost:8080\/login/, { timeout: 15_000 });
    await signIn(page, employee, DEMO_PASSWORD);
    await expect(page.getByTestId('nav-toggle')).toBeVisible();
    await openNewAward(page);

    await expect(page.getByTestId('award-title-uk')).toBeVisible();
    await expect(page.getByTestId('restore-offer')).toHaveCount(0);
    expect(await storedCopies(page)).toBe(0);
  });

  test('f9 a draft is deleted from its form after confirmation', async ({ page }) => {
    const title = `Чернетка на видалення ${uniqueToken()}`;
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await expect(page.getByTestId('award-remove')).toHaveCount(0);
    await page.getByTestId('award-title-uk').fill(title);
    await page.getByTestId('award-save').click();
    await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
    const id = /\/awards\/(\d+)\/edit$/.exec(page.url())?.[1];

    await page.getByTestId('award-remove').click();
    await page.getByTestId('confirm-cancel').click();
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await expect(page).toHaveURL(/\/edit$/);
    await page.getByTestId('award-remove').click();
    await page.getByTestId('confirm-accept').click();

    await expect(page).toHaveURL(/\/awards$/);
    await expect(page.getByTestId('awards-notice')).toContainText('Чернетку видалено');
    await expect(page.getByTestId('award-item').filter({ hasText: title })).toHaveCount(0);
    await page.goto(`/awards/${id}`);
    await expect(page.getByTestId('award-not-found')).toBeVisible();
  });

  test('m1 m2 an incomplete submission still saves the draft and cancel leads back', async ({
    page,
  }) => {
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill(`Подяка кафедри ${uniqueToken()}`);
    await toStep(page, 3);
    await page.getByTestId('award-submit').click();
    await expect(page.getByTestId('award-form-error')).toContainText('заповніть категорію');

    await page.getByTestId('award-save').click();
    await expect(page.getByTestId('award-form-message')).toContainText('Чернетку збережено');
    await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
    const id = /\/awards\/(\d+)\/edit$/.exec(page.url())?.[1];
    await page.getByTestId('award-cancel').click();
    await expect(page).toHaveURL(new RegExp(`/awards/${id}$`));

    await openNewAward(page);
    await page.getByTestId('award-title-uk').fill('Подяка');
    await page.getByTestId('award-cancel').click();
    await page.getByTestId('confirm-accept').click();
    await expect(page).toHaveURL(/\/awards$/);
  });

  test('f1 the confirmation page confirms only an own submitted award', async ({ page }) => {
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill(`Недопрацьована ${uniqueToken()}`);
    await page.getByTestId('award-save').click();
    await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
    const id = /\/awards\/(\d+)\/edit$/.exec(page.url())?.[1];

    await page.goto(`/awards/${id}/submitted`);
    await expect(page).toHaveURL(new RegExp(`/awards/${id}/edit$`));
    await expect(page.getByTestId('award-submitted')).toHaveCount(0);

    await page.goto('/awards/999999999/submitted');
    await expect(page.getByTestId('award-not-found')).toBeVisible();
    await expect(page.getByTestId('award-submitted')).toHaveCount(0);
  });

  test('ac2_3 ac2_6 the date picker is limited and a recent date is pointed out', async ({
    page,
  }) => {
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill('Грамота');
    await toStep(page, 2);
    const date = page.getByTestId('award-date');
    const max = (await date.getAttribute('max')) ?? '';
    expect(max).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    await expect(date).toHaveAttribute(
      'min',
      `${Number(max.substring(0, 4)) - 50}${max.substring(4)}`,
    );

    await date.fill(kyivDay(-7));
    await expect(page.getByTestId('award-recent-date')).toContainText('за останні 30 днів');
    await date.fill(pastDay());
    await expect(page.getByTestId('award-recent-date')).toHaveCount(0);
  });

  test('ac3_4 suggested categories appear as chips and never replace a chosen category', async ({
    page,
  }) => {
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    const chips = page.locator('[data-testid^="category-suggestion-"]');

    await page.getByTestId('award-title-tab-en').click();
    await page.getByTestId('award-title').fill('Best paper award');
    await toStep(page, 2);
    await page
      .getByTestId('award-organization')
      .fill('IEEE International Conference on Software Engineering');
    await toStep(page, 1);
    await expect(chips.first()).toContainText('Міжнародний');
    expect(await chips.count()).toBeLessThanOrEqual(3);
    await chips.first().click();
    await expect(page.getByTestId('award-category')).toHaveValue(
      'Найкраща стаття міжнародної конференції',
    );
    await expect(chips).toHaveCount(0);

    await page.getByTestId('award-title').fill('');
    await chooseCategory(page, 13);
    await page.getByTestId('award-title-tab-uk').click();
    await page.getByTestId('award-title-uk').fill('Подяка');
    await toStep(page, 2);
    const suggested = page.waitForResponse((response) =>
      response.url().includes('/award-categories/suggestions'),
    );
    await page.getByTestId('award-organization').fill('Факультет математики та інформатики ЧНУ');
    await suggested;
    await toStep(page, 1);
    await expect(page.getByTestId('award-category')).toHaveValue('Відзнака міністерства');
    await expect(chips).toHaveCount(0);

    await page.getByTestId('award-category').click();
    await page.getByTestId('category-option-none').click();
    await expect(chips.first()).toContainText('Факультетський');
    await expect(chips.first()).toContainText('підрозділ університету');
  });

  test('ac3_4 no chips when the suggestion service fails', async ({ page }) => {
    await page.route('**/api/v1/award-categories/suggestions**', (route) =>
      route.fulfill({ status: 500, body: '' }),
    );
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    const failed = page.waitForResponse((response) =>
      response.url().includes('/award-categories/suggestions'),
    );
    await page.getByTestId('award-title-tab-en').click();
    await page.getByTestId('award-title').fill('Best paper award');
    await failed;

    await expect(page.locator('[data-testid^="category-suggestion-"]')).toHaveCount(0);
    await expect(page.getByTestId('award-title')).toHaveValue('Best paper award');
  });

  test('ac2_4 ac2_5 ac2_6 3.4 ac6_4 a possible duplicate is submitted only after confirmation', async ({
    page,
  }) => {
    const title = `Грамота МОН ${uniqueToken()} ${uniqueToken()}`;
    const date = pastDay();
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await fillComplete(page, title, date);
    await submitWithoutDocuments(page);
    await expect(page.getByTestId('award-submitted-name')).toContainText(title);

    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await fillComplete(page, `${title} України`, date);
    await submitWithoutDocuments(page);
    await expect(page.getByRole('dialog')).toContainText('Можливо, цю нагороду вже внесено');
    await expect(page.getByRole('dialog').getByRole('link', { name: title })).toBeVisible();
    await expect(page.getByRole('dialog')).toContainText(/Імовірність дубліката \d+ %/);
    await page.getByTestId('duplicate-cancel').click();
    await expect(page.getByTestId('award-form-message')).toContainText('Чернетку збережено');
    await toStep(page, 1);
    await expect(page.getByTestId('award-duplicate-warning')).toContainText(title);

    await submitWithoutDocuments(page);
    await page.getByTestId('duplicate-confirm').click();
    await expect(page.getByTestId('award-submitted-name')).toContainText(`${title} України`);
  });

  test('ac1_8 ac1_9 unknown awards are not found and the pages speak English', async ({ page }) => {
    await page.goto('/awards/abc');
    await expect(page.getByTestId('award-not-found')).toContainText('Не знайдено');
    await page.goto('/awards/999999999');
    await expect(page.getByTestId('award-not-found')).toBeVisible();

    await toggleLanguage(page);
    await openAwards(page);
    await expect(page.getByRole('heading', { name: 'My awards' })).toBeVisible();
    await expect(page.getByTestId('award-add')).toContainText('Add award');
  });
});

test.describe('opening an award from its row', () => {
  test('9_2_20 ac1 ac2 the whole row opens the award, by mouse, middle click and keyboard', async ({
    browser,
  }) => {
    const owner = await freshEmployee(browser, 'rowclick');
    const title = `Грамота ${uniqueToken()}`;
    const page = await signedInAs(browser, owner, FRESH_PASSWORD);
    await page.setViewportSize({ width: 1280, height: 900 });
    await openAwards(page);
    await page.getByTestId('award-add').click();
    await page.getByTestId('upload-skip').click();
    await page.getByTestId('award-title-uk').fill(title);
    await page.getByTestId('award-save').click();
    await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
    const target = new URL(page.url()).pathname;

    await openAwards(page);
    const row = page.getByTestId('award-item').filter({ hasText: title });
    await expect(row).toBeVisible();
    await settled(page);
    const box = await row.boundingBox();
    await page.mouse.click(box!.x + box!.width - 4, box!.y + box!.height - 4);
    await expect(page).toHaveURL(target);

    const chip = row.getByTestId('award-status');
    await openAwards(page);
    await expect(chip).toBeVisible();
    await settled(page);
    let spot = await chip.boundingBox();
    await page.mouse.click(spot!.x + spot!.width / 2, spot!.y + spot!.height / 2);
    await expect(page).toHaveURL(target);

    await openAwards(page);
    await expect(chip).toBeVisible();
    await settled(page);
    spot = await chip.boundingBox();
    const opened = page.context().waitForEvent('page');
    await page.mouse.click(spot!.x + spot!.width / 2, spot!.y + spot!.height / 2, {
      button: 'middle',
    });
    const tab = await opened;
    await expect(tab).toHaveURL(target);
    await tab.close();
    await expect(page).toHaveURL(/\/awards$/);

    await row.getByRole('link').focus();
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(target);
    await page.context().close();
  });
});

test.describe('searching my awards', () => {
  test('ac1_10 ac1_12 the search narrows my awards and the clear button lists them again', async ({
    browser,
  }) => {
    const owner = await freshEmployee(browser, 'search');
    const found = uniqueToken();
    const other = uniqueToken();
    const page = await signedInAs(browser, owner, FRESH_PASSWORD);
    await page.setViewportSize({ width: 360, height: 780 });
    for (const word of [found, other]) {
      await openAwards(page);
      await page.getByTestId('award-add').click();
      await page.getByTestId('upload-skip').click();
      await page.getByTestId('award-title-uk').fill(`Грамота ${word}`);
      await page.getByTestId('award-save').click();
      await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
    }
    await openAwards(page);
    await expect(page.getByTestId('award-item')).toHaveCount(2);

    await page.getByTestId('filter-q').fill(found);
    await expect(page.getByTestId('award-item')).toHaveCount(1);
    await expect(page.getByTestId('award-title')).toHaveText(`Грамота ${found}`);
    await expect(page.getByTestId('award-status')).toContainText('Чернетка');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
      360,
    );
    expect(await seriousViolations(page)).toEqual([]);

    await page.getByTestId('filter-q').fill(uniqueToken());
    await expect(page.getByTestId('awards-empty')).toContainText(
      'Немає нагород, що відповідають пошуку.',
    );
    await expect(page.getByTestId('awards-reset')).toBeVisible();

    await page.getByRole('button', { name: 'Очистити пошук' }).click();
    await expect(page.getByTestId('filter-q')).toHaveValue('');
    await expect(page.getByTestId('award-item')).toHaveCount(2);
    await page.context().close();
  });
});
