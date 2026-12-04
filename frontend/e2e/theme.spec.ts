import { Page } from '@playwright/test';

import { expect, test } from './fixtures';

import {
  background,
  closeDrawer,
  DEMO_PASSWORD,
  FRESH_PASSWORD,
  freshEmployee,
  SEED,
  seriousViolations,
  settled,
  signedInAs,
  signIn,
  signInAsSeed,
  sql,
  toggleLanguage,
} from './helpers';
import { GDPR_ROUTES, RECTOR_ROUTES, RoleRoutes, deanRoutes, openRoute } from './routes';

const { employee } = SEED;
const phoneWidth = 400;
const phoneHeight = 800;
/** Drafts that make the award list of the seed employee longer than three phone screens, whatever ran before. */
const SCROLL_AWARDS = 20;
const neutralBrand = {
  id: 'neutral',
  name: { uk: 'Облік нагород', en: 'Award Registry' },
  organization: { uk: 'Університет', en: 'University' },
  logo: 'brand/neutral/logo.svg',
};
const screens = ['/', '/awards', '/awards/new'];
const phone = { width: 360, height: 740 };
/** The user page of the seed employee, resolved when a test opens it. */
const USER_DETAIL = '/admin/users/:employee';

/** The screens restyled last, grouped by the seed account that opens them; null opens them without a session. */
function remainingScreens(): RoleRoutes[] {
  return [
    {
      account: SEED.employee,
      routes: [
        '/dashboard',
        '/profile',
        '/notifications',
        '/achievements',
        '/units/64/achievements',
        '/privacy',
        '/forbidden',
      ],
    },
    {
      account: SEED.dean,
      routes: ['/delegations', '/analytics', '/analytics/units/9', '/admin/users', USER_DETAIL],
    },
    RECTOR_ROUTES,
    GDPR_ROUTES,
    {
      account: null,
      routes: [
        '/public/achievements',
        '/public/units/9/achievements',
        '/privacy-notice',
        '/not-found',
        '/offline',
      ],
    },
  ];
}

/** The name of a screen group in a test title. */
function groupName(group: RoleRoutes): string {
  return group.account ? group.account.split('@')[0] : 'public';
}

/** Signs in as the account of a group, or opens the public pages without a session. */
async function enter(page: Page, group: RoleRoutes): Promise<void> {
  if (group.account) {
    await signInAsSeed(page, group.account);
  }
}

let userDetailRoute: string | undefined;

/** The user page of the seed employee, looked up once; fails when the seed has no such user. */
function userDetail(): string {
  userDetailRoute ??= deanRoutes().routes.find((path) => path.startsWith('/admin/users/'));
  expect(userDetailRoute, 'the seed employee has a user page').toBeDefined();
  return userDetailRoute as string;
}

/** Opens a screen and fails when the session or the role sent the page elsewhere. */
async function open(page: Page, screen: string): Promise<void> {
  const route = screen === USER_DETAIL ? userDetail() : screen;
  expect(await openRoute(page, route), route).toBeNull();
  await settled(page);
}

/**
 * What runs past the right edge of a phone: the page or the shell content scrolling sideways, or a table wider than
 * the screen without a scroll box of its own inside the content.
 */
function overflowing(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const width = window.innerWidth;
    const problems: string[] = [];
    for (const box of [document.documentElement, document.querySelector('.shell__main')]) {
      if (box && box.scrollWidth > box.clientWidth + 1) {
        problems.push(
          `${box.tagName.toLowerCase()} scrolls sideways by ${box.scrollWidth - box.clientWidth}px`,
        );
      }
    }
    const content = document.querySelector('main') ?? document.body;
    for (const table of content.querySelectorAll('table')) {
      const rect = table.getBoundingClientRect();
      if (rect.width === 0 || rect.right <= width + 1) {
        continue;
      }
      let scroller: Element | null = table.parentElement;
      while (
        scroller &&
        scroller !== content &&
        getComputedStyle(scroller).overflowX === 'visible'
      ) {
        scroller = scroller.parentElement;
      }
      const ownBox =
        scroller && scroller !== content && scroller.getBoundingClientRect().right <= width + 1;
      if (!ownBox) {
        problems.push(
          `table ${table.getAttribute('data-testid') ?? table.className} runs ${rect.right - width}px past`,
        );
      }
    }
    return problems;
  });
}

