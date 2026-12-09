import { expect, test } from './fixtures';

import { linkFor, seriousViolations, signIn, sql } from './helpers';

const password = 'correct-horse-battery';

test.describe('registration', () => {
  test('ac21 ac25 ac28 ac1_3 registers, verifies the address from the email and signs in', async ({
    page,
  }) => {
    const email = `e2e.${Date.now()}@chnu.edu.ua`;

    const departments = page.waitForResponse((response) =>
      response.url().includes('/api/v1/organizations'),
    );
    await page.goto('/register');
    await departments;
    await page.getByTestId('email').fill(email);
    await page.getByTestId('password').fill(password);
    await page.getByTestId('first-name').fill('Олена');
    await page.getByTestId('last-name').fill('Нова');
    await page.getByRole('combobox', { name: 'Кафедра' }).fill('алгебр');
    await expect(page.locator('.unit-picker__match').first()).toHaveText('алгебр');
    await page.getByRole('option', { name: 'Кафедра алгебри та інформатики' }).click();
    await page.getByTestId('register-submit').click();
    await expect(page.getByTestId('privacy-notice-required')).toBeVisible();
    expect(await seriousViolations(page)).toEqual([]);
    await expect(page.getByTestId('privacy-notice-link')).toHaveAttribute('target', '_blank');
    await page.getByTestId('privacy-notice-box').getByRole('checkbox').check();
    await page.getByTestId('register-submit').click();

    await expect(page).toHaveURL(/registration-pending/);
    await expect(page.getByTestId('pending-text')).toContainText('24 години');
    expect(
      sql(
        `select consent_type || ' ' || consent_version || ' ' || is_granted::text from consent_records c join users u using (user_id) where u.email_address = '${email}'`,
      ),
    ).toBe('DATA_PROCESSING 1.2 true');

    await page.getByTestId('pending-sign-in').click();
    await expect(page).toHaveURL(/localhost:8080\/login/);
    await page.fill('#username', email);
    await page.fill('#password', password);
    await page.click('button[type="submit"]');
    await expect(page).toHaveURL(/error=PENDING/);

    const link = await linkFor(email, 'verify-email');
    await page.goto(link);
    await page.getByTestId('verify-password').fill('not-the-registration-password');
    await page.getByTestId('verify-submit').click();
    await expect(page.getByTestId('verify-error')).toContainText('не збігається');
    await page.getByTestId('verify-password').fill(password);
    await page.getByTestId('verify-submit').click();
    await expect(page.getByTestId('verify-success')).toContainText(email);

    await page.goto(link);
    await page.getByTestId('verify-password').fill(password);
    await page.getByTestId('verify-submit').click();
    await expect(page.getByTestId('verify-invalid')).toBeVisible();

    await page.getByTestId('verify-go-pending').click();
    await expect(page).toHaveURL(/registration-pending/);
    await signIn(page, email, password);
    await expect(page.getByTestId('user-name')).toHaveText('Олена Нова');
    await expect(page.getByTestId('membership-banner')).toContainText('ще не підтверджено');
  });

  test('ac22 ac28 a non-institutional address is refused on the client', async ({ page }) => {
    await page.goto('/register');
    await page.getByTestId('email').fill('someone@gmail.com');
    await page.getByTestId('email').blur();
    await page.getByTestId('register-submit').click();

    await expect(page.locator('mat-error').first()).toContainText('chnu.edu.ua');
    await expect(page).toHaveURL(/register$/);
  });

  test('ac26 the second resend within a minute is refused', async ({ page }) => {
    await page.goto(`/registration-pending?email=resend.${Date.now()}@chnu.edu.ua`);
    await page.getByTestId('resend').click();
    await expect(page.getByTestId('pending-notice')).toContainText('надіслано');
    await page.getByTestId('resend').click();
    await expect(page.getByTestId('pending-notice')).toContainText('хвилину');
  });

  test('the login page links to registration', async ({ page }) => {
    await page.goto('/');
    await expect(page).toHaveURL(/localhost:8080\/login/);
    await page.click('.signin-form__register a');
    await expect(page).toHaveURL('http://localhost:4200/register');
  });
});
