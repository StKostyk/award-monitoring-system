import { Browser, Page, expect, test } from './fixtures';

import {
  FRESH_PASSWORD,
  SEED,
  expireOpenRequests,
  freshEmployee,
  openNewAward,
  pastDay,
  seriousViolations,
  signedIn,
  signedInAs,
  sql,
  submitWithoutDocuments,
  uniqueToken,
  userRow,
} from './helpers';

/** The faculty of the reviewer queue specs, without seed reviewers. */
const FACULTY = 5;
const DEPARTMENT = 41;
/** The faculty of the seed dean, who may revoke its secretary role, and one of its departments. */
const DEAN_FACULTY = 9;
const DEAN_DEPARTMENT = 64;
/** A university category: the faculty secretary's approval is final. */
const UNIVERSITY = 21;
const HOLD = 10_000;

function user(email: string): string {
  return `(select user_id from users where email_address = '${email}')`;
}

function decisions(id: string): number {
  return Number(
    sql(
      `select count(*) from review_decisions d join award_requests r on r.request_id = d.request_id
       where r.award_id = ${id}`,
    ),
  );
}

async function submittedBy(browser: Browser, owner: string, title: string): Promise<string> {
  const page = await signedInAs(browser, owner, FRESH_PASSWORD);
  await openNewAward(page);
  await page.getByTestId('award-title-uk').fill(title);
  await page.getByTestId('award-category').click();
  await page.getByTestId(`category-option-${UNIVERSITY}`).click();
  await page.getByTestId('award-organization').fill('Міністерство освіти і науки України');
  await page.getByTestId('award-date').fill(pastDay());
  await submitWithoutDocuments(page);
  await expect(page.getByTestId('award-submitted-name')).toContainText(title);
  await page.context().close();
  return sql(`select award_id from awards where title_uk = '${title}'`);
}

/**
 * Opens the queue filtered to the owner's department and moves with J, page by page, until the request with the
 * title is selected; the queue lists the oldest deadline first, so a new request is on the last page.
 */
async function selectInQueue(page: Page, title: string, department = DEPARTMENT): Promise<void> {
  await page.goto('/reviews');
  await page.getByTestId('review-filter-unit').press('Enter');
  const unit = sql(`select name_uk from organizations where org_id = ${department}`);
  const filtered = page.waitForResponse((response) =>
    response.url().includes(`organizationId=${department}`),
  );
  await page.getByRole('option', { name: unit, exact: true }).click();
  await filtered;
  await expect(page.getByTestId('reviews-loading')).toHaveCount(0);
  const open = page.getByTestId('queue-open');
  const shown = async () => (await open.textContent())?.trim() ?? '';
  const next = page.locator('.mat-mdc-paginator-navigation-next');
  for (;;) {
    await expect(open).toBeVisible();
    const count = await page.getByTestId('review-item').count();
    for (let step = 0; step < count && (await shown()) !== title; step++) {
      const before = await shown();
      await page.locator('main h1').click();
      await page.keyboard.press('j');
      const moved = await expect
        .poll(shown, { timeout: 2000 })
        .not.toBe(before)
        .then(
          () => true,
          () => false,
        );
      if (!moved) {
        break;
      }
    }
    if ((await shown()) === title || !(await next.isEnabled())) {
      break;
    }
    await next.click();
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);
  }
  await expect(open).toHaveText(title);
}