/** The computed colour a token resolves to under the current colour scheme. */
async function token(page: Page, name: string): Promise<string> {
  return page.evaluate((property) => {
    const probe = document.createElement('div');
    probe.style.color = `var(${property})`;
    document.body.appendChild(probe);
    const color = getComputedStyle(probe).color;
    probe.remove();
    return color;
  }, name);
}

test.describe('brand theme', () => {
  test('ac1 ac3 ac7 ac1_1 ac1_3 applies the ChNU brand with self-hosted fonts', async ({
    page,
  }) => {
    const external: string[] = [];
    page.on('request', (request) => {
      const foreignFont =
        request.resourceType() === 'font' &&
        new URL(request.url()).origin !== new URL(page.url()).origin;
      if (foreignFont || /fonts\.(googleapis|gstatic)\.com/.test(request.url())) {
        external.push(request.url());
      }
    });
    await page.emulateMedia({ colorScheme: 'light' });
    await signInAsSeed(page, employee);

    await expect(page.locator('html')).toHaveClass(/brand-chnu/);
    await expect(page).toHaveTitle('Мій дашборд — Облік нагород ЧНУ');
    await expect(page.getByTestId('side-nav')).toContainText(
      'Чернівецький національний університет',
    );
    expect(await background(page, 'mat-sidenav')).toBe('rgb(90, 22, 34)');
    expect(await background(page, 'body')).toBe('rgb(247, 241, 233)');
    expect(await token(page, '--mat-sys-primary')).toBe('rgb(122, 31, 46)');
    expect(
      await page.locator('body').evaluate((body) => getComputedStyle(body).fontFamily),
    ).toContain('Onest Variable');
    expect(
      await page.evaluate(() => {
        const heading = document.createElement('h2');
        document.querySelector('main')?.appendChild(heading);
        const family = getComputedStyle(heading).fontFamily;
        heading.remove();
        return family;
      }),
    ).toContain('Manrope Variable');
    await expect
      .poll(() =>
        page.evaluate(() =>
          [...document.fonts]
            .filter((face) => face.status === 'loaded')
            .map((face) => face.family.replaceAll('"', '')),
        ),
      )
      .toEqual(expect.arrayContaining(['Onest Variable', 'Manrope Variable']));

    await toggleLanguage(page);
    await expect(page).toHaveTitle('My dashboard — ChNU Awards');
    await toggleLanguage(page);
    expect(external).toEqual([]);
  });

  test('ac2 falls back to the neutral brand without a brand file', async ({ page }) => {
    await page.route('**/brand/brand.json', (route) => route.fulfill({ status: 404, body: '' }));
    await signInAsSeed(page, employee);

    await expect(page.locator('html')).toHaveClass(/brand-neutral/);
    await expect(page).toHaveTitle('Мій дашборд — Облік нагород');
    expect(await background(page, 'mat-sidenav')).toBe('rgb(30, 61, 48)');
  });

  for (const scheme of ['light', 'dark'] as const) {
    test(`ac1_2 applies the neutral brand for an unknown id, ${scheme}`, async ({ page }) => {
      await page.route('**/brand/brand.json', (route) =>
        route.fulfill({ json: { ...neutralBrand, id: 'unknown' } }),
      );
      await page.emulateMedia({ colorScheme: scheme });
      await signInAsSeed(page, employee);

      await expect(page.locator('html')).toHaveClass(/brand-neutral/);
      expect(await token(page, '--mat-sys-primary')).toBe(
        scheme === 'light' ? 'rgb(45, 106, 79)' : 'rgb(143, 213, 176)',
      );
      expect(
        await page.locator('body').evaluate((body) => getComputedStyle(body).fontFamily),
      ).toContain('Onest Variable');
    });
  }

  test('ac1_1 uses the aurora scheme of the ChNU brand in the dark', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'dark' });
    await signInAsSeed(page, employee);

    expect(await background(page, 'body')).toBe('rgb(6, 9, 20)');
    expect(await token(page, '--mat-sys-primary')).toBe('rgb(125, 220, 255)');
    expect(await token(page, '--app-gold')).toBe('rgb(245, 196, 81)');
  });

  test('ac1_4 draws every icon as a Lucide SVG with named icon-only controls', async ({ page }) => {
    await signInAsSeed(page, employee);

    for (const screen of screens) {
      await page.goto(screen);
      await expect(page.getByTestId('nav-awards')).toBeVisible();
      await expect(page.locator('mat-icon'), screen).toHaveCount(0);
      expect(await page.locator('app-icon').count(), screen).toBeGreaterThan(0);
      await expect(page.locator('app-icon:not(:has(svg))'), screen).toHaveCount(0);
      const unnamed = await page.evaluate(() =>
        [...document.querySelectorAll('button, a')]
          .filter((control) => control.querySelector('app-icon'))
          .filter((control) => !control.textContent?.trim())
          .filter(
            (control) =>
              !control.getAttribute('aria-label') && !control.getAttribute('aria-labelledby'),
          )
          .map((control) => control.outerHTML.slice(0, 120)),
      );
      expect(unnamed, screen).toEqual([]);
    }
  });

  test('ac4 follows the device colour scheme and keeps the chosen one', async ({ browser }) => {
    const email = await freshEmployee(browser, 'theme');
    const page = await signedInAs(browser, email, FRESH_PASSWORD);
    await page.emulateMedia({ colorScheme: 'dark' });

    expect(await background(page, 'body')).toBe('rgb(6, 9, 20)');

    await page.getByTestId('color-scheme-menu').click();
    await page.getByTestId('color-scheme-light').click();
    await expect(page.locator('html')).toHaveAttribute('data-color-scheme', 'light');
    expect(await background(page, 'body')).toBe('rgb(247, 241, 233)');

    await page.reload();
    await expect(page.getByTestId('nav-awards')).toBeVisible();
    expect(await background(page, 'body')).toBe('rgb(247, 241, 233)');

    await page.getByTestId('color-scheme-menu').click();
    await page.getByTestId('color-scheme-system').click();
    expect(await background(page, 'body')).toBe('rgb(6, 9, 20)');
  });

  test('ac5 opens the menu as a drawer on a phone', async ({ page }) => {
    sql(
      `insert into awards (user_id, organization_id, title, title_uk, status, category_id, awarding_organization,
                           award_date, visibility)
       select u.user_id, u.organization_id, 'Scroll certificate ' || n, 'Грамота для прокрутки ' || n, 'DRAFT',
              13, 'ЧНУ', date '2020-01-01' + n, 'PRIVATE'
       from users u cross join generate_series(1, ${SCROLL_AWARDS}) n
       where u.email_address = '${employee}' and not exists (
         select 1 from awards a where a.user_id = u.user_id and a.title_uk = 'Грамота для прокрутки ' || n)`,
    );
    await page.setViewportSize({ width: phoneWidth, height: phoneHeight });
    await signIn(page, employee, DEMO_PASSWORD);
    await expect(page.getByTestId('nav-toggle')).toBeVisible();
    await expect(page.getByTestId('nav-awards')).toBeHidden();
    await expect(page.getByTestId('page-title')).toBeVisible();

    await page.getByTestId('nav-toggle').click();
    await page.getByTestId('nav-awards').click();

    await expect(page).toHaveURL(/\/awards$/);
    await expect(page.getByTestId('nav-awards')).toBeHidden();

    await page.getByTestId('nav-toggle').click();
    await page.getByTestId('nav-awards').click();
    await expect(page.getByTestId('nav-awards')).toBeHidden();

    await expect(page.getByTestId('award-item').first()).toBeVisible();
    await page.mouse.move(phoneWidth / 2, phoneHeight / 2);
    await page.mouse.wheel(0, phoneHeight * 3);
    await expect(page.getByTestId('award-item').first()).not.toBeInViewport();
    await expect(page.getByTestId('nav-toggle')).toBeInViewport();
    await expect(page.getByTestId('user-menu')).toBeHidden();
    await page.getByTestId('nav-toggle').click();
    await expect(page.getByTestId('user-menu')).toBeVisible();
    await expect(page.getByTestId('palette-open')).toBeVisible();
    await closeDrawer(page);
    await expect(page.getByTestId('user-menu')).toBeHidden();
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
      phoneWidth,
    );
    await page.waitForLoadState('networkidle');
    expect(await seriousViolations(page)).toEqual([]);
  });

  for (const brand of ['chnu', 'neutral']) {
    for (const scheme of ['light', 'dark'] as const) {
      test(`ac6 ac1_5 has no serious accessibility violations in the ${brand} brand, ${scheme}`, async ({
        page,
      }) => {
        if (brand === 'neutral') {
          await page.route('**/brand/brand.json', (route) => route.fulfill({ json: neutralBrand }));
        }
        await page.emulateMedia({ colorScheme: scheme });
        await signInAsSeed(page, employee);
        await expect(page.locator('html')).toHaveClass(new RegExp(`brand-${brand}`));

        for (const screen of screens) {
          await page.goto(screen);
          await expect(page.getByTestId('nav-awards')).toBeVisible();
          await page.waitForLoadState('networkidle');
          expect(await seriousViolations(page), screen).toEqual([]);
        }
      });
    }
  }
});

