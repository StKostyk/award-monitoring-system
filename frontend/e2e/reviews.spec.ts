import { Browser, Page, expect, test } from './fixtures';

import {
  expireOpenRequests,
  FRESH_PASSWORD,
  freshEmployee,
  openNewAward,
  pastDay,
  seriousViolations,
  settled,
  signedInAs,
  sql,
  submitWithoutDocuments,
  toggleLanguage,
  uniqueToken,
} from './helpers';

/** A faculty without seed reviewers or awards, so the queue holds only what this spec submits. */
const FACULTY = 5;
const DEPARTMENT = 41;
/** A national category: a faculty secretary's approval passes it on. */
const NATIONAL = 13;
/** A university category: any reviewing level approves it for good. */
const UNIVERSITY = 21;

function grant(email: string, role: string, lastName: string): void {
  sql(
    `insert into user_roles (user_id, organization_id, role_type) select user_id, ${FACULTY}, '${role}' from users where email_address = '${email}'`,
  );
  sql(`update users set last_name = '${lastName}' where email_address = '${email}'`);
}

function user(email: string): string {
  return `(select user_id from users where email_address = '${email}')`;
}

async function submittedBy(
  browser: Browser,
  owner: string,
  title: string,
  category = NATIONAL,
): Promise<string> {
  const page = await signedInAs(browser, owner, FRESH_PASSWORD);
  await openNewAward(page);
  await page.getByTestId('award-title-uk').fill(title);
  await page.getByTestId('award-category').click();
  await page.getByTestId(`category-option-${category}`).click();
  await page.getByTestId('award-organization').fill('Міністерство освіти і науки України');
  await page.getByTestId('award-date').fill(pastDay());
  await submitWithoutDocuments(page);
  const submitted = page.getByTestId('award-submitted-name');
  const duplicate = page.getByTestId('duplicate-confirm');
  await expect(submitted.or(duplicate)).toBeVisible();
  if (await duplicate.isVisible()) {
    await duplicate.click();
  }
  await expect(submitted).toContainText(title);
  await page.context().close();
  return sql(`select award_id from awards where title_uk = '${title}'`);
}

async function openAward(page: Page, id: string): Promise<void> {
  const item = page.waitForResponse((response) =>
    response.url().endsWith(`/awards/${id}/reviewer`),
  );
  await page.goto(`/awards/${id}`);
  await item;
}

const SECOND_SURNAME = `Друга ${Array.from({ length: 5 }, () => 'абвгдежзиклмнопрстуф'[Math.floor(Math.random() * 20)]).join('')}`;
const SECOND_NAME = `Ірина ${SECOND_SURNAME}`;

