import { Page } from '@playwright/test';

import { expect, test } from './fixtures';

const AUTH_REQUESTS = ['/brand/brand.json', '/.well-known/openid-configuration', '/oauth2/jwks'];

async function bootRequests(page: Page): Promise<Map<string, number>> {
  const seen = new Map<string, number>();
  page.on('request', (request) => {
    const path = new URL(request.url()).pathname;
    seen.set(path, (seen.get(path) ?? 0) + 1);
  });
  await page.goto('/');
  await expect(page).toHaveURL(/\/login$/);
  return seen;
}

test.describe('start-up requests', () => {
  test.use({ serviceWorkers: 'block' });

  test('ac23_1 the boot requests start from the page and are fetched once', async ({ page }) => {
    const seen = await bootRequests(page);

    for (const path of ['/boot-preload.js', '/i18n/uk.json', ...AUTH_REQUESTS]) {
      expect(seen.get(path), `requests of ${path}`).toBe(1);
    }
    expect(seen.get('/i18n/en.json')).toBeUndefined();
  });

  test('ac23_1 the stored language is the one preloaded', async ({ page }) => {
    await page.addInitScript(() => localStorage.setItem('lang', 'en'));

    const seen = await bootRequests(page);

    expect(seen.get('/i18n/en.json')).toBe(1);
    expect(seen.get('/i18n/uk.json')).toBeUndefined();
  });

  test('ac23_1 the boot script is revalidated on every load', async ({ request }) => {
    const response = await request.get('/boot-preload.js');

    expect(response.headers()['cache-control']).toBe('no-cache');
  });
});
