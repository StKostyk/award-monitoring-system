import { expect, test } from './fixtures';

import {
  DEMO_PASSWORD,
  FRESH_PASSWORD,
  freshEmployee,
  openNewAward,
  SEED,
  seriousViolations,
  signedInAs,
  sql,
  uniqueToken,
} from './helpers';

test.describe('a category proposed when none fits (9.2.19)', () => {
  test('ac1 ac2 the owner proposes a category and the administrator adds it', async ({
    browser,
  }) => {
    const token = uniqueToken();
    const title = `Грамота обласного конкурсу ${token}`;
    const proposed = `Обласна премія ${token}`;
    const english = `E2E regional prize ${token}`;
    const owner = await freshEmployee(browser, 'proposal');
    const page = await signedInAs(browser, owner, FRESH_PASSWORD);

    try {
      await openNewAward(page);
      await page.getByTestId('award-title-uk').fill(title);
      await page.getByTestId('award-category').click();
      await page.getByTestId('award-category').fill(proposed);
      await page.getByTestId('category-option-propose').click();

      await expect(page.getByTestId('proposal-name')).toHaveValue(proposed);
      await page.getByTestId('proposal-level').click();
      await page.getByTestId('proposal-level-REGIONAL').click();
      await page.getByTestId('proposal-note').fill('Вручає обласна рада');
      expect(await seriousViolations(page)).toEqual([]);
      await page.getByTestId('proposal-save').click();

      await expect(page.getByTestId('award-proposal')).toContainText(proposed);
      await expect(page.getByTestId('award-category')).toHaveValue('Регіональні нагороди');
      await page.getByTestId('award-save').click();
      await expect(page).toHaveURL(/\/awards\/\d+\/edit$/);
      await page.reload();
      await expect(page.getByTestId('award-proposal')).toContainText(proposed);

      const admin = await signedInAs(browser, SEED.admin, DEMO_PASSWORD);
      await admin.goto('/admin/category-proposals');
      await expect(
        admin.getByRole('heading', { name: 'Запропоновані категорії', level: 1 }),
      ).toBeVisible();
      const row = admin.getByTestId('proposal').filter({ hasText: proposed });
      await expect(row).toContainText('Вручає обласна рада');
      expect(await seriousViolations(admin)).toEqual([]);
      await row.getByTestId('proposal-settle').click();
      await expect(admin.getByTestId('settle-name-uk')).toHaveValue(proposed);
      await admin.getByTestId('settle-name').fill(english);
      await admin.getByTestId('settle-save').click();
      await expect(row).toHaveCount(0);
      await admin.close();

      await page.reload();
      await expect(page.getByTestId('award-category')).toHaveValue(proposed);
      await expect(page.getByTestId('award-proposal')).toHaveCount(0);
    } finally {
      sql(`delete from awards where title_uk = '${title}'`);
      sql(`delete from award_categories where name = '${english}'`);
    }
  });
});