test.describe('reviewer queue', () => {
  let first: string;
  let second: string;
  let dean: string;
  let owner: string;

  test.beforeAll(async ({ browser }) => {
    owner = await freshEmployee(browser, 'reviewowner');
    first = await freshEmployee(browser, 'reviewer1');
    second = await freshEmployee(browser, 'reviewer2');
    dean = await freshEmployee(browser, 'reviewdean');
    sql(`update users set organization_id = ${DEPARTMENT} where user_id = ${user(owner)}`);
    sql(`update user_roles set organization_id = ${DEPARTMENT} where user_id = ${user(owner)}`);
    grant(first, 'FACULTY_SECRETARY', 'Перша');
    grant(second, 'FACULTY_SECRETARY', SECOND_SURNAME);
    grant(dean, 'DEAN', 'Деканова');
  });

  test.afterAll(() => {
    expireOpenRequests(`u.email_address = '${owner}'`);
    sql(
      `delete from user_roles where organization_id = ${FACULTY} and user_id in (${user(first)}, ${user(second)}, ${user(dean)})`,
    );
  });

  test('ac1_10 ac1_11 two secretaries claim, conflict, hand over and a dean takes over', async ({
    browser,
  }) => {
    const title = `Грамота на розгляд ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const one = await signedInAs(browser, first, FRESH_PASSWORD);
    const two = await signedInAs(browser, second, FRESH_PASSWORD);

    await one.getByTestId('nav-reviews').click();
    await expect(one).toHaveURL(/\/reviews$/);
    await one.getByTestId('review-tab-unassigned').click();
    const row = one.getByTestId('review-item').filter({ hasText: title });
    await expect(row).toContainText('Ірина Нова');
    await expect(row.getByTestId('review-reviewer')).toHaveCount(0);
    expect(await seriousViolations(one)).toEqual([]);
    await row.getByTestId('review-title').click();
    await expect(one).toHaveURL(new RegExp(`/reviews\\?.*request=${id}`));
    await expect(one.getByTestId('queue-open')).toHaveText(title);
    await one.getByTestId('queue-open').click();
    await expect(one).toHaveURL(new RegExp(`/awards/${id}$`));
    await expect(one.getByTestId('review-panel-reviewer')).toHaveText('Ще ніхто не взяв у роботу');

    await openAward(two, id);
    await one.getByTestId('review-more').click();
    await one.getByTestId('review-claim').click();
    await expect(one.getByTestId('review-panel-reviewer')).toHaveText('Ірина Перша');
    expect(await seriousViolations(one)).toEqual([]);

    await two.getByTestId('review-more').click();
    await two.getByTestId('review-claim').click();
    await expect(two.getByTestId('review-panel-notice')).toHaveText(
      'Нагороду вже взяв у роботу Ірина Перша',
    );
    await expect(two.getByTestId('review-panel-reviewer')).toHaveText('Ірина Перша');
    await expect(two.getByTestId('review-take-over')).toHaveCount(0);

    await one.getByTestId('review-more').click();
    await one.getByTestId('review-hand-over').click();
    await one.getByRole('radio', { name: SECOND_NAME }).check();
    await one.getByTestId('hand-over-confirm').click();
    await expect(one.getByTestId('review-panel-reviewer')).toHaveText(SECOND_NAME);

    await two.getByTestId('nav-reviews').click();
    await two.getByTestId('review-tab-me').click();
    await expect(two.getByTestId('review-item').filter({ hasText: title })).toBeVisible();

    const head = await signedInAs(browser, dean, FRESH_PASSWORD);
    await openAward(head, id);
    await head.getByTestId('review-take-over').click();
    await expect(head.getByRole('dialog')).toContainText(SECOND_NAME);
    await head.getByTestId('confirm-accept').click();
    await expect(head.getByTestId('review-panel-reviewer')).toHaveText('Ірина Деканова');
    expect(
      sql(
        `select string_agg(action_type, ',' order by log_id) from audit_logs where entity_id = ${id} and action_type like 'REVIEW_%'`,
      ),
    ).toBe('REVIEW_CLAIMED,REVIEW_HANDED_OVER,REVIEW_TAKEN_OVER');
  });

  test('ac1 ac2 ac3 a peer takes over an overdue award and a dean is not offered the escalation', async ({
    browser,
  }) => {
    const title = `Грамота прострочена ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const one = await signedInAs(browser, first, FRESH_PASSWORD);
    await openAward(one, id);
    await one.getByTestId('review-more').click();
    await one.getByTestId('review-claim').click();
    await expect(one.getByTestId('review-panel-reviewer')).toHaveText('Ірина Перша');

    const two = await signedInAs(browser, second, FRESH_PASSWORD);
    await openAward(two, id);
    await expect(two.getByTestId('review-take-over')).toHaveCount(0);

    sql(`update award_requests set deadline = now() - interval '1 minute' where award_id = ${id}`);
    await openAward(two, id);
    await two.getByTestId('review-take-over').click();
    await expect(two.getByRole('dialog')).toContainText('Ірина Перша');
    await two.getByTestId('confirm-accept').click();
    await expect(two.getByTestId('review-panel-reviewer')).toHaveText(SECOND_NAME);
    await two.getByTestId('review-more').click();
    await expect(two.getByTestId('review-escalate')).toBeVisible();
    await two.keyboard.press('Escape');

    const head = await signedInAs(browser, dean, FRESH_PASSWORD);
    await openAward(head, id);
    await head.getByTestId('review-take-over').click();
    await head.getByTestId('confirm-accept').click();
    await expect(head.getByTestId('review-panel-reviewer')).toHaveText('Ірина Деканова');
    await expect(head.getByTestId('review-approve')).toBeVisible();
    await head.getByTestId('review-more').click();
    await expect(head.getByTestId('review-correct')).toBeVisible();
    await expect(head.getByTestId('review-escalate')).toHaveCount(0);
  });

  test('ac1_13 the queue and panel work in English at 360 px', async ({ browser }) => {
    const title = `Грамота для англійської ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await page.setViewportSize({ width: 360, height: 780 });
    await toggleLanguage(page);

    await page.goto('/reviews');
    await expect(page.getByTestId('review-tab-unassigned')).toHaveText('Unassigned');
    await expect(page.getByTestId('review-queue')).toBeHidden();
    const card = page.getByTestId('review-item').filter({ hasText: title });
    await expect(card.getByTestId('review-level')).toHaveText('Faculty secretary');
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
      360,
    );
    expect(await seriousViolations(page)).toEqual([]);

    await card.getByTestId('review-title').click();
    await expect(page.getByTestId('review-rows')).toBeHidden();
    await expect(page.getByTestId('queue-open')).toHaveText(title);
    await page.getByTestId('queue-open').click();
    await expect(page.getByTestId('review-panel')).toContainText('Nobody has claimed it yet');
    await page.getByTestId('review-more').click();
    await page.getByTestId('review-claim').click();
    await expect(page.getByTestId('review-panel-notice')).toHaveText(
      'You are now reviewing this award.',
    );
    await page.getByTestId('review-more').click();
    await page.getByTestId('review-release').click();
    await expect(page.getByTestId('review-panel-notice')).toHaveText(
      'The award is back in the queue.',
    );
    expect(await seriousViolations(page)).toEqual([]);
    expect(sql(`select status from award_requests where award_id = ${id}`)).toBe('SUBMITTED');
  });

  test('9_2_20 ac1 ac2 the whole row opens the award and its checkbox only ticks it', async ({
    browser,
  }) => {
    const title = `Грамота для рядка ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await page.setViewportSize({ width: 1280, height: 900 });
    await page.goto('/reviews');
    const row = page.getByTestId('review-item').filter({ hasText: title });
    await expect(row).toBeVisible();
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);

    await row.getByRole('checkbox').click();
    await expect(row.getByRole('checkbox')).toBeChecked();
    await expect(page.locator(`[data-testid=queue-selected][data-award="${id}"]`)).toHaveCount(0);

    await row.scrollIntoViewIfNeeded();
    await settled(page);
    const box = await row.boundingBox();
    await page.mouse.click(box!.x + 2, box!.y + box!.height / 2);
    await expect(page.getByTestId('queue-selected')).toHaveAttribute('data-award', id);
    await expect(row.getByRole('checkbox')).toBeChecked();
    await page.context().close();
  });

  test('9_2_21 ac1 ac2 ac3 one main action on Reviews, approve and return on the award', async ({
    browser,
  }) => {
    const title = `Грамота з меню дій ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await page.setViewportSize({ width: 1280, height: 900 });

    await page.goto(`/reviews?request=${id}`);
    await expect(page.getByTestId('queue-open')).toHaveText(title);
    await expect(page.locator('.queue__actions > button')).toHaveCount(2);
    await page.getByTestId('queue-more').click();
    await expect(page.getByRole('menuitem')).toHaveCount(4);
    await page.keyboard.press('Escape');

    await openAward(page, id);
    const header = page.locator('app-page-header');
    await expect(header.getByTestId('page-heading')).toHaveText(title);
    await expect(header.getByTestId('award-detail-status')).toBeVisible();
    await expect(page.getByTestId('review-decisions').locator(':scope > button')).toHaveText([
      'Затвердити',
      'Повернути на доопрацювання',
      'Інші дії',
    ]);
    await page.getByTestId('review-more').click();
    await expect(page.getByTestId('review-reject')).toBeVisible();
    await expect(page.getByTestId('review-correct')).toBeVisible();
    await page.keyboard.press('Escape');
    expect(await seriousViolations(page)).toEqual([]);
    await page.context().close();
  });

  test('ac2_4 ac2_11 a returned award goes back to its owner with the comment', async ({
    browser,
  }) => {
    const title = `Грамота на доопрацювання ${uniqueToken()}`;
    const comment = 'Додайте номер і дату наказу';
    const id = await submittedBy(browser, owner, title, UNIVERSITY);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await openAward(page, id);

    await page.getByTestId('review-return').click();
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByTestId('decision-title')).toHaveText('Повернути на доопрацювання');
    await dialog.getByTestId('decision-confirm').click();
    await expect(dialog).toContainText('Вкажіть, що потрібно виправити');
    await dialog.getByTestId('decision-comment').fill(comment);
    expect(await seriousViolations(page)).toEqual([]);
    await dialog.getByTestId('decision-confirm').click();

    await expect(page).toHaveURL(/\/reviews$/);
    await expect(page.getByTestId('reviews-notice')).toHaveText(
      'Нагороду повернуто на доопрацювання.',
    );
    const mine = await signedInAs(browser, owner, FRESH_PASSWORD);
    await mine.goto(`/awards/${id}`);
    await expect(mine.getByTestId('award-detail-status')).toHaveText('Чернетка');
    expect(sql(`select status from award_requests where award_id = ${id}`)).toBe('RETURNED');
    expect(
      sql(
        `select comments from review_decisions where request_id = (select request_id from award_requests where award_id = ${id})`,
      ),
    ).toBe(comment);

    await expect(mine.getByTestId('award-remove')).toHaveCount(0);
    await mine.getByTestId('award-edit').click();
    await expect(mine.getByTestId('award-returned')).toHaveText(
      `Рецензент повернув нагороду на доопрацювання: ${comment}`,
    );
    await expect(mine.getByTestId('award-remove')).toHaveCount(0);
    expect(await seriousViolations(mine)).toEqual([]);
    await submitWithoutDocuments(mine);
    await expect(mine.getByTestId('award-submitted-name')).toContainText(title);
    await mine.goto(`/awards/${id}`);
    await expect(mine.getByTestId('award-status-submitted')).toHaveText('Подано повторно');
    expect(
      sql(`select status || ' ' || current_level from award_requests where award_id = ${id}`),
    ).toBe('SUBMITTED FACULTY_SECRETARY');
  });

  test('9_2_9 ac1 ac3 ac4 a returned award waits in the in-rework tab with who, when and why', async ({
    browser,
  }) => {
    sql(
      `update award_requests r set status = 'EXPIRED', completed_at = now() from awards a
       where a.award_id = r.award_id and r.status = 'RETURNED' and r.updated_at < now() - interval '1 hour'
       and a.organization_id in (select org_id from organizations where org_id = ${FACULTY} or parent_org_id = ${FACULTY})`,
    );
    const title = `Грамота у доопрацюванні ${uniqueToken()}`;
    const comment = 'Додайте скан наказу';
    const id = await submittedBy(browser, owner, title, UNIVERSITY);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await openAward(page, id);
    await page.getByTestId('review-return').click();
    const dialog = page.getByRole('dialog');
    await dialog.getByTestId('decision-comment').fill(comment);
    await dialog.getByTestId('decision-confirm').click();
    await expect(page).toHaveURL(/\/reviews$/);

    await expect(page.getByTestId('review-tab-rework-count')).not.toHaveText('');
    await page.getByTestId('review-tab-rework').click();
    await expect(page).toHaveURL(/tab=rework/);
    const row = page.locator(`[data-testid="rework-item"][data-award="${id}"]`);
    await row.click();
    const card = page.getByTestId('rework-card');
    await expect(card).toContainText(title);
    await expect(page.getByTestId('rework-card-returned-by')).toContainText('Перша');
    await expect(page.getByTestId('rework-card-reason')).toHaveText(comment);
    await expect(page.getByTestId('rework-card-days')).toHaveText('0 дн.');
    await expect(card.getByRole('button')).toHaveCount(0);
    await expect(page.getByTestId('review-rows')).toHaveCount(0);

    await page.setViewportSize({ width: 360, height: 800 });
    await expect(page.getByTestId('rework-back')).toBeVisible();
    const width = await page.evaluate(() => document.documentElement.scrollWidth);
    expect(width).toBeLessThanOrEqual(360);
    expect(await seriousViolations(page)).toEqual([]);
    await page.context().close();
  });

  test('ac4_2 ac4_3 a conflict keeps the dialog and the comment, which survives a reload', async ({
    browser,
  }) => {
    const title = `Грамота з конфліктом ${uniqueToken()}`;
    const comment = 'Додайте скан наказу';
    const id = await submittedBy(browser, owner, title, UNIVERSITY);
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    const decisions = `**/api/v1/awards/${id}/decisions`;
    await page.route(decisions, (route) =>
      route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          type: 'urn:awards:problem:request-claimed',
          status: 409,
          reviewer: { id: 1, name: 'Олена Коваль', email: 'kovalh@chnu.edu.ua' },
        }),
      }),
    );
    await openAward(page, id);

    await page.getByTestId('review-return').click();
    const dialog = page.getByRole('dialog');
    await dialog.getByTestId('decision-comment').fill(comment);
    await dialog.getByTestId('decision-confirm').click();
    await expect(dialog.getByTestId('decision-error')).toHaveText(
      'Нагороду вже взяв у роботу Олена Коваль',
    );
    await expect(dialog.getByTestId('decision-comment')).toHaveValue(comment);
    await expect(dialog.getByTestId('decision-confirm')).toBeFocused();
    expect(await seriousViolations(page)).toEqual([]);

    await page.unroute(decisions);
    await openAward(page, id);
    await page.getByTestId('review-return').click();
    await expect(dialog.getByTestId('decision-comment')).toHaveValue(comment);
    await dialog.getByTestId('decision-confirm').click();
    await expect(page).toHaveURL(/\/reviews$/);
    expect(
      sql(
        `select comments from review_decisions where request_id = (select request_id from award_requests where award_id = ${id})`,
      ),
    ).toBe(comment);

    expect(
      await page.evaluate(() =>
        Object.keys(sessionStorage).filter((key) => key.startsWith('awards.decision-draft')),
      ),
    ).toEqual([]);
  });

  test('ac3_1 ac3_6 the owner withdraws an unclaimed award and edits it', async ({ browser }) => {
    const title = `Грамота для відкликання ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title, UNIVERSITY);
    const mine = await signedInAs(browser, owner, FRESH_PASSWORD);
    await mine.goto(`/awards/${id}`);

    await mine.getByTestId('award-withdraw').click();
    await expect(mine.getByRole('dialog')).toContainText('Вона знову стане чернеткою.');
    expect(await seriousViolations(mine)).toEqual([]);
    await mine.getByTestId('confirm-accept').click();

    await expect(mine).toHaveURL(new RegExp(`/awards/${id}/edit$`));
    await expect(mine.getByTestId('award-title-uk')).toHaveValue(title);
    await expect(mine.getByTestId('award-returned')).toHaveCount(0);
    expect(sql(`select status from award_requests where award_id = ${id}`)).toBe('WITHDRAWN');
    expect(
      sql(
        `select count(*) from audit_logs where entity_id = ${id} and action_type = 'AWARD_WITHDRAWN'`,
      ),
    ).toBe('1');
  });

  test('ac3_2 ac3_6 a claimed award cannot be withdrawn', async ({ browser }) => {
    const title = `Грамота, взята в роботу ${uniqueToken()}`;
    const id = await submittedBy(browser, owner, title, UNIVERSITY);
    const mine = await signedInAs(browser, owner, FRESH_PASSWORD);
    await mine.goto(`/awards/${id}`);
    await expect(mine.getByTestId('award-withdraw')).toBeVisible();

    sql(
      `update award_requests set status = 'IN_REVIEW', current_reviewer_id = ${user(first)} where award_id = ${id}`,
    );
    await mine.getByTestId('award-withdraw').click();
    await mine.getByTestId('confirm-accept').click();

    await expect(mine.getByTestId('award-detail-notice')).toHaveText(
      'Нагороду вже розглядає рецензент, відкликати її не можна.',
    );
    await expect(mine.getByTestId('award-withdraw')).toHaveCount(0);
    expect(sql(`select status from award_requests where award_id = ${id}`)).toBe('IN_REVIEW');
  });

  test('ac2_2 ac2_5 ac2_11 a secretary passes a national award on and a dean approves another', async ({
    browser,
  }) => {
    const national = await submittedBy(browser, owner, `Відзнака МОН ${uniqueToken()}`);
    const university = await submittedBy(
      browser,
      owner,
      `Університетська грамота ${uniqueToken()}`,
      UNIVERSITY,
    );
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await openAward(page, national);

    await page.getByTestId('review-more').click();
    await page.getByTestId('review-escalate').click();
    await expect(page.getByRole('dialog').getByTestId('decision-title')).toHaveText(
      'Передати декану',
    );
    await page.getByTestId('decision-comment').fill('Національний рівень');
    await page.getByTestId('decision-confirm').click();
    await expect(page.getByTestId('award-detail-decision')).toHaveText('Передано декану.');
    await expect(page.getByTestId('award-status-decision')).toContainText('Ірина Перша');
    await expect(page.getByTestId('award-status-comment')).toHaveText('Національний рівень');
    expect(
      sql(`select status || ':' || current_level from award_requests where award_id = ${national}`),
    ).toBe('ESCALATED:DEAN');

    const head = await signedInAs(browser, dean, FRESH_PASSWORD);
    await openAward(head, university);
    await head.getByTestId('review-approve').click();
    await expect(head.getByTestId('decision-verified')).toHaveCount(0);
    await head.getByTestId('decision-confirm').click();
    await expect(head.getByTestId('award-detail-decision')).toHaveText('Нагороду затверджено.');
    await expect(head.getByTestId('review-panel')).toHaveCount(0);
    await expect(head.getByTestId('award-status-completed')).toBeVisible();
    expect(await seriousViolations(head)).toEqual([]);
    expect(sql(`select status from awards where award_id = ${university}`)).toBe('APPROVED');
  });

  test('ac4_6 ac4_7 ac4_8 a batch return with a template skips the award a colleague holds', async ({
    browser,
  }) => {
    const token = uniqueToken();
    const titles = ['перша', 'друга', 'третя'].map((word) => `Пакетна грамота ${word} ${token}`);
    const ids: string[] = [];
    for (const title of titles) {
      ids.push(await submittedBy(browser, owner, title));
    }
    sql(
      `update award_requests set status = 'IN_REVIEW', current_reviewer_id = ${user(second)} where award_id = ${ids[1]}`,
    );
    const page = await signedInAs(browser, first, FRESH_PASSWORD);
    await toggleLanguage(page);
    await page.goto('/reviews');
    await page.getByTestId('review-tab-all').click();
    const rows = titles.map((title) => page.getByTestId('review-item').filter({ hasText: title }));
    await expect(rows[2]).toBeVisible();
    await expect(page.getByTestId('reviews-loading')).toHaveCount(0);

    await rows[0].getByRole('checkbox').focus();
    await page.keyboard.press('Space');
    await expect(rows[0].getByRole('checkbox')).toBeChecked();
    await expect(page.getByTestId('batch-selected')).toHaveText('Selected: 1');
    await rows[1].getByRole('checkbox').check();
    await rows[2].getByRole('checkbox').check();
    await expect(page.getByTestId('batch-selected')).toHaveText('Selected: 3');
    await expect(page.getByTestId('batch-approve')).toHaveText('Approve (3)');
    await page.getByTestId('batch-more').click();
    await expect(page.getByTestId('batch-escalate')).toHaveText('Pass to the dean');
    await page.keyboard.press('Escape');
    expect(await seriousViolations(page)).toEqual([]);

    await page.getByTestId('batch-more').focus();
    await page.keyboard.press('Enter');
    await expect(page.getByTestId('batch-return')).toBeFocused();
    await page.keyboard.press('Enter');
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByTestId('decision-count')).toHaveText('Awards: 3');
    await dialog.getByTestId('decision-template').click();
    await page.getByRole('option', { name: 'Certificate scan missing' }).click();
    await expect(dialog.getByTestId('decision-comment')).toHaveValue(
      /attach a scan of the certificate/,
    );
    await dialog.getByTestId('decision-comment').fill('Please attach a scan of the certificate.');
    expect(await seriousViolations(page)).toEqual([]);
    await dialog.getByTestId('decision-confirm').click();

    await expect(page.getByTestId('batch-done')).toHaveText('Processed: 2 of 3');
    const failed = page.getByTestId('batch-failed');
    await expect(failed).toHaveCount(1);
    await expect(failed).toContainText(titles[1]);
    await expect(failed.getByTestId('batch-reason')).toHaveText('Claimed by another reviewer');
    await expect(failed.getByRole('link')).toHaveAttribute('href', `/awards/${ids[1]}`);
    await expect(rows[0]).toHaveCount(0);
    await expect(rows[2]).toHaveCount(0);
    await expect(page.getByTestId('batch-selected')).toHaveText('Selected: 1');
    expect(await seriousViolations(page)).toEqual([]);
    expect(
      sql(
        `select string_agg(status, ',' order by award_id) from award_requests where award_id in (${ids.join(',')})`,
      ),
    ).toBe('RETURNED,IN_REVIEW,RETURNED');
    expect(
      sql(
        `select new_values->>'done' || '/' || (new_values->>'failed') from audit_logs where action_type = 'REVIEW_BATCH' and user_id = ${user(first)} order by log_id desc limit 1`,
      ),
    ).toBe('2/1');
  });
});