/** A recognised certificate of the award whose reading names the owner Петренко and reads the award's date. */
function certificate(awardId: string, title: string, issuer: string): string {
  const date = sql(`select award_date from awards where award_id = ${awardId}`);
  const page = {
    featuresVersion: 1,
    source: 'OCR',
    pages: 1,
    angle: 0.3,
    grayRange: 0.85,
    meanConfidence: 0.9,
    lineCount: 20,
  };
  const features = (rule: string, lineConfidence: number, value: string) => ({
    ...page,
    rule,
    lineConfidence,
    length: value.length,
    letterShare: 0.9,
  });
  const reading = JSON.stringify({
    text: `Нагороджується Петренко ${title}`,
    fields: {
      titleUk: { value: title, confidence: 0.93, features: features('FALLBACK', 0.93, title) },
      awardingOrganization: {
        value: issuer,
        confidence: 0.95,
        features: { ...features('FALLBACK', 0.95, issuer), issuerSimilarity: 1 },
      },
      awardDate: {
        value: date,
        confidence: 0.97,
        features: { ...features('ANCHORED', 0.97, date), letterShare: 0, dateComplete: true },
      },
    },
  });
  sql(
    `insert into documents (award_id, file_name, file_type, file_size, storage_bucket, storage_key, uploaded_by,
       document_type, processing_status, confidence_score, parsed_metadata)
     select award_id, 'cert.pdf', 'PDF', 1024, 'awards', 'e2e/check/' || award_id, user_id, 'CERTIFICATE',
       'COMPLETED', 0.93, cast('${reading}' as jsonb) from awards where award_id = ${awardId}`,
  );
  return sql(`select max(document_id) from documents where award_id = ${awardId}`);
}

/** The marks of a document as `field:flag` pairs. */
function flags(documentId: string): string {
  return sql(
    `select string_agg(field || ':' || flagged, ',' order by field) from ocr_field_reviews where document_id = ${documentId}`,
  );
}

async function approveWithKeyboard(page: Page): Promise<void> {
  await page.keyboard.press('a');
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByTestId('decision-title')).toBeVisible();
  await dialog.getByTestId('decision-confirm').click();
  await expect(dialog).toHaveCount(0);
}