test.describe('remaining screens in the new look', () => {
  for (const group of remainingScreens()) {
    test(`ac7_1 draws the ${groupName(group)} screens with Lucide icons and the heading font`, async ({
      page,
    }) => {
      await enter(page, group);

      for (const screen of group.routes) {
        await open(page, screen);
        await expect(page.locator('mat-icon'), screen).toHaveCount(0);
        await expect(page.locator('app-icon:not(:has(svg))'), screen).toHaveCount(0);
        const look = await page.evaluate(() => {
          const heading = document.querySelector('main h1') ?? document.querySelector('h1');
          return {
            heading: heading ? getComputedStyle(heading).fontFamily : 'no heading',
            unnamed: [...document.querySelectorAll('button, a')]
              .filter((control) => control.querySelector('app-icon'))
              .filter((control) => !control.textContent?.trim())
              .filter(
                (control) =>
                  !control.getAttribute('aria-label') && !control.getAttribute('aria-labelledby'),
              )
              .map((control) => control.outerHTML.slice(0, 120)),
          };
        });
        expect(look.heading, screen).toContain('Manrope Variable');
        expect(look.unnamed, screen).toEqual([]);
      }
    });

    test(`ac7_2 fits the ${groupName(group)} screens on a 360 px phone`, async ({ page }) => {
      await enter(page, group);
      await page.setViewportSize(phone);

      const problems: string[] = [];
      for (const screen of group.routes) {
        await open(page, screen);
        problems.push(...(await overflowing(page)).map((problem) => `${screen}: ${problem}`));
      }
      expect(problems).toEqual([]);
    });
  }

  for (const brand of ['chnu', 'neutral']) {
    for (const scheme of ['light', 'dark'] as const) {
      for (const group of remainingScreens()) {
        test(`ac7_3 the ${groupName(group)} screens pass axe in the ${brand} brand, ${scheme}`, async ({
          page,
        }) => {
          if (brand === 'neutral') {
            await page.route('**/brand/brand.json', (route) =>
              route.fulfill({ json: neutralBrand }),
            );
          }
          await page.emulateMedia({ colorScheme: scheme });
          await enter(page, group);

          const problems: string[] = [];
          for (const screen of group.routes) {
            await open(page, screen);
            await expect(page.locator('html')).toHaveClass(new RegExp(`brand-${brand}`));
            problems.push(...(await seriousViolations(page)).map((found) => `${screen}: ${found}`));
          }
          expect(problems).toEqual([]);
        });
      }
    }
  }
});
