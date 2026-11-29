# Feature 9.4: Dashboards and widget layout

> **Epic**: 9 Production hardening (SCRUM-128) · **Tracker**: `docs/epics/EPIC-09-PRODUCTION-HARDENING-STATUS.md`
> **Sprint**: 11 (2026-11-23 to 2026-11-29), started in Sprint 10 · **Points**: 23
> **Status**: Done 2026-11-29 (9 stories, 30 points; every step of §10 run by hand, the last run 2026-11-29 steps 35-41 after 9.4.9)
> **Governing docs**: ADR-014 and ADR-016 (9.3 addenda: tokens, effect components, chart theme), ADR-015 (NgRx per
> feature), ADR-006 addendum (notifications from committed events), `docs/frontend/UI_GUIDELINES.md` §1-8,
> `DATA_DICTIONARY.md` §1.8 `dashboard_preferences` and §5.1 `notifications`, `openapi.yml` `GET /analytics/me`,
> `GET /analytics/units/{id}`, `GET /analytics/university`, `GET|PUT /users/me/dashboard-preferences`,
> `GET /users`, `GET /users/me/export`; Features 5.1, 5.2 and 5.3 (the data behind every widget), 9.1 AC-2.5
> (export budget), 9.3 §2 "Out" and decision D3; the prototype canvas of 2026-11-14 (screens «Нагороди ЧНУ»,
> secretary's day, «Мої нагороди»)

## 1. Problem and personas

Feature 9.3 restyled every screen but kept the 5.1 to 5.3 dashboards as they were: one personal page with six
hideable cards, a dean's analytics page and a rector's page, all built as reports to open, not as a place to land
after sign-in. The sign-in still lands on a short home page with the caller's submissions.

- **Rector and dean** (Prof. Biloskurskyi, Prof. Martynyuk): open the system a few times a month and want to see at
  a glance how the university or the faculty stands this year against last year, what stands out, and who leads.
- **Faculty secretary** (Olena): works the queue daily; wants today's decisions, the departments that have entered
  nothing this year and a way to nudge them, without going through the analytics pages.
- **Employee** (Anastasia): wants her own record in one place — totals, the years, the levels, who can see what —
  and a list she can paste into a CV or a grant application.

All three want the page arranged their way, and the light or dark scheme they picked to follow them to another
browser (9.3 kept it in the browser, decision D3).

## 2. Scope

In (MVP):
- The scheme (system, light, dark) and the widget order and visibility of each dashboard stored on the account.
- A widget kit on the 9.3 tokens and effect components: K1 (number, sparkline, delta), K3 (ticker with border beam),
  T1 (years with annotations), T2 (cumulative race of this year against last year by month), H1 (records), H4
  (typed "did you know" fact), P2 (top people as bars with initials), P6 (focus cards), V3 (level stairs), V6 (level
  treemap). Facts and records are generated in the browser from the analytics responses; no stored text.
- Monthly counts (`byMonth`) added to the unit and university analytics responses for T2 and the year-to-date delta.
- D1 «Зала визнання» (Hall of Fame) for the rector (university) and the dean (faculty).
- D5 «Командний центр» (Command centre) for the faculty secretary and the rector's secretary: today's decisions, the
  first requests of the queue with approve and return, the units without awards, top people, and the "remind head of
  department" mail for a department without awards this year.
- «Мої нагороди» (the 5.1 personal dashboard rebuilt): totals, years, levels as stairs, who sees what, submissions in
  progress, and the CV export (PDF and plain text).
- The home page `/` opens the dashboard of the caller's highest role.

Out:
- Free placement and resizing of widgets on a grid: order and visibility only (the cut planned on 2026-11-14 if time
  is short; it is). Deferred to the icebox.
- The year recap (D6), share card images, server-side generated texts: icebox.
- A head-of-department field on `organizations`: the reminder goes to a colleague the sender picks (§7 deviation 2).
- New analytics numbers beyond `byMonth`: the widgets read what 5.1 to 5.3 already return.
- The report and the unit export of 5.2 and 5.3 stay on `/analytics`; the dashboards link to them.

## 3. Stories

| # | Story | Pts | Parallel | Depends on |
|---|-------|-----|----------|------------|
| 9.4.1 | Scheme and dashboard layout on the account | 5 | no | - |
| 9.4.2 | Widget kit, generated facts and monthly counts | 5 | no | - |
| 9.4.3 | Hall of Fame for the rector and the dean, role home | 3 | no | 9.4.1, 9.4.2 |
| 9.4.4 | «Мої нагороди» with the CV export | 5 | no | 9.4.1, 9.4.2 |
| 9.4.5 | Command centre with the department reminder | 5 | no | 9.4.3 |

Order 9.4.1 → 9.4.2 → 9.4.3 → 9.4.4 → 9.4.5. If the freeze of 2026-11-22 comes first, 9.4.5 follows 2.5.5 and the
demo server waits for it (§11 risk 1).

## 4. Acceptance criteria

### 9.4.1 Scheme and dashboard layout on the account (SCRUM-155)

- **AC-1.1** (Scheme stored) Given a signed-in account, when it picks «Темна» in the toolbar scheme menu, then
  `PUT /users/me/dashboard-preferences` stores `colorScheme` `DARK`, and a sign-in from another browser opens in the
  dark scheme without a light flash after the profile loads.
- **AC-1.2** (Browser value until loaded) Given a stored scheme, when the page loads, then the browser's last value
  applies until the preferences arrive and the stored value replaces it; signed out (sign-in page, public pages) only
  the browser value applies.
- **AC-1.3** (Layout stored) Given a dashboard in edit mode («Налаштувати»), when the account moves a widget by
  dragging or with the move-up and move-down buttons, hides one and presses «Готово», then the order and the hidden
  list of that dashboard are stored in `layouts.<DASHBOARD>` and the next visit shows them; «Скинути» restores the
  default order with nothing hidden.
- **AC-1.4** (Validation) Given a `PUT` with a widget that does not belong to that dashboard, a duplicate in `order`
  or `hidden`, an unknown dashboard key or an unknown scheme, then 400 `invalid-parameter` naming the field
  (`layouts.HALL_OF_FAME.order`, `colorScheme`) and nothing is stored.
- **AC-1.5** (New widgets) Given a stored `order` that misses a widget of the dashboard (added in a later release),
  when the dashboard renders, then the missing widget is shown after the ordered ones in its default position order.
- **AC-1.6** (Migration) Given rows of V046 with hidden widgets, when V052 runs, then each row's list is in
  `layouts.MY_AWARDS.hidden` with the 9.4 names (`SUMMARY`→`KPI`, `YEAR_TREND`→`TREND`, `BY_LEVEL`→`LEVEL_STAIRS`,
  `BY_CATEGORY` and `RANK` unchanged, `TIMELINE` dropped; a row left with nothing hidden keeps `{}`) and an empty
  `order`, `color_scheme` is `SYSTEM`, and `hidden_widgets` is gone.
- **AC-1.7** (Export and erasure) Given an account with preferences, when it exports its data, then
  `dashboard_preferences` carries `color_scheme`, `layouts` and `updated_at` (format 1.8); the erasure still deletes
  the row (`dashboardPreferencesDeleted`).
- **AC-1.8** (Keyboard) Given edit mode, then every move and hide is reachable by keyboard, the moved widget keeps the
  focus and a polite live region announces its new position.

### 9.4.2 Widget kit, generated facts and monthly counts (SCRUM-156)

- **AC-2.1** (Monthly counts) Given `GET /analytics/units/{id}` or `GET /analytics/university` for a period whose
  last year is Y, then `byMonth` lists Y and Y-1 with 12 counts each, counted with the same rules and date as
  `byYear`; months after the current one in the current year are 0 and `partialYear` is true.
- **AC-2.2** (K1) Given a series, when K1 renders, then it shows the number counting up, a sparkline of the years and
  a delta against the same months of the previous year that names the compared months and both counts («↓ 29 %»,
  «79 за січень–жовтень 2026», «111 за ті самі місяці 2025»; 9.4.7); a previous value of 0 shows no percentage; in January, before a month is
  complete, the comparison line is left out.
- **AC-2.3** (T1 and T2) Given `byYear` and `byMonth`, then T1 marks the peak year and the current partial year, and
  T2 draws both years cumulatively by month with the month this year fell behind or overtook last year annotated
  («обгін»); with no crossing there is no annotation.
- **AC-2.4** (Facts and records) Given an analytics response, then H1 lists up to three records (peak year, the
  unit or person with most awards, the highest level reached this year) and H4 types one fact chosen from the
  generators that have data (share of a level this year, growth against last year, streak of years with awards);
  each fact is a translation key with values, in Ukrainian and English, never a stored sentence.
- **AC-2.5** (P2, P6, V3, V6) Given the data, then P2 shows up to five people as bars with initials (no photos),
  P6 shows focus cards with a title, a line and one action, V3 shows the levels as steps from faculty to world, and
  V6 shows the levels as a treemap with area by count; each has an empty state.
- **AC-2.6** (Motion and access) Given `prefers-reduced-motion`, then counts, typing, tickers and beams show their
  final state at once; every chart widget has a text alternative (a table or a list behind «Дані») and passes axe in
  both schemes.

### 9.4.3 Hall of Fame for the rector and the dean, role home (SCRUM-157)

- **AC-3.1** (Rector) Given a rector (own or delegated role), when it opens `/`, then «Зала визнання» of the
  university shows K1 (approved this year), T1, T2, H1, H4, P2 and V6 from `GET /analytics/university`, with links
  to `/analytics/university` and the board report.
- **AC-3.2** (Dean) Given a dean, when it opens `/`, then the Hall of Fame of its faculty reads
  `GET /analytics/units/{faculty}`; with delegated scope over more than one faculty a unit picker switches between
  them and the choice stays in the address (`?unit=`).
- **AC-3.3** (Role home) Given an account, when it opens `/`, then it sees the dashboard of its highest role: Hall
  of Fame for a rector or dean, Command centre for a faculty or rector's secretary, «Мої нагороди» for anyone else;
  the sidebar lists every dashboard the account's roles allow.
- **AC-3.4** (Access) Given an account without a rector or dean role, when it opens `/hall-of-fame`, then the
  forbidden page shows and the analytics endpoints answer 403 as today.
- **AC-3.5** (Layout) Given the Hall of Fame, then its widgets follow `layouts.HALL_OF_FAME` (AC-1.3); at 360 px they
  stack in one column with no sideways scroll.

### 9.4.4 «Мої нагороди» with the CV export (SCRUM-158)

- **AC-4.1** (Page) Given an employee, when it opens `/dashboard` («Мої нагороди»), then it shows K1 (approved total
  and this year), T1 (its years with «з нагородою щороку з …» when the streak is at least 3), V3 (its levels), the
  in-progress submissions with their status, the 5.1 category chart and rank, and the visibility widget.
- **AC-4.2** (Visibility widget) Given the account's awards, then the widget counts public, colleague-only and
  private awards and how many carry a document, and links to `/awards` filtered by visibility.
- **AC-4.3** (CV export) Given an account with approved awards, when it chooses «Експорт для резюме» → PDF or text,
  then `GET /users/me/awards/cv?format=pdf|text&lang=uk|en` returns its approved awards grouped by year (newest
  first) with title, level, issuer and date, in the chosen language; private awards are included (it is the
  account's own list); no other person's data.
- **AC-4.4** (Budget) Given more than `app.rate-limit.export-requests-per-minute` CV exports in a minute by one
  account, then 429 with `Retry-After`, sharing the window of the 9.1 exports, and the metric counts `export`.
- **AC-4.5** (Empty) Given an account without approved awards, then the page shows the empty state with «Додати
  нагороду» and the export menu is disabled; the endpoint answers 200 with an empty list text or a one-page PDF.
- **AC-4.6** (Audit) Given a CV export, then one audit row records the account, the format and the count, as the 9.1
  exports do; no award content in the row.

### 9.4.5 Command centre with the department reminder (SCRUM-159)

- **AC-5.1** (Today) Given a faculty secretary, when it opens `/`, then K3 shows the number of requests waiting for
  its decision and the decisions it made today, and the first three requests of its queue are listed with «Затвердити»
  and «Повернути», which act as in the review queue (10 s undo included) and refresh the count.
- **AC-5.2** (Units) Given the secretary's faculty, then P6 lists its departments with `NO_AWARDS` this year first
  («Кафедра …: жодної нагороди у 2026», «За попередні роки — 14») and then `DECLINE`, each with its count of earlier
  years; P2 lists the faculty's top people.
- **AC-5.3** (Reminder) Given a department with no award this year, when the secretary or the dean presses
  «Нагадати завідувачу», picks an active colleague of that department and confirms, then
  `POST /analytics/units/{id}/reminders` answers 202, the colleague gets an in-app notification and a mail
  `AWARDS_REMINDER` naming the department, the year and the sender, and the card shows «Нагадано …».
- **AC-5.4** (Once a week) Given a reminder for a department in the last 7 days, when anyone sends another, then 409
  `recently-reminded` with the date of the last one, and the card's button is disabled with that date.
- **AC-5.5** (Scope) Given a department outside the caller's faculty or delegated scope, a recipient who is not an
  active member of that department, or a department with awards this year, then 403, 422 `invalid-recipient` or 409
  `has-awards` respectively, and nothing is sent.
- **AC-5.6** (Rector's secretary) Given a rector's secretary, then the Command centre lists the faculties instead of
  departments, its queue at the rector level, and no reminder action.
- **AC-5.7** (Layout) Given the Command centre, then its widgets follow `layouts.COMMAND_CENTRE`; at 360 px the queue
  items keep both buttons at least 44 px high.

### 9.4.8 Logo opens the home of a signed-in person (SCRUM-170)

Follow-up of 9.4.6 AC-1, found in manual step 31 (#471).

- **AC-8.1** (Home link) Given a signed-in person, then the logo in the side menu is a link to `/` named by its
  visible text, and it lands on the role's home: `/dashboard` (employee), `/hall-of-fame` (dean,
  rector), `/admin/users` (administrator), `/compliance` (data protection officer).
- **AC-8.2** (Phone) Given a width below 960 px, then choosing the logo closes the side menu; axe shows no new
  finding.

## 5. Edge cases

- **Validation**: preferences `PUT` replaces the whole document; missing `layouts` keys mean the default; an empty
  body keeps `SYSTEM` and empty layouts. CV `format` or `lang` outside the lists: 400 `invalid-parameter`.
- **Authorization**: the dashboard a role does not open still validates in `PUT` (a dean who loses the role keeps the
  stored layout, harmless). Reminder: own or delegated `FACULTY_SECRETARY` or `DEAN` with the department in scope;
  the rector's secretary and rector have no reminder (AC-5.6).
- **Delegation ends mid-flow**: the Hall of Fame of a delegated dean reloads into «Мої нагороди» on the next
  navigation; a reminder dialog open when the delegation ends answers 403 on confirm.
- **Concurrency**: two tabs saving layouts: last write wins (one row, whole document); two secretaries reminding the
  same department at once: one 202, one 409 (the check and the insert run under the department's advisory lock).
- **External services**: the mail goes through the notification outbox (ADR-006 addendum); an outage retries as for
  the other notification mails; the 202 does not wait for the mail.
- **State**: a recipient deleted after the reminder gets nothing (the notification rule "no row for a deleted
  recipient"); a department that gets its first award after the reminder hides the card on the next load.
- **Time**: "this year" is the calendar year in `Europe/Kyiv`; "today's decisions" from 00:00 Kyiv time.

## 6. Dependencies

### Tables
- `dashboard_preferences` (V046): V052 adds `color_scheme` and `layouts`, moves and drops `hidden_widgets` (9.4.1).
- `notifications` (V038, V039): V053 adds `AWARDS_REMINDER` to the type check (9.4.5).
- Read only: `awards`, `award_requests`, `review_decisions`, `organizations`, `users`, `user_roles`,
  `role_delegations`, `audit_logs` (CV export row).

### Endpoints
- Changed: `GET|PUT /users/me/dashboard-preferences` (9.4.1), `GET /users/me/export` format 1.8 (9.4.1),
  `GET /analytics/units/{id}` and `GET /analytics/university` (`byMonth`, 9.4.2).
- New: `GET /users/me/awards/cv` (9.4.4), `POST /analytics/units/{id}/reminders` (9.4.5).
- Read as they are: `GET /analytics/me`, `GET /analytics/units`, `GET /reviews` (the review queue), `POST /awards/{id}/decisions`, `GET /users?organization=&status=ACTIVE` (recipient picker),
  `GET /awards?visibility=`.

### Services
- `DashboardPreferenceService` (layout validation per dashboard), `UnitAnalyticsService` and
  `UniversityAnalyticsService` (`byMonth`), a `CvExportService` beside the report renderer of 5.3, a
  `UnitReminderService` publishing `UnitReminderRequested` to the notification module, `RequestThrottle` (exports).

### Frontend
- `shared/widgets/` (K1, K3, T1, T2, H1, H4, P2, P6, V3, V6, `facts.ts` generators), `shared/dashboard/`
  (`DashboardLayoutComponent`: edit mode, drag with the CDK, move buttons, hide, reset), `core/preferences/`
  (NgRx slice for scheme and layouts; the 9.3 `ThemeService` reads it).
- Routes: `/` (role home redirect), `/hall-of-fame`, `/command-centre`, `/dashboard` («Мої нагороди»); `HomeComponent`
  and `my-submissions` folded into «Мої нагороди».

### External systems
- Mail (Mailpit locally, Brevo on the demo) for `AWARDS_REMINDER`.

## 7. Technical decisions

Inherited:
1. ADR-014 and ADR-016 addenda (9.3): tokens only, Lucide icons, the six effect components, `motion` only for
   count-ups, staggers and springs, ECharts theme from `--app-chart-1..8`.
2. ADR-015: one NgRx slice per feature; the preferences slice lives in `core/` because the shell reads the scheme.
3. ADR-006 addendum: the reminder is an event after commit; the notification module writes the in-app row and the
   mail with its delivery log and dedupe key.
4. 5.2 privacy rules: top people and units come from the analytics responses that already apply them; the widgets add
   no query of their own.
5. 9.1 AC-2.5: the CV export joins the shared per-user export window and its audit row.

### Proposed deviations and assumptions

1. **Order and visibility, no free grid.** Widgets are placed in a responsive column grid in the stored order; no
   drag to arbitrary cells and no resize. Saves a grid library and a layout model; the cut named on 2026-11-14.
2. **No head-of-department field.** `organizations` has no head; the sender picks the recipient among the
   department's active members (`GET /users?organization=`). Adding a head would need a schema change, an admin
   screen and data nobody keeps; the picker covers the case.
3. **`hidden_widgets` dropped, `hiddenWidgets` leaves the API.** V052 moves the lists into `layouts.MY_AWARDS.hidden`;
   only this frontend reads the field, so no deprecation period. Export format becomes 1.8.
4. **Facts and records generated in the browser** from the analytics responses: no new endpoint, no stored text,
   both languages from translation keys.
5. **`/` redirects by highest role**; the 5.1 summary page `/dashboard/summary` stays; `HomeComponent` is removed.
6. **CV export as PDF and text, not DOCX**: the PDF reuses the 5.3 report renderer; text is for pasting. The export
   includes private awards because the list is the account's own.
7. **Reminder once a week per department**, checked against the `UNIT_REMINDED` audit row the reminder writes in its
   own transaction under the department's advisory lock, no new table (the in-app row appears only after the commit
   and is skipped when the recipient switched reminders off, so it cannot settle two senders at once; ADR-006
   addendum 2026-11-18).
8. **Rector's secretary gets the Command centre at faculty level without the reminder**; reminding a faculty is out.

## 8. Contract

### 8.1 OpenAPI changes

Written in this PRD's PR, `x-status: planned`:

- `GET|PUT /users/me/dashboard-preferences` (9.4.1): schema `DashboardPreferences` becomes
  `{colorScheme: ColorScheme, layouts: DashboardLayouts}`, required both in responses; `ColorScheme` enum
  `[SYSTEM, LIGHT, DARK]`; `DashboardLayouts` with optional `MY_AWARDS`, `HALL_OF_FAME`, `COMMAND_CENTRE`, each a
  `DashboardLayout {order: DashboardWidget[], hidden: DashboardWidget[]}`; `DashboardWidget` gains `KPI`, `TREND`,
  `RACE`, `RECORDS`, `FACT`, `TOP`, `LEVEL_MAP`, `LEVEL_STAIRS`, `TODAY`, `QUEUE`, `UNITS`, `VISIBILITY`,
  `IN_PROGRESS`; 400 `invalid-parameter` naming the field.
- `GET /users/me/export` (9.4.1): `dashboard_preferences` with `color_scheme`, `layouts`, `updated_at`; format 1.8.
- `UnitAnalytics`, `UniversityAnalytics` (9.4.2): `byMonth: MonthCount[]`, `MonthCount {year, month (1-12),
  count}`, both years in full.
- `GET /users/me/awards/cv` (9.4.4): query `format` (`pdf`|`text`, required), `lang` (`uk`|`en`, default `uk`);
  200 `application/pdf` or `text/plain; charset=UTF-8` with `Content-Disposition: attachment`; 400
  `invalid-parameter`; 401; 429 `rate-limited` with `Retry-After`.
- `POST /analytics/units/{id}/reminders` (9.4.5): body `UnitReminderRequest {recipientId: int64}`; 202
  `UnitReminder {unit: OrganizationRef, recipient: UserRef, sentAt}`; 400 `invalid-parameter`; 403 (scope); 404
  (unknown unit); 409 `recently-reminded` (with `lastSentAt`) or `has-awards`; 422 `invalid-recipient`.
- `GET /analytics/units/{id}` (9.4.5): `units[].lastReminderAt` (date-time, null) for departments, so the card shows
  «Нагадано …» without a second call. A faculty secretary whose role is held on a faculty may read that faculty here
  (AC-5.2 needs its department comparison and top people); it stays out of `GET /analytics/units` and the export.
- `GET /reviews/today` (9.4.5): `ReviewDay {decided, since}`, the caller's decisions since 00:00 Kyiv time, for K3.

### 8.2 Migration outlines

- `V052__dashboard_layouts.sql` (9.4.1): `dashboard_preferences` add `color_scheme VARCHAR(10) NOT NULL DEFAULT
  'SYSTEM'` with `ck_dashboard_preferences_color_scheme` (`SYSTEM`, `LIGHT`, `DARK`), add `layouts JSONB NOT NULL
  DEFAULT '{}'`; `UPDATE` rows with a non-empty `hidden_widgets` to
  `{"MY_AWARDS": {"order": [], "hidden": [...]}}`; drop `hidden_widgets`; comments on both columns.
- `V053__awards_reminder_notification.sql` (9.4.5): replace `ck_notifications_type` and
  `ck_notification_preferences_event` with the current list plus `AWARDS_REMINDER`; no index (the weekly check reads
  `audit_logs` through `idx_audit_logs_entity`).

### 8.3 Properties

- `app.reminders.unit-interval` (default `P7D`), 9.4.5.
- CV export uses `app.rate-limit.export-requests-per-minute` (9.1, default 5).

## 9. Test plan

| AC | Unit | IT | FT | E2E |
|----|------|----|----|-----|
| 1.1, 1.2 | preferences reducer, `ThemeService` | - | preferences PUT and GET | `dashboard-layout.spec` scheme across contexts |
| 1.3, 1.5, 1.8 | `DashboardLayoutComponent`, order merge | - | - | edit, move, hide, reset, keyboard |
| 1.4 | `DashboardPreferenceService` | - | 400 cases | - |
| 1.6 | - | V052 on seeded rows | - | - |
| 1.7 | - | export and erasure | export 1.8 | - |
| 2.1 | month bucketing | analytics repository | `byMonth` on both endpoints | - |
| 2.2-2.5 | each widget, `facts.ts` generators | - | - | Hall of Fame renders |
| 2.6 | reduced motion | - | - | axe both schemes |
| 3.1-3.5 | home redirect, guards | - | - | `hall-of-fame.spec` rector, dean, delegated, 360 px |
| 4.1, 4.2, 4.5 | widgets, empty state | - | - | `my-awards.spec` |
| 4.3, 4.4, 4.6 | `CvExportService` | renderer | PDF, text, 429, audit row | download text |
| 5.1, 5.7 | queue widget | - | - | `command-centre.spec` approve with undo |
| 5.2, 5.6 | units ordering | - | - | rector's secretary view |
| 5.3-5.5 | `UnitReminderService` | lock, notification row | 202, 409, 403, 422 | remind and Mailpit |

## 10. Manual verification

Preconditions: `docker compose up -d --build` from the branch with the dev seed (`.\tools\reset-db.ps1` first),
accounts `rector`, `dean.fmi`, `secretary.fmi`, `lecturer.fmi`, `employee.fmi` (approved awards), `e2e.employee`
(none), `admin`, `gdpr` with the seed password; Mailpit at `http://localhost:8025`; Chrome at `http://localhost` and a second browser profile; a
department of the Faculty of Mathematics and Informatics with no award in the current year (the seed's `NO_AWARDS`
highlight on `/analytics/units/{fmi}`; if none, insert an empty department under the faculty with psql, register
one member in it, and restart `award-backend` and then `award-frontend` so the organisation tree and the proxy pick
it up). Each reminder step (37, 38, 41) needs its own such department, since a reminder blocks it for 7 days.

1. Sign in as `rector`, open `/`. Expected: redirect to `/hall-of-fame`, university numbers, K1 with delta against the
   same months of last year, naming the months and this year's count for them («N за січень–<last complete month>
   <year>»), T2 with both years. (AC-3.1, AC-3.3, AC-2.2, AC-2.3)
2. Compare K1 and T1 with `/analytics/university` for the same year; `GET /api/v1/analytics/university`. Expected:
   same totals; `byMonth` has 24 rows, Y-1 and Y, whose sums equal `byYear` of those years, 0 after the current
   month. (AC-2.1)
3. «Чи знаєте ви». Expected: up to four facts as a list (best year, first award, years in a row, growth or level
   share, those with data); every fact and record true against the analytics page. (AC-2.4, 9.4.6 AC-3)
4. «Налаштувати», move T2 first with the buttons, hide V6, «Готово», reload. Expected: T2 first, V6 gone. (AC-1.3)
5. Toolbar scheme «Темна». Open the second profile, sign in as `rector`. Expected: dark scheme there. (AC-1.1)
6. psql: `select color_scheme, layouts from dashboard_preferences` for the rector. Expected: `DARK`, the
   `HALL_OF_FAME` order and hidden list. (AC-1.1, AC-1.3)
7. «Налаштувати» → «Скинути» → «Готово». Expected: default order, nothing hidden; psql `layouts` has no key for
   that dashboard. (AC-1.3)
8. Sign in as `dean.fmi`, open `/`. Expected: Hall of Fame of the faculty, no unit picker. (AC-3.2)
9. Sign in as `secretary.fmi`, open `/`. Expected: Command centre, K3 with the queue count, three requests listed.
   (AC-5.1)
10. «Затвердити» on the first request, keep the page open for 15 s (the 10 s undo window runs first). Expected: count down by one, the request approved on its page.
   (AC-5.1)
11. The units list. Expected: the department without awards first with «жодної нагороди у …» and its earlier count.
   The unit analytics are cached for 5 minutes: wait that long after changing award data. (AC-5.2)
12. «Нагадати завідувачу», pick a colleague, confirm. Expected: 202, card «Нагадано …», Mailpit mail naming the
   department and the sender, the colleague's notification centre shows it. (AC-5.3)
13. Repeat on the same card through the API. Expected: 409 `recently-reminded`, button disabled. (AC-5.4)
14. Sign in as `lecturer.fmi`, open `/`. Expected: redirect to `/dashboard` («Мій дашборд») with this year's count
   and the totals, years (with «З нагородою щороку з …» after three years in a row), levels as stairs, the
   submissions in progress and «Хто бачить мої нагороди»; a visibility count opens
   `/awards?status=APPROVED&visibility=…` with both filters set. (AC-4.1, AC-4.2, AC-3.3)
15. «Експорт для резюме» → «Текст», then switch to English and → PDF. Expected: `awards-cv-<date>.txt|pdf`, awards
   by year, newest first; psql `select new_values from audit_logs where action = 'ANALYTICS_EXPORTED' order by id
   desc limit 2` shows `cv-text` and `cv-pdf` with the count. (AC-4.3, AC-4.6)
16. Sign in as `e2e.employee`. Expected: empty state, export disabled. (AC-4.5)
17. Every dashboard at 360 px, light and dark, both languages. Expected: one column, no sideways scroll, no console
   error, axe clean. (AC-2.6, AC-3.5, AC-5.7)

### Detours

18. `employee.fmi` opens `/hall-of-fame` and `/command-centre` directly. Expected: the forbidden page; the API 403.
   (AC-3.4)
19. `lecturer.fmi` opens `/` with a stored dark scheme after the browser was switched to light. Expected: light until
   the profile loads, then dark, no flash after load. (AC-1.2)
20. `PUT /users/me/dashboard-preferences` with `TODAY` in `HALL_OF_FAME`, then a duplicate, then `colorScheme` `BLUE`.
   Expected: 400 naming the field each time, the row unchanged. (AC-1.4)
21. Hidden in state: the reminder on a department with an award this year. Expected: no button on its card; the API
   409 `has-awards`. (AC-5.5)
22. Hidden in state: the reminder within 7 days. Expected: button disabled; the API 409. (AC-5.4)
23. Hidden in state: «Експорт для резюме» with no approved awards. Expected: menu disabled; the API 200 empty.
   (AC-4.5)
24. Reminder to a member of another department, and to a department of another faculty. Expected: 422
   `invalid-recipient`, 403. (AC-5.5)
25. Revoked mid-flow (delegated dean): the rector delegates the dean role of another faculty to `secretary.fmi`
   (the Command centre shows the caller's own faculty, so it has no dialog for the delegated one); `POST
   /analytics/units/{department}/reminders` for a department of that faculty. Expected: the scope passes (422 for a
   recipient of another department). The rector ends the delegation; the same call. Expected: 403, no mail; the role
   change ends the sessions, so the next navigation goes to `/login`. (AC-5.5, AC-3.2)
26. Revoked mid-flow (secretary role): with the Command centre open in one profile, the admin removes
   `secretary.fmi`'s role in the other (a rector's revoke is refused); press «Затвердити». Expected: 401, because a
   role change ends the sessions, and the app returns to `/login`; no decision is recorded and the request stays in
   the queue for the other secretaries of the faculty. (AC-5.1)
27. Two profiles as `secretary.fmi` and `dean.fmi` remind the same department within a second. Expected: one 202, one
   409. (Edge cases)
28. Eleven CV exports within a minute. Expected: 429 with `Retry-After` from the sixth on. (AC-4.4)
29. Token expiry: with «Мої нагороди» in edit mode, end the session (a password reset through Mailpit revokes the sessions at
   once; the refresh token lives 7 days), press «Готово». Expected: `/login`, nothing saved, the layout after signing
   in as it was before the edit (no partial save). (AC-1.3)
30. Back after a reminder: browser back and forward. Expected: the card still «Нагадано …», no second mail.
   (AC-5.4)
31. Sign in as `employee.fmi`, then `dean.fmi`. Expected: no «Головна» in the menu; the logo opens `/dashboard` and
   `/hall-of-fame`; `employee.fmi` sees approved awards over several years on `/dashboard`. (9.4.6 AC-1, AC-5)
32. Sign in as `admin`, open `/`. Expected: `/admin/users`; no «Головна», «Мої нагороди», «Моя аналітика» in the menu
   or the command palette; `/dashboard` opens the forbidden page, `GET /api/v1/analytics/me` 403. (9.4.6 AC-1, AC-2)
33. Sign in as `gdpr`, open `/`. Expected: `/compliance`, the same three entries gone, `/dashboard` forbidden.
   (9.4.6 AC-2)
34. The sign-in page. Expected: the claim as the headline, no count of approved awards. (9.4.6 AC-4)
35. Second device, stale page: two profiles as `lecturer.fmi` open `/dashboard`. In the first, «Налаштувати», move a
   widget, «Готово». In the second (not reloaded), pick «Темна» in the toolbar. Reload the first. Expected: the moved
   widget keeps its place and the scheme is dark; the scheme pick sent `PATCH` with `colorScheme` only. (AC-1.1,
   AC-1.3, 9.4.9)
36. Failed save: in edit mode, switch the browser offline (DevTools → Network), «Готово». Expected: the error under
   the dashboard and the layout from before the edit back on screen. Still offline, pick a scheme. Expected: the
   snack bar «Не вдалося зберегти тему…» and the previous theme back. Online, pick a scheme, reload. Expected:
   the layout from before the failed edit, never a silent save of it. (AC-1.3, 9.4.9)
37. Lost answer: `secretary.fmi` sends a reminder while the answer is dropped (DevTools → block the request URL after
   it was sent, or the e2e route), then presses «Надіслати» again. Expected: the first press shows the problem, the
   second closes the dialog with «Нагадано …»; Mailpit has one mail. (AC-5.3, AC-5.4)
38. Same secretary, two tabs: open the reminder dialog for one department in both, send in the first, then in the
   second. Expected: the second dialog closes with «Нагадано …», one mail. (AC-5.4)
39. Signed-out link: open `http://localhost/command-centre` signed out and sign in as `secretary.fmi`; then
   `/hall-of-fame` as `employee.fmi`. Expected: `/command-centre`; the forbidden page. (AC-3.4, AC-5.1)
40. CV export over the budget in the app: after step 28, choose «Експорт для резюме» → text. Expected: an error
   message, the button usable again after a minute. (AC-4.4)
41. Mail down: `docker compose stop mailpit`, send a reminder, then `docker compose start mailpit`. Expected: 202 at
   once, the card «Нагадано …»; the mail arrives after the event retry (`APP_EVENTS_RETRY_INTERVAL`, short interval
   for the run). (Edge cases, external services)

### Run 2026-11-19

container stack at 9436bbe (develop, image 2026-11-19 14:35), default settings; seed data; awards 496/506/517/522/538/554 set to DRAFT for the reminder steps and restored; lecturer.fmi password reset twice and restored. Result: 30 pass.

| Step | Result | Evidence |
|---|---|---|
| 1 | PASS | rector / -> /hall-of-fame; K1 227, ↓19 % vs 112 same period 2025 (complete months Jan-Oct: 91 vs 112), T2 both years, university numbers |
| 2 | PASS | API byMonth 24 rows (2025-01..2026-12), sums 112 / 227 = byYear, Dec 2026 = 0; totals match page |
| 3 | PASS | same fact on two reloads (all years 2022-2026); records 2026=227, FMI 260, level INTERNATIONAL match /analytics/university |
| 4 | PASS | T2 moved first with buttons, V6 «Рівні нагород» hidden, after reload order T2,K1,T1,... and no V6 |
| 5 | PASS | toolbar Тема→Темна; second browser context signed in as rector: dark (body rgb(6,9,20)) |
| 6 | PASS | dashboard_preferences: DARK, HALL_OF_FAME order [RACE,KPI,TREND,...] hidden [LEVEL_MAP] |
| 7 | PASS | Скинути+Готово: default order, V6 back, layouts = {} (no key) |
| 8 | PASS | dean.fmi / -> /hall-of-fame, FMI faculty numbers (166, ↑20 %), no unit picker |
| 9 | PASS | secretary.fmi / -> /command-centre, K3 19 awaiting, three requests (9.3 крок 22, 23, 30) listed |
| 10 | PASS | Затвердити + confirm; count 19→18; award 971 APPROVED in DB after the 10 s undo window (first attempt closed the browser before the send: wait >= 12 s) |
| 11 | PASS | dept 65 Кафедра диференціальних рівнянь first: «Жодної нагороди у 2026 · За 2022–2025 — 8» (precondition: its only 2026 award 496 set back to DRAFT first; analytics cache 5 min delayed the list) |
| 12 | PASS | Нагадати завідувачу -> colleague Іваненко Петро: card «Нагадано 19.11.2026»; Mailpit 14:56:52 to p.ivanenko2 naming Кафедра диференціальних рівнянь and Аліна Секретаренко (uk+en); notification 883 AWARDS_REMINDER in his centre (202 not read directly; the card shows it) |
| 13 | PASS | API repeat by secretary.fmi and by dean.fmi: 409 recently-reminded with lastSentAt 12:56:52Z; card button is disabled «Нагадано 19.11.2026» |
| 14 | PASS | lecturer.fmi / -> /dashboard «Мій дашборд»: 9 this year, 18 total, years, «З нагородою щороку з 2019», level stairs, in progress 3, visibility 2/0/16; link opens /awards?status=APPROVED&visibility=PUBLIC with both filters |
| 15 | PASS | awards-cv-2026-11-19.txt (uk) and .pdf (en, 2 pages), by year newest first, 18 awards; audit ANALYTICS_EXPORTED cv-text count 18 uk, cv-pdf count 18 en |
| 16 | PASS | employee.fmi /dashboard: «Затверджених нагород поки немає» empty state with next steps, export button disabled (in progress 121 / drafts 28 shown) |
| 17 | PASS | 360 px, uk+en, light+dark (profile scheme), 5 dashboards (rector/dean Hall of Fame, Command centre, lecturer and employee /dashboard): no horizontal scroll (scrollWidth 360), 0 console errors, axe only the best-practice rule region on the shell title and a header link, identical on every page and outside 9.4 (WCAG A/AA rules clean) |
| 18 | PASS | employee.fmi: /hall-of-fame and /command-centre -> /forbidden; API /analytics/university, /analytics/units, /analytics/units/9 and /reviews 403 |
| 19 | PASS | localStorage light + stored DARK: body light rgb(246,247,245) at 31 ms, dark rgb(6,9,20) from 150 ms when the profile arrives, no change afterwards (6 s sampled); localStorage updated to dark |
| 20 | PASS | PUT with TODAY in HALL_OF_FAME, duplicate KPI, colorScheme BLUE: three 400 invalid-parameter naming layouts.HALL_OF_FAME.order / colorScheme; GET after: DARK, layouts {} unchanged |
| 21 | PASS | API reminder for dept 64 (155 awards in 2026): 409 has-awards; dept 68 card (2 in 2026) has no reminder button |
| 22 | PASS | within 7 days: disabled button «Нагадано 19.11.2026» (disabled=true), API 409 recently-reminded |
| 23 | PASS | employee (no approved awards): export menu disabled in UI; API cv text 200 (88 B heading only), pdf 200 12.6 kB |
| 24 | PASS | secretary.fmi: dept 67 (no awards in 2026, set DRAFT for the run) with recipient 886 of dept 64 -> 422 invalid-recipient; dept 20 of another faculty -> 403 access-denied |
| 25 | PASS | rector delegates DEAN of faculty 5 to secretary.fmi: hall-of-fame shows Географічний факультет; API reminder on dept 44 passes the scope (422 for recipient 886); after the rector ends the delegation the same call 403, no reminder mail (only role mails); the revoke ends the session: next navigation -> /login. UI dialog for the delegated faculty not reachable (command centre scope = own faculty), done through the API |
| 26 | PASS | step text corrected: admin removes FACULTY_SECRETARY (a rector's revoke is refused); the press gets 401 not 403, because a role change ends the sessions (Feature 1.2 AC: next call 401, back to /login); no decision recorded, request still queued (reviews list shows award 978 first, 30 pending); role re-granted |
| 27 | PASS | secretary.fmi and dean.fmi API calls in parallel for dept 68 (set DRAFT for the run): 202 and 409 recently-reminded; Mailpit one new reminder mail (two profiles replaced by two simultaneous API calls) |
| 28 | PASS | 11 CV exports by lecturer.fmi: 200 x5, 429 from the 6th on; header Retry-After: 32, body too-many-requests retryAfter 42 |
| 29 | PASS | lecturer.fmi /dashboard in edit mode (hid «Підсумок»), session revoked (password reset) before «Готово»: save answered 401, page went to /login, no dashboard_preferences row written, layout after sign-in as before (default). Natural 15-min expiry not waited: sessions revoked instead (refresh token lives 7 d) |
| 30 | PASS | command-centre -> /awards -> Back (and forward/back again): card still «Нагадано», button disabled, Mailpit still one mail to p.ivanenko2 |

### Run 2026-11-21

Compose stack (app from develop, frontend from feature/SCRUM-169 at 3306bb3), dev seed, steps 31-34 only. Result: 3 pass, 1 fail.

| Step | Result | Evidence |
|---|---|---|
| 31 | FAIL | no nav-home for employee.fmi and dean.fmi; / lands on /dashboard and /hall-of-fame; employee.fmi /dashboard shows awards 2020-2026; the signed-in logo (drawer brand) is not a link, only the signed-out bar logo links to / |
| 32 | PASS | admin / -> /admin/users; nav-home/awards/dashboard absent; palette finds Користувачі but not Мої нагороди, Моя аналітика, Головна; /dashboard -> /forbidden; GET /analytics/me 403 access-denied |
| 33 | PASS | gdpr / -> /compliance; nav-home/awards/dashboard absent, palette empty for нагор/аналіт; /dashboard -> /forbidden; GET /analytics/me 403 |
| 34 | PASS | /login: claim «Нагороди університету: подання, перевірка та звіти в одному місці.» as the large headline, no award count on the page |

### Run 2026-11-29

Compose stack of `develop` at e26580c (includes 9.4.8), dev seed, step 31 only. Result: 1 pass.

| Step | Result | Evidence |
|---|---|---|
| 31 | PASS | employee.fmi: sign-in lands on /dashboard, no nav-home, approved awards 2020-2026 on the page; from /achievements the side-menu logo (link «ChNU Awards», href /) opens /dashboard. dean.fmi: sign-in lands on /hall-of-fame, no nav-home, the logo from /achievements opens /hall-of-fame |

### Run 2026-11-29

Compose stack from feature/SCRUM-204-preferences-per-field 51e954a with APP_EVENTS_RETRY_INTERVAL/AFTER=PT1M; empty departments RUNA/RUNB/RUNC (100-102, FMI) with members run94a/b/c created for 37, 38 and 41 (every seed department of FMI has awards this year); backend restarted once to load them. Result: 7 pass.

| Step | Result | Evidence |
|---|---|---|
| 35 | PASS | two contexts as lecturer.fmi on /dashboard: first moved LATEST up, PATCH {layouts} 200; stale second picked Темна, PATCH body {colorScheme: DARK} only, 200; first reloaded: LATEST before IN_PROGRESS kept, html data-color-scheme=dark |
| 36 | PASS | lecturer.fmi offline, hid RANK, «Готово»: alert «Не вдалося зберегти налаштування дашборду; повернуто останній збережений вигляд…», RANK back; offline scheme pick: snack bar «Не вдалося зберегти тему…», theme stayed dark; online Світла sent {colorScheme: LIGHT} 200, after reload RANK shown and LATEST order kept, theme light |
| 37 | PASS | secretary.fmi, RUNA (dept 100): first «Надіслати» reached the server (202) but the answer was dropped (route abort): dialog problem «Немає зʼєднання із сервером. Спробуйте ще раз.»; second press 409, dialog closed, card «Нагадано 29.11.2026»; Mailpit one mail to run94a 22:50:09 |
| 38 | PASS | secretary.fmi, two tabs on /command-centre, RUNB (dept 101) dialog open in both: first send 202 and closed, second send 409 and closed with the card «Нагадано 29.11.2026»; Mailpit one mail to run94b |
| 39 | PASS | signed out: http://localhost/command-centre → sign-in as secretary.fmi → /command-centre «Командний центр»; /hall-of-fame → sign-in as employee.fmi → /forbidden «Доступ заборонено» |
| 40 | PASS | employee.fmi: five text exports through the API 200, sixth 429 at 22:51:29; «Експорт для резюме» → «Текст» in the app: 429, alert «Не вдалося експортувати список.», button enabled; after the minute the same choice 200 and downloaded awards-cv-2026-11-29.txt |
| 41 | PASS | Mailpit stopped, secretary.fmi reminded RUNC (dept 102, run94c) 22:46:30: 202 at once; log 20:46:42Z ERROR «Нагадування про нагороди / Awards reminder … was not delivered»; Mailpit started 22:47:42, the retry delivered one mail 22:48:40 naming the department, 2026 and the sender; card «Нагадано 29.11.2026»; PT1M retry settings |

## 11. Risks

| Risk | Likelihood | Impact | Mitigation |
|------|-----------|--------|------------|
| 23 points do not fit before the freeze of 2026-11-22 next to 2.5.5 | High | High | 9.4.5 may follow after 2.5.5; the cut order is T2, then the PDF of the CV export (text stays), then the reminder |
| Lighthouse on `/` drops (charts above the fold) | Medium | Medium | ECharts lazy per widget, K1 and H4 without ECharts, measured at 9.2.4 |
| Generated facts read wrong in Ukrainian plural forms | Medium | Low | ICU plurals in Transloco, unit tests per form |
| Reminder used as spam | Low | Medium | once a week per department, members only, audit via notifications |
| `byMonth` slows the analytics query | Low | Medium | same index as `byYear`, one grouped query |

## 12. Definition of Done

- `.\tools\gate.ps1` green: unit, IT, FT, JaCoCo ≥ 85 %, Checkstyle, PMD and SpotBugs at 0, frontend lint and tests;
  Playwright for every story.
- Screenshots at 360 and 1280 px, light and dark, Ukrainian and English, for each dashboard.
- The manual steps of each story run and recorded in §10.
- Docs updated in the story that changes them: `openapi.yml` (`x-status: implemented`), `DATA_DICTIONARY.md` §1.8 and
  §5.1, `UI_GUIDELINES.md` (widgets section), ADR-016 addendum (preferences slice), the export format note in the
  privacy docs, `CHANGELOG.md [Unreleased]`, the epic tracker and `BACKLOG.md`.

## Validation (2026-11-29)

Result: **PASSED WITH NOTES**; F1 and F2 fixed by 9.4.9 (#568, issue #567 closed), the manual run of §10 steps
35-41 passed 7 of 7 on 2026-11-29 (#569), feature Done 2026-11-29. Stories 9.4.1 to 9.4.8 merged
(#436-#440, #451, #454, #473; issues #430-#434, #450, #453, #471 closed). Runs of §10: 2026-11-19 steps 1-30 pass,
2026-11-21 steps 32-34 pass, step 31 failed on the logo link, fixed by 9.4.8 and passed on 2026-11-29. Features 9.5 to 9.7 reworked
several 9.4 widgets (H1 records, P2 race, the level map, the KPI card); the evidence below names the tests of the
merged code.

Suite on `develop` plus the tests of this PR: unit 1 516, IT/FT 650, JaCoCo 98.2 % lines (7 445/7 581),
Checkstyle/PMD/SpotBugs 0; frontend lint, 1 681 unit tests, production build 930.69 kB; Playwright 294/294 on two workers (55 min): 293 in the run, `privacy-centre.spec` ac2_3 (outside 9.4) passed on the
one-worker retry.

### Acceptance criteria

| AC | Evidence (all passing) |
|----|------------------------|
| 1.1 | `DashboardPreferenceServiceTest` ac1_1 (two), `DashboardPreferenceFT` ac1_1_ac1_3 stored without an audit row, ac1_1 anonymous 401; `preferences.effects.spec` ac1_1_applies_a_picked_scheme_and_stores_it_with_every_layout; e2e `dashboard-layout.spec` ac1_1 ac1_2 (two browsers); manual 5, 6 |
| 1.2 | `preferences.effects.spec` ac1_2_loads_after_the_profile_and_resets_on_sign_out, ac1_2_keeps_a_scheme_in_the_browser_only_while_signed_out, ac1_2_applies_the_stored_scheme_once_loaded; manual 19 |
| 1.3 | `DashboardPreferenceServiceTest` ac1_3 (three), `DashboardPreferenceFT` ac1_3 empty body; `dashboard-layout.component.spec` ac1_3 (five: stored order, drag, reset, hidden back, nothing unchanged); e2e `dashboard-layout.spec` ac1_3 ac1_8 ac2_3, `hall-of-fame.spec` ac3_5; manual 4, 7, 29 |
| 1.4 | `DashboardPreferenceServiceTest` ac1_4 (seven), `DashboardPreferenceFT` ac1_4 (two: scheme, widget of another dashboard or duplicate); manual 20 |
| 1.5 | `preferences.effects.spec` ac1_5_puts_the_widgets_a_stored_order_misses_after_it_in_default_order, ac1_5_drops_unknown_and_repeated_names_and_falls_back_to_the_default; `dashboard-layout.component.spec` ac2_4_a_stored_9_4_order_shows_the_new_widgets_after_the_ordered_ones_of_their_column |
| 1.6 | `DashboardLayoutMigrationIT` ac1_6_hiddenWidgetsMoveToTheMyAwardsLayoutWithTheNewNamesAndTheColumnIsDropped |
| 1.7 | `PersonalDataAssemblerTest` ac1_7_theSchemeLayoutsAndOnboardingAreCopiedIntoFormatOnePointNine, `DataExportFT` (row exported), `ErasureIT` (row removed) |
| 1.8 | `dashboard-layout.component.spec` ac1_8_moves_by_keyboard_keeps_the_focus_and_announces_the_position; e2e `dashboard-layout.spec` ac1_3 ac1_8 ac2_3 |
| 2.1 | `MonthCountsHelperTest` ac2_1 (two), `UnitAnalyticsFT` and `UniversityAnalyticsFT` (`byMonth` 24 rows), `facts.spec` ac2_1_takes_the_current_month_in_kyiv; manual 2 |
| 2.2 | `kpi-widget.component.spec` ac2_2 (three: number, sparkline and change, no percentage after 0, sparkline scale), `facts.spec` ac2_2_compares_the_complete_months_of_the_year_with_the_same_months_of_last_year (9.4.7); manual 1 |
| 2.3 | `trend-widget.component.spec` ac2_3_marks_the_peak_year_and_the_partial_year, ac2_3 tie, `facts.spec` ac2_3_runs_the_totals_and_finds_the_month_the_lead_changed; manual 1, 3 |
| 2.4 | `facts.spec` ac2_4 (up to three records, generators with data, streak, translated level), `records-widget.component.spec` and `fact-widget.component.spec` ac2_4 empty states; manual 3 |
| 2.5 | `top-widget`, `level-stairs-widget`, `level-map-widget` (ac2_5 treemap), `focus-cards-widget` component specs; manual 1, 11, 14 |
| 2.6 | `effects.spec` ac2_2 reduced motion (four: CSS effects, typing, ticker, spotlight); e2e axe in `command-centre.spec` ac5_7 and `hall-of-fame.spec` ac3_5; manual 17 |
| 3.1 | e2e `hall-of-fame.spec` ac3_1 ac3_3; `hall-of-fame-view.spec`; manual 1 |
| 3.2 | e2e `hall-of-fame.spec` ac3_2 (two: no picker, two faculties); manual 8, 25 |
| 3.3 | `auth.guard.spec` role-home cases; e2e `hall-of-fame.spec` ac3_1 ac3_3, `my-awards.spec` ac3_3 ac4_1 ac4_2, `shell.spec` 9.4.6 ac1 ac2; manual 1, 8, 9, 14, 32, 33 |
| 3.4 | e2e `hall-of-fame.spec` ac3_4 borrowed dean role, ac3_3 ac3_4 employee refused, ac3_4 signed-out links (three, added here); `UniversityAnalyticsFT` ac1_1_ac1_2 refused roles; manual 18, 39 |
| 3.5 | e2e `hall-of-fame.spec` ac3_5 (layout, 360 px); manual 4, 17 |
| 4.1, 4.2 | `MyAwardsCvFT` ac4_2_theOwnListFiltersByVisibilityAndTheAnalyticsCountIt; e2e `my-awards.spec` ac3_3 ac4_1 ac4_2; manual 14 |
| 4.3 | `CvExportServiceTest` ac4_3 (four), `MyAwardsCvFT` ac4_3 (three: text, English PDF, unknown format); e2e `my-awards.spec` ac4_3; manual 15 |
| 4.4 | `ApiRateLimitFT` ac4_4_theCvExportSharesTheExportWindow; manual 28, 40 |
| 4.5 | `CvExportServiceTest` ac4_5, `MyAwardsCvFT` ac4_5; e2e `my-awards.spec` ac4_5; manual 16, 23 |
| 4.6 | `CvExportServiceTest` ac4_3_ac4_6 (one audit row with format, language and count), `MyAwardsCvFT` ac4_3_ac4_6; manual 15 |
| 5.1 | e2e `command-centre.spec` ac5_1 ac5_7 (approve, undo, count); manual 9, 10, 26 |
| 5.2 | `command-centre-view.spec` ac5_2 (four: departments without awards first, earlier years, recent reminder disabled, top people); manual 11 |
| 5.3 | `UnitReminderServiceTest` ac5_3 (two), `UnitReminderFT` ac5_3_ac5_4, `ReminderMailsTest`; e2e `command-centre.spec` ac5_2 ac5_3 ac5_4 (with a lost first answer, added here); manual 12, 37 |
| 5.4 | `UnitReminderServiceTest` ac5_4, `UnitReminderFT` ac5_3_ac5_4 and ac5_4_twoSendersAtOnceGetOneAcceptedAndOneConflict; manual 13, 22, 27, 30, 38 |
| 5.5 | `UnitReminderServiceTest` ac5_5 (four), `UnitReminderFT` ac5_5_scopeRecipientAndAwardsAreCheckedAndNothingIsSent; manual 21, 24, 25 |
| 5.6 | `UnitReminderServiceTest` ac5_6, `UnitReminderFT` ac5_6; e2e `command-centre.spec` ac5_6 |
| 5.7 | e2e `command-centre.spec` ac5_7 (44 px at 360 px, axe); manual 17 |
| 9.4.6 AC-1 to AC-5 | `auth.guard.spec` and `permissions.spec` (admin to users, GDPR to compliance), `facts.spec` fact list; e2e `shell.spec` 9.4.6 ac1 ac2 (four accounts); manual 31-34 |
| 9.4.7 | `facts.spec` ac2_2_compares_the_complete_months_of_the_year_with_the_same_months_of_last_year; manual 1 |
| 8.1, 8.2 | e2e `shell.spec` 9.4.8 ac8_1 ac8_2 (four accounts, phone and desktop); manual 31 |

### Edge cases (§5)

| Edge case | Covered by |
|-----------|-----------|
| Whole-document `PUT`, missing keys default, empty body | `DashboardPreferenceServiceTest` ac1_3 (two), `DashboardPreferenceFT` ac1_3 |
| CV `format`/`lang` outside the lists | `MyAwardsCvFT` ac4_3_anUnknownFormatOrLanguageNamesTheParameterAndWritesNoRow |
| Reminder scope (own or delegated secretary or dean; not the rector's office) | `UnitReminderServiceTest` ac5_3 borrowed role, ac5_5, ac5_6; manual 25 |
| Delegation ends mid-flow | manual 25, 26 |
| Two tabs saving layouts: last write wins | manual 35 (finding F1: a scheme pick replaces the layout too) |
| Two senders at once: one 202, one 409 | `UnitReminderFT` ac5_4_twoSendersAtOnceGetOneAcceptedAndOneConflict; manual 27, 38 |
| Mail outage, 202 without waiting | `ReminderMailsTest`; manual 41 |
| Deleted recipient gets nothing; first award hides the card | `InAppNotificationsRoutingTest`; `command-centre-view.spec` ac5_2 |
| "This year" and "today" in Europe/Kyiv | `facts.spec` ac2_1_takes_the_current_month_in_kyiv; the 7-day interval is a `Duration` (168 h, no DST drift); `ReviewTally` counts from 00:00 Kyiv |

### Security

| Check | Control |
|-------|---------|
| A01 access control | `@PreAuthorize("@access.require('analytics:read:department')")` on `POST /analytics/units/{id}/reminders` plus the department scope check in `UnitReminderService` (403 outside the faculty or delegation, 422 for a recipient outside the department); preferences and CV export take the caller from the token subject only, no id in the path; `hallOfFameGuard`; `analytics:read:own` narrowed to employees and approvers (9.4.6) |
| A02 crypto | no new secrets or stored tokens; the CV answer is `Cache-Control: no-store` |
| A03 injection | named JDBC parameters in `DashboardPreferenceQueries` and `UnitReminderLog`; widget names checked against the enum of each dashboard before the JSON is stored |
| A07 auth failures | role changes and revocations end the sessions (manual 25, 26, 29); the CV export joins the per-user export window (`ApiRateLimitFT` ac4_4) |

### Scenario review

Two confirmed findings, both in the browser's preferences store; the other detours are covered by tests or by manual
steps 35-41.

- **F1** A scheme pick on a page loaded before another device saved a layout sends the old layouts with the new
  scheme (`preferences.effects.ts` sends the whole document from the store; the upsert has no version), so the other
  device's layout is lost. Wider than the "last write wins" of §5, which meant two layout saves. Manual 35.
- **F2** A failed save leaves the change in the store (`preferences.feature.ts` `saveFailed` keeps the edit), so the
  next successful save of anything stores the failed edit after all. Manual 36.
- Both fixed in 9.4.9 (SCRUM-204): the app saves with `PATCH` per field (the scheme, or one dashboard), merged in
  one SQL statement, and a failed save returns the store to the last confirmed choice with a notice.
- Added here: e2e `command-centre.spec` ac5_2 ac5_3 ac5_4 drops the first reminder answer after the server took it
  (one mail, the retry closes the dialog with the date); `hall-of-fame.spec` ac3_4 signed-out links return to the
  page after sign-in (three accounts).
- Left as manual steps: the CV export 429 shows a generic error in the app (40); a server restart between the commit
  and the asynchronous reminder mail relies on the event retry (41). With Redis down the rate limit fails open, as
  designed in 9.1.

### Refactor sweep

No refactor PR: the candidates are small and listed in the tracker's technical notes.