test.describe('review queue with checklist, shortcuts and undo', () => {
  let owner: string;
  let reviewer: string;

  test.beforeAll(async ({ browser }) => {
    owner = await freshEmployee(browser, 'queueowner');
    reviewer = await freshEmployee(browser, 'queuereviewer');
    sql(`update users set organization_id = ${DEPARTMENT} where user_id = ${user(owner)}`);
    sql(`update user_roles set organization_id = ${DEPARTMENT} where user_id = ${user(owner)}`);
    sql(
      `insert into user_roles (user_id, organization_id, role_type) select user_id, ${FACULTY}, 'FACULTY_SECRETARY' from users where email_address = '${reviewer}'`,
    );
  });

  test.afterAll(() => {
    expireOpenRequests(`u.email_address = '${owner}'`);
    sql(
      `delete from user_roles where organization_id = ${FACULTY} and user_id = ${user(reviewer)}`,
    );
  });

  test('ac6_1 to ac6_4 a request is checked, approved with A, undone, and sent after the hold', async ({
    browser,
  }) => {
    const title = `Грамота з черги ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await selectInQueue(page, title);
    await expect(page.getByTestId('queue-left')).toContainText(/Залишилось: \d+/);
    await expect(page.getByTestId('queue-checklist')).toContainText('Документ читається');
    await expect(page.getByTestId('queue-shortcuts')).toContainText('J / K');
    await page.getByTestId('queue-check-readable').click();
    expect(await seriousViolations(page)).toEqual([]);

    await page.getByTestId('queue-check-readable').locator('input').focus();
    await approveWithKeyboard(page);
    const snackBar = page.locator('mat-snack-bar-container');
    await expect(snackBar).toContainText('Рішення збережено');
    await expect(page.getByTestId('review-item').filter({ hasText: title })).toHaveCount(0);
    expect(decisions(id)).toBe(0);
    await snackBar.getByRole('button', { name: 'Скасувати' }).click();
    await expect(page.getByTestId('review-item').filter({ hasText: title })).toHaveCount(1);
    await page.waitForTimeout(HOLD + 1000);
    expect(decisions(id)).toBe(0);

    await selectInQueue(page, title);
    await page.locator('main h1').click();
    await approveWithKeyboard(page);
    await page.waitForTimeout(HOLD - 2000);
    expect(decisions(id)).toBe(0);
    await expect.poll(() => decisions(id), { timeout: 8000 }).toBe(1);
    expect(sql(`select status from awards where award_id = ${id}`)).toBe('APPROVED');

    await page.goto(`/reviews?request=${id}`);
    await expect(page.getByTestId('queue-not-waiting')).toBeVisible();
    await expect(page.getByTestId('queue-state')).toHaveText('Затверджено');
    await expect(page.getByTestId('queue-approve')).toHaveCount(0);
    await page.context().close();
  });

  test('ac5_1 ac5_2 the pane keeps the selection in the url and hands the request over', async ({
    browser,
  }) => {
    const title = `Лист з черги ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await page.goto(`/reviews?request=${id}`);
    await expect(page.getByTestId('queue-open')).toHaveText(title);
    await expect(page.getByTestId('queue-level')).toHaveText('Секретар факультету');
    await expect(page.getByTestId('award-status-panel')).toBeVisible();
    await expect(page.getByTestId('queue-escalate')).toBeVisible();
    const rows = await page.getByTestId('review-rows').boundingBox();
    const pane = await page.getByTestId('review-queue').boundingBox();
    expect(pane?.x ?? 0).toBeGreaterThan((rows?.x ?? 0) + (rows?.width ?? 0));
    await page.reload();
    await expect(page.getByTestId('queue-open')).toHaveText(title);
    expect(await seriousViolations(page)).toEqual([]);

    await page.getByTestId('queue-hand-over').click();
    await expect(page.getByRole('dialog')).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog')).toHaveCount(0);
    expect(
      sql(
        `select count(*) from award_requests where award_id = ${id} and current_reviewer_id is not null`,
      ),
    ).toBe('0');
    await page.context().close();
  });

  test('ac3_5 the queue shows the document check, filters and orders by it and keeps both in the url', async ({
    browser,
  }) => {
    const token = uniqueToken();
    const matches = await submittedBy(browser, owner, `Збіг з документом ${token}`);
    const check = await submittedBy(browser, owner, `Поля до перевірки ${token}`);
    sql(
      `update awards set document_check = 'MATCHES', document_confidence = 0.95 where award_id = ${matches}`,
    );
    sql(
      `update awards set document_check = 'CHECK', document_confidence = 0.4 where award_id = ${check}`,
    );
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await page.goto('/reviews?check=CHECK&order=check');
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);
    const rows = page.getByTestId('review-item');
    await expect(rows).toHaveCount(1);
    await expect(rows.first().getByTestId('review-title')).toContainText(token);
    await expect(rows.first().getByTestId('review-check')).toHaveText('Перевірте поля');
    await expect(page.getByTestId('review-order-check')).toHaveClass(/mat-button-toggle-checked/);

    await page.getByTestId('review-filter-check').click();
    await page.getByRole('option', { name: 'Збігається з документом', exact: true }).click();
    await expect(page).toHaveURL(/check=MATCHES/);
    await page.reload();
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);
    await expect(page.getByTestId('review-filter-check')).toContainText('Збігається з документом');
    await expect(page.getByTestId('review-order-check')).toHaveClass(/mat-button-toggle-checked/);
    await expect(rows.filter({ hasText: token }).getByTestId('review-check')).toHaveText(
      'Збігається з документом',
    );
    expect(await seriousViolations(page)).toEqual([]);
    await page.context().close();
  });

  test('ac4_3 ac4_4 the pane compares the fields with the document and keeps the reviewer marks', async ({
    browser,
  }) => {
    const title = `Грамота з документом ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const differing = await submittedBy(browser, owner, `${title} інша`);
    sql(`update users set last_name = 'Петренко' where user_id = ${user(owner)}`);
    certificate(id, title, 'Міністерство освіти і науки України');
    const document = certificate(differing, `${title} інша`, 'Чернівецька міська рада');
    sql(
      `insert into ocr_risk_thresholds (threshold, epsilon, delta, source, units, errors, curve)
       values (0.70, 0.02, 0.10, 'MARKS', 200, 0, '[]')`,
    );
    sql(
      `update awards set document_check = 'MATCHES', document_confidence = 0.93 where award_id = ${id}`,
    );
    sql(
      `update awards set document_check = 'CHECK', document_confidence = 0.81 where award_id = ${differing}`,
    );
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await page.goto(`/reviews?request=${id}`);
    const panel = page.getByTestId('document-check');
    await expect(panel).toContainText('Перевірка документа');
    const rows = panel.getByTestId('document-check-field');
    await expect(rows).toHaveCount(3);
    for (const row of await rows.all()) {
      await expect(row.getByTestId('document-check-result')).toContainText('✓ збігається');
    }
    await expect(rows.first()).toContainText(
      /Імовірність правильного розпізнавання · (9\d|100)\s%/,
    );
    await expect(panel.getByTestId('document-check-recipient')).toContainText(
      'Ім’я отримувача є в документі',
    );
    await expect(page.getByTestId('queue-check-match').locator('input')).toBeChecked();

    await page.goto(`/reviews?request=${differing}`);
    const organization = page.locator(
      '[data-testid="document-check-field"][data-field="awardingOrganization"]',
    );
    await expect(organization.getByTestId('document-check-result')).toContainText(
      '≠ інакше в документі',
    );
    await expect(organization.locator('mark')).toHaveText('Чернівецька міська рада');
    await expect(page.getByTestId('queue-check-match').locator('input')).not.toBeChecked();
    expect(await seriousViolations(page)).toEqual([]);

    const saved = page.waitForResponse((response) => response.url().endsWith('/field-flags'));
    await organization.getByTestId('document-check-mark').locator('input').check();
    expect((await saved).status()).toBe(200);
    expect(flags(document)).toBe('awardingOrganization:true');
    await page.reload();
    await expect(
      page
        .locator('[data-testid="document-check-field"][data-field="awardingOrganization"]')
        .getByTestId('document-check-mark')
        .locator('input'),
    ).toBeChecked();
    await page.context().close();
  });

  test('ac5_1 ac5_2 ac5_3 3.4 ac5_5 matching awards are approved together with their documents verified', async ({
    browser,
  }) => {
    const token = uniqueToken();
    const kept = await submittedBy(browser, owner, `Пакет збіг ${token}`);
    const changed = await submittedBy(browser, owner, `Пакет змінено ${token}`);
    sql(`update users set last_name = 'Петренко' where user_id = ${user(owner)}`);
    const keptDocument = certificate(
      kept,
      `Пакет збіг ${token}`,
      'Міністерство освіти і науки України',
    );
    const changedDocument = certificate(
      changed,
      `Пакет змінено ${token}`,
      'Міністерство освіти і науки України',
    );
    sql(
      `update awards set document_check = case when award_id in (${kept}, ${changed}) then 'MATCHES' end
       where user_id = ${user(owner)}`,
    );
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await page.goto('/reviews?check=MATCHES');
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);
    await expect(page.getByTestId('review-item').filter({ hasText: token })).toHaveCount(2);
    sql(`update awards set document_check = 'CHECK' where award_id = ${changed}`);
    sql(
      `insert into ocr_risk_thresholds (threshold, epsilon, delta, source, units, errors, curve)
       values (0.99, 0.02, 0.10, 'MARKS', 200, 0, '[]')`,
    );
    await page.getByTestId('batch-select-all').locator('input').check();
    await page.getByTestId('batch-approve').click();
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByTestId('decision-verified').locator('input')).toBeChecked();
    await expect(dialog.getByTestId('decision-bound')).toHaveText(
      'Нагород, що збігаються з документом і містять помилку, не більше 2 % від усіх перевірених, з імовірністю 90 %',
    );
    await dialog.getByTestId('decision-confirm').click();

    await expect(page.getByTestId('batch-done')).toBeVisible();
    await expect(page.getByTestId('batch-failed').filter({ hasText: token })).toHaveCount(0);
    const notes = page.getByTestId('batch-note');
    await expect(notes).toHaveCount(1);
    await expect(notes).toContainText(`Пакет змінено ${token}`);
    await expect(notes).toContainText('Перевірка документа змінилася');
    expect(
      sql(
        `select string_agg(processing_status, ',' order by document_id) from documents
         where document_id in (${keptDocument}, ${changedDocument})`,
      ),
    ).toBe('VERIFIED,VERIFIED');
    expect(await seriousViolations(page)).toEqual([]);
    await page.context().close();
  });

  test('edge a request closed elsewhere leaves the selection on the next refresh with a snack bar', async ({
    browser,
  }) => {
    const title = `Відзнака з черги ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await selectInQueue(page, title);
    await page
      .getByTestId('review-item')
      .filter({ hasText: title })
      .getByTestId('review-title')
      .click();
    await expect(page).toHaveURL(new RegExp(`request=${id}`));
    expireOpenRequests(`a.award_id = ${id}`);

    await page.getByTestId('review-tab-me').click();

    await expect(page.locator('mat-snack-bar-container')).toContainText(
      'Цього запиту більше немає в черзі.',
    );
    await expect(page).not.toHaveURL(/request=/);
    await expect(page.getByTestId('review-item').filter({ hasText: title })).toHaveCount(0);
    await page.context().close();
  });

  test('ac6_5 moving to another page sends the held decision at once', async ({ browser }) => {
    const title = `Подяка з черги ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await selectInQueue(page, title);
    await page.locator('main h1').click();
    await approveWithKeyboard(page);
    await page.getByTestId('nav-awards').click();

    await expect.poll(() => decisions(id), { timeout: 4000 }).toBe(1);
    await page.context().close();
  });

  test('ac6_6 a request changed during the hold comes back with the message', async ({
    browser,
  }) => {
    const title = `Диплом з черги ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);

    await selectInQueue(page, title);
    await page.locator('main h1').click();
    await approveWithKeyboard(page);
    sql(`update award_requests set version = version + 1 where award_id = ${id}`);

    const snackBars = page.locator('mat-snack-bar-container');
    await expect(snackBars.filter({ hasText: 'Дані застаріли, сторінку оновлено' })).toBeVisible({
      timeout: HOLD + 5000,
    });
    await expect(snackBars.filter({ hasText: 'Рішення збережено' })).toHaveCount(0);
    await expect(page.getByTestId('review-item').filter({ hasText: title })).toHaveCount(1);
    expect(decisions(id)).toBe(0);
    await page.context().close();
  });
});

