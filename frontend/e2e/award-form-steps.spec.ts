import { expect, test } from './fixtures';

import {
  FRESH_PASSWORD,
  freshEmployee,
  openNewAward,
  pastDay,
  signedInAs,
  submitWithoutDocuments,
  uniqueToken,
} from './helpers';

const PHONE = { width: 360, height: 780 };

test.describe('award form in steps on a phone', () => {
  test('ac12_1 ac12_2 ac12_3 an award is filled in three steps and submitted', async ({
    browser,
  }) => {
    const email = await freshEmployee(browser, 'steps');
    const page = await signedInAs(browser, email, FRESH_PASSWORD);
    await page.setViewportSize(PHONE);
    await openNewAward(page);

    const header = page.getByTestId('award-step');
    await expect(header).toHaveText(/Крок 1 з 3\s*·\s*Нагорода/);
    await expect(page.getByTestId('award-organization')).toHaveCount(0);
    await expect(page.getByTestId('award-submit')).toHaveCount(0);

    await page.getByTestId('award-next').click();
    await expect(header).toContainText('Крок 1 з 3');
    await expect(page.getByTestId('award-title-uk')).toBeFocused();

    const title = `Грамота кроками ${uniqueToken()}`;
    await page.getByTestId('award-title-uk').fill(title);
    await page.getByTestId('award-category').click();
    await page.getByTestId('category-option-13').click();
    await page.getByTestId('award-next').click();
    await expect(header).toHaveText(/Крок 2 з 3\s*·\s*Видача/);
    await expect(header).toBeFocused();
    await expect(page.getByTestId('award-title-uk')).toHaveCount(0);

    await page.getByTestId('award-back').click();
    await expect(page.getByTestId('award-title-uk')).toHaveValue(title);
    await page.getByTestId('award-next').click();

    await page.getByTestId('award-organization').fill('Міністерство освіти і науки України');
    await page.getByTestId('award-date').fill(pastDay());
    await page.getByTestId('award-next').click();
    await expect(header).toHaveText(/Крок 3 з 3\s*·\s*Опис і документи/);
    await expect(page.getByTestId('award-next')).toHaveCount(0);
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);

    await submitWithoutDocuments(page);
    await expect(page).toHaveURL(/\/awards\/\d+\/submitted$/);
  });

  test('ac12_3 a submit missing the issue fields moves back to step 2', async ({ browser }) => {
    const email = await freshEmployee(browser, 'steps-missing');
    const page = await signedInAs(browser, email, FRESH_PASSWORD);
    await page.setViewportSize(PHONE);
    await openNewAward(page);

    await page.getByTestId('award-title-uk').fill(`Грамота без видачі ${uniqueToken()}`);
    await page.getByTestId('award-category').click();
    await page.getByTestId('category-option-13').click();
    await page.getByTestId('award-next').click();
    await page.getByTestId('award-next').click();
    await page.getByTestId('award-submit').click();

    await expect(page.getByTestId('award-step')).toContainText('Крок 2 з 3');
    await expect(page.getByTestId('award-organization')).toBeFocused();
  });
});