test.describe('held decision when the role is revoked during the hold', () => {
  let owner: string;
  let reviewer: string;

  test.beforeAll(async ({ browser }) => {
    owner = await freshEmployee(browser, 'revokedowner');
    reviewer = await freshEmployee(browser, 'revokedreviewer');
    sql(`update users set organization_id = ${DEAN_DEPARTMENT} where user_id = ${user(owner)}`);
    sql(
      `insert into user_roles (user_id, organization_id, role_type) select user_id, ${DEAN_FACULTY}, 'FACULTY_SECRETARY' from users where email_address = '${reviewer}'`,
    );
  });

  test.afterAll(() => {
    expireOpenRequests(`u.email_address = '${owner}'`);
  });

  test('ac1 the decision lost with the session is named after the next sign-in', async ({
    browser,
  }) => {
    const title = `Грамота відкликаного ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, reviewer, FRESH_PASSWORD);
    const dean = await signedIn(browser, SEED.dean);
    await dean.goto('/admin/users');
    await dean.getByTestId('filter-q').fill(reviewer);
    await userRow(dean, reviewer).click();
    await dean
      .getByRole('listitem')
      .filter({ hasText: 'Секретар факультету' })
      .getByTestId('revoke-role')
      .click();
    await expect(dean.getByTestId('revoke-text')).toContainText('Секретар факультету');

    await selectInQueue(page, title, DEAN_DEPARTMENT);
    await page.locator('main h1').click();
    await approveWithKeyboard(page);
    await dean.getByTestId('revoke-confirm').click();
    await expect(dean.getByTestId('detail-message')).toContainText('Роль відкликано');

    await expect(page).toHaveURL(/localhost:8080\/login/, { timeout: HOLD + 10_000 });
    expect(decisions(id)).toBe(0);
    await page.fill('#username', reviewer);
    await page.fill('#password', FRESH_PASSWORD);
    await page.click('button[type="submit"]');

    await expect(page.locator('mat-snack-bar-container')).toContainText(
      `Рішення не збережено, нагороди: №${id}`,
    );
    await dean.context().close();
    await page.context().close();
  });
});
