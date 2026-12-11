# Changelog

All notable changes to the Award Monitoring & Tracking System project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Demo rollback: every deploy dumps the database first; a rollback to a tag older than the applied migrations restores the matching dump with restore_database
- Unit and university analytics, their exports and the board report compare the period with any chosen years, with per-year rates when the lengths differ (9.2.25)
- Unit analytics uses the shared widget layout: its sections can be hidden, shown and reordered, saved per person.
- A category can be suggested when none fits; an administrator adds it or maps it to an existing one, and the award follows (9.2.19)
- Demo seed with 120 fictional employees in twelve faculties and about 600 approved awards, so the university analytics, highlights and board report have data on the demo server
- Every retraining of the field model compares it with the (field, rule) lookup and ships the lookup only when it is better on more than 15 persons.
- Model report: Brier difference of the chosen model to each baseline with a paired cluster bootstrap interval and figure
- Batch approval shows the share of wrong documents among matching calibration documents with an exact (Clopper-Pearson) 90 % upper bound (SCRUM-242)
- Concurrency tests for the advisory locks of the threshold and duplicate-model jobs (3.4.13).
- Certificate kind word (Грамота, Подяка, Диплом, …) recognised from the image when the text has none, used as the title (precision 0.96)
- Possible duplicates by a three-class Fellegi-Sunter model with a weekly EM refit; a date typo no longer hides a duplicate, a yearly event is not reported, and the dialog shows the duplicate probability (3.4.6)
- Document check threshold chosen nightly by Learn-then-Test, so at most 2 % of checked MATCHES awards hold a wrong field with probability 90 %; the batch dialog states the bound (3.4.5)
- Model study of recognised fields (ml/study.py): six models compared with grouped validation and calibration; field-model.json and docs/ml/MODEL_REPORT.md
- tools/ml-dataset.ps1 builds the labelled set of the recognition models from 45 synthetic templates under seven conditions, and ml/label.py labels private certificates on 127.0.0.1 only; real data stays in its private directory
- Stored readings keep numeric reading features per field (rule, line confidence, issuer similarity, page angle and gray range) for the recognition models; no answer returns them
- Reviewers approve awards that match their documents in one batch with the documents marked verified; awards whose check changed meanwhile are named in the result
- Review pane compares the award with its recognised document; reviewers mark misread fields; verified approval marks documents VERIFIED
- Review queue shows whether each award matches its recognised document, filters by it and can list the awards to check first.
- OCR engine straightens pages skewed up to 15° and stretches faded ones before reading (OCR_PREPROCESS, on by default); skewed scans drop from 29.4 % to 1.2 % median CER.
- Submitting an award records what happened to each field suggested from its certificate, and a corrected awarding organisation is suggested for the owner's later certificates (3.2.5).
- Award form fills empty fields from the certificate reading, with a confidence mark per field and a check request below 70 % (3.2.4).
- Certificate readings suggest the title, description, issuer and date with a confidence each; the document's status follows the weakest required field (3.2.3).
- Uploaded certificates and diplomas are read by the OCR engine in the background; the processing status and reading are stored on the document (3.2.2)
- OCR engine: Tesseract 5 (Ukrainian and English) in an isolated container on an internal network, with size, pixel, page, time and queue limits, and a synthetic benchmark (3.2.1)
- Award form in three steps on phones (award, issue, details and documents): Next checks the step, errors lead back to their step, the single page stays on wider screens
- Review queue: an «In rework» tab lists awards sent back for rework in the reviewer's scope, with who returned them, when, why and the days waiting (9.2.9).
- Document thumbnails and an in-place viewer for images and PDFs (pages, zoom, download) on the award page, the review queue and shared achievements (SCRUM-195)
- Demo server on AWS EC2: server user data, uptime workflow every 30 minutes, versioned backup bucket with a put-only account, budget and reboot alarms (SCRUM-134)
- Privacy notice 1.1 with a section on cookies and browser storage, terms of use at /terms linked from sign-up, the notice and the sign-in page, and a List-Unsubscribe header on notification mails
- A getting-started checklist per role on My dashboard (landing page for the administrator and the data protection officer) with an optional spotlight tour; progress kept by GET|PUT /users/me/onboarding
- Privacy page as a control panel: a status line with the deletion countdown and its cancel, tiles for the notice, rankings consent, award visibility, e-mails, data download, activity (mine / about me, full log; GET /users/me/activity byMe filter) and deletion
- Notifications as an inbox with a reading pane: chips for unread, awards, review and roles, reading in place without leaving the page, and marking a notification unread again (DELETE /notifications/{id}/read, type filter)
- My delegations as a status board: a from-me / to-me toggle over active, scheduled and ended columns of cards with dates, note, limits of authority and revocation where it applies
- Users page as a full table with the last sign-in that splits into a narrow list beside a person pane with role and account tabs, the person's awards and delegations
- Unit analytics with a sticky unit rail, the comparison period under each change, top performers linked to their portfolio with a hover card, and names that wrap instead of being cut
- My dashboard timeline as a journey road at 960 px and wider and a dated feed with a national filter below; timeline entries carry their recognition level
- Widget tables as spreadsheet grids with totals, grouped headers and a pinned first column with a scroll caption on phones
- Sign-in page themes (catalogue cards, night sky, rushnyk) chosen by APP_SIGN_IN_THEME, a daily quote and logo mark 9 for the neutral brand
- Page layout kit (header, split, list rows, bento) for the redesigned pages; side menu labels wrap instead of being cut off, chart annotations stay inside the chart, and every signed-in page passes the axe landmark check.
- Faculty secretaries and deans import colleagues and their past awards from an .xlsx or .csv file with a column mapping and a row preview (2.5.5).
- Command centre for faculty and rector's secretaries: today's queue with one-click decisions, units without awards and a weekly «Нагадати завідувачу» reminder by mail and in the app (9.4.5).
- «Мій дашборд» as the employee home: work in progress, visibility counts linked to the filtered award list, and «Експорт для резюме» (PDF or text) of approved awards.
- Hall of Fame («Зала визнання») for the rector and the dean, opened from the home page (SCRUM-157)
- Monthly award counts on the unit and university analytics, and the dashboard widget kit with generated facts (9.4.2).
- Colour scheme and per-dashboard widget layout kept on the account; «Налаштувати» edit mode reorders and hides widgets by drag or keyboard (SCRUM-155)
- Secretaries and deans join a colleague without an account to the colleague's own registered account, moving the awards
- A colleague added without an account registers with their address and finds the awards entered for them
- Faculty secretaries and deans enter and submit awards of colleagues without an account
- Faculty secretaries and deans add colleagues without an account, invite them and change or remove them from the user directory (2.5.1).
- New shell: phone top bar with page title and new-award button, toolbar scheme switch, dark-scheme aurora background and a Ctrl K command palette for sections and awards (9.3.3).
- Effect components (beam, border beam, spotlight, ticker, marquee, typed text), count-ups and staggered tiles on analytics, and chart colours that follow the burgundy and aurora schemes (9.3.2)
- Demo deploy job: every main build is scanned and deployed to the demo server over SSH, image_tag rolls back; production services rotate their logs and run under measured memory limits (9.2.3)
- Nightly encrypted backups of the database and documents with a checked restore; the nightly jobs catch up after a start (9.2.2)
- End-to-end accessibility scans of every spec use the WCAG 2.1 A and AA tags of the route sweep
- Automated WCAG 2.1 AA check of every page in both languages, both themes and at phone and desktop width, run with the end-to-end tests
- Accessibility: page language follows the interface, a title per page, a skip link, focus on the page heading after navigation, visible focus rings and reduced motion; user guide section on accessibility
- Phone-ready screens: 44 px touch targets, no sideways scrolling at 360 px in both orientations, photographing a certificate from the award form, and a user guide section on using the app on a phone
- Award form without a connection: entries are kept on the device and saved as a draft once the connection returns; submitting and uploads wait for it
- Installable app: the production build installs from the browser, starts its shell without a connection, shows an offline notice and page, and offers new versions in a snackbar (8.1.1)
- Full-text search on My awards and the achievements pages: Ukrainian and English words, prefixes, owner names on achievements and typo tolerance (5.4.1).
- Board report: a presentation-ready PDF of the university analytics for the chosen period (A4 landscape, one topic per page, uk/en), downloadable from the university analytics page and recorded in the audit trail
- University analytics page for the rector and the rector's secretary: compliance summary with refresh, yearly trend with projection, faculty and college comparison, rising and falling trends and highlights
- University analytics API for the rector and the rector's secretary: faculties and colleges compared, rising and falling categories and sources, a projection over the complete years, and a live counts-only compliance summary (5.3.1)
- Unit analytics export as PDF, Excel and CSV for the shown unit, period and language, audited per file
- Unit analytics page (/analytics) for faculties and departments: change against the previous period, department comparison, charts, top performers and highlights
- Unit analytics API for faculties and departments: totals and deltas against the previous period, department comparison, categories, levels, sources, consenting top performers and highlights (SCRUM-101)
- Printable achievement summary of a period on the personal dashboard, with a link to a public page of the account's public awards (5.1.3)
- Personal dashboard at /dashboard: summary, timeline, awards by year, category and level, place in the department, a table view of every chart and a widget choice kept per account (5.1.2)
- Personal analytics API (GET /api/v1/analytics/me): approved personal awards by year, level and category, the timeline, open drafts and a department rank shown only with the analytics consent and at least five active colleagues; local demo seed for lecturer.fmi (SCRUM-98)
- Compliance page for the GDPR officer: retention policies and nightly runs, erasure requests of both origins and legal holds of every account.
- Retention of unverified and former accounts (erased through the erasure run without mails), withdrawn consent chains and expired audit partitions (6.2.3)
- Nightly data retention job (04:00 Kyiv) with configurable policies for notifications, one-time tokens, authorizations, devices and audit partitions; runs recorded, audited, counted and reported to the data protection officers when incomplete (6.2.1)
- Account erasure runs at the due date across every module: approved awards stay private under a pseudonym, everything else personal is deleted, the audit trail is redacted (ADR-024)
- Account erasure request from the privacy centre with a 30-day grace period, reminder mail, cancellation and a banner with the date on every page
- Legal hold on accounts: the GDPR officer places and lifts a hold with a reason on the user detail page; holds are audited without the reason text and listed by date in the personal data export (format 1.5).
- Privacy centre at /privacy: privacy notice, analytics consent with history, own visibility and notification choices, data export and a personal activity log (SCRUM-87).
- Versioned privacy notice with append-only consent records: acknowledgement at registration and after each new version, optional analytics consent (SCRUM-86)
- Every e-mail carries an HTML part in the university brand next to the plain text; notification mails link to the preferences (SCRUM-69).
- Delivery log of notification e-mails (no duplicate after a retried publication), delivery counter award.notifications.delivered, and notifications plus notification preferences in the personal data export (format 1.4)
- Notification preferences: e-mail and in-app delivery per notification type on the profile page (GET/PUT /api/v1/users/me/notification-preferences); every mail and in-app listener honours them, security mails are always sent
- Notification centre: a bell in the toolbar with the unread count, the latest ten notifications in uk and en, and a /notifications page with an unread filter (SCRUM-67).
- In-app notifications for award decisions, corrections, overdue reviews, takeovers, roles and delegations, with endpoints to list, count and mark them read (7.2.1)
- Owners can show chosen documents of a shared award to colleagues
- Personal data export (format 1.2) lists the review decisions on the person's own awards and the decisions made as a reviewer or under a lent role (4.3.4).
- A peer reviewer can take over an overdue request, the previous holder is mailed, and a reviewer is no longer offered an escalation to a level their role already covers.
- Event publication registry (Spring Modulith, V036): after-commit mails are retried for 24 hours when the mail server fails; mails with one-time links are never stored
- Unit achievement pages and public achievement pages without sign-in, with a per-address rate limit on the public API (SCRUM-57)
- Owners can share approved personal awards with colleagues or the public; signed-in users get an «Досягнення» page with filters by unit, year, level and recipient (SCRUM-56)
- Reviewers correct the fields of a pending award with a reason; the owner sees the correction in the history and by e-mail (2.4.1)
- Overdue requests are noticed once per level with a digest e-mail to the next level, a queue filter and review SLA metrics (SCRUM-54)
- Per-faculty review period: the dean sets 1-20 working days for the faculty levels on /reviews; deadlines set from then on follow it (4.2.1)
- Batch review: approve, return, reject or escalate up to 50 queue items at once, with per-item results and comment templates (4.1.4)
- Owners withdraw a pending award no reviewer has claimed and resubmit returned or withdrawn awards on the same request (4.1.3)
- Reviewers approve, return, reject or pass an award to the next level from the award page; the owner sees the decision with its comment and gets an e-mail (SCRUM-50).
- Reviewer queue «На розгляді» with claim, release, hand-over and take-over of review requests (SCRUM-49)
- Awards of a faculty or department: a faculty secretary or dean (own or delegated role) enters an award for an active faculty or department of the role's scope through «Отримувач» in the award form (`GET /api/v1/awards/recipient-units`, `recipientOrganizationId`; V027 `awards.recipient_org_id`); the award belongs to the unit and is owned by whoever entered it (draft rights, GDPR export with `recipient_unit`), the scope is checked again at submission (422 `recipient-out-of-scope`), duplicates are compared within the unit, and `recipient` in award responses drives a unit chip in «Мої нагороди» and «Отримувач» on the award page. A request now passes over a level whose only reviewer would be the submitter (the only secretary of a faculty submits to the dean)
- Malware scanning and upload limits: every upload is streamed to ClamAV (`clamd` INSTREAM, new `clamav` service in both Compose files with signature updates, no published port in production) after the size check and before anything is stored; an infected file answers 422 `malware-detected` and is audited as `DOCUMENT_REJECTED` with the signature, an unreachable or slow scanner 503 `scanner-unavailable` (fail closed, 30 s, `clamav` in the actuator health); per user at most 50 MB of documents (409 `storage-quota`) and 20 uploads a minute (429 with `Retry-After`); messages in the documents section; `e2e.ps1`, `dev-up.ps1` and CI start the scanner
- Sign-in, error and 429 pages in the university brand: `APP_BRAND` (`app.brand.id`, same ids as `brand.json`, neutral fallback) picks brand tokens, logo, name and organisation; brand panel beside the form (a strip on phones), 44 px targets, light and dark following the device or the scheme chosen in the app on the same origin; fonts served from `/login-assets/` (nginx proxies it instead of `/css/`), no inline script or style ([UI guidelines](docs/frontend/UI_GUIDELINES.md) §7)
- University brands and dark mode: precompiled Material 3 themes per brand (ChNU: cobalt, navy side menu, cyan accent as a fill, Nunito; neutral fallback) chosen by `brand/brand.json` (name and organisation in both languages, logo, tab title); light, dark or device scheme from the user menu; a side menu from 960 px and a drawer below; award status chips coloured by status; fonts and icons self-hosted, Google Fonts removed from the page and the CSP; axe checks for each brand and scheme ([UI guidelines](docs/frontend/UI_GUIDELINES.md), ADR-016 addendum)
- «Документи» in the award form and on the award page: drag and drop, file picker and phone camera, type per file, checks in the browser before sending (format, 10 MB, 10 files), uploads one after another with progress and announcements, a new award is saved as a draft before its first file, refusals explained per file with retry where it can help, image preview, download through the API with the access token, deletion on the owner's draft; submitting an award without documents asks first
- Award documents: `POST`/`GET /api/v1/awards/{id}/documents` and `GET`/`DELETE /api/v1/documents/{id}` keep certificates and supporting files with an award in a private MinIO bucket (keys `awards/<award>/<UUID>`, server-side encryption with `MINIO_KMS_SECRET_KEY`); type from the content (PDF, JPEG, PNG, WEBP), 10 MB per file, 10 per award, one copy per award (V025: `document_type`, `description`, `uq_documents_award_checksum`); upload and deletion on the owner's draft only; downloads follow the award read rule, are sent as sandboxed attachments and audited (`DOCUMENT_DOWNLOAD`); objects are removed after deletion or rollback and swept daily when orphaned; nginx and Spring accept 11 MB requests (larger ones answer 413 problem details); the backend uses its own MinIO account limited to the bucket's objects (`minio-init`)
- Production configuration for the defense deployment (ADR-021): `docker-compose.prod.yml` (profile `production`, Caddy TLS, no published data ports, Redis password, secrets from `.env.prod`), SMTP with authentication and STARTTLS, quieter production logging, nginx keeps the TLS proxy's scheme and client address, optional fictional demo accounts (`db/seed/demo`, only with `DEMO_PASSWORD_HASH`); rehearsed locally, server provisioning deferred
- `tools/story-start.ps1` and `tools/story-ship.ps1`: the start of a story (branch, tracker status, PRD section) and its delivery (gate check, tracker and BACKLOG rows, commit, push, pull request, In Review) as one command each
- `tools/ua-drift.ps1` lists the Ukrainian document copies (`docs/ua`) that are behind their English source; `-Missing` also lists English documents without a copy
- Award status tracking: `GET /api/v1/awards/{id}/status` gives everybody who may read the award its review timeline: the approval path from the faculty secretary up to the category's minimum level with done, current and upcoming levels and their due dates, the current level's deadline (set at submission to 3 calendar days, `app.workflow.review-period`; existing requests back-filled by V024), the expected completion, an overdue flag with the delay reason (`NO_REVIEWER` when nobody holds the level's role for the unit, `REVIEW_OVERDUE`) and the reviewer decisions with comments; award list and detail requests gain `deadline`, `estimatedCompletion` and `overdue`. Angular «Статус розгляду» panel on the award page polled every 60 s while visible (announced changes, retry, stop on a final status or lost access), «Мої подання» card on the home page and expected date and «Затримка» chips in the award list
- Award history view: «Історія змін» on the award page lists the versions with actor, Kyiv time and the changed fields by name (paged, retry on failure, a dialog with every field of a version; non-owners from the submission on), and `audit:read` holders get a «Журнал аудиту» tab with expandable rows and «Експорт CSV» via `GET /api/v1/awards/{id}/audit-trail/export` (UTF-8 with BOM, `;`, formula cells escaped, newest 10 000 rows with `X-Audit-Truncated`, audited as `AUDIT_EXPORT`)
- Award version recording: every saved state of an award is kept in `award_versions` (V023; `CREATED`, `UPDATED` only when a field changed, `SUBMITTED`, and a `BASELINE` for existing awards) with the actor and a snapshot of the business fields; `GET /api/v1/awards/{id}/versions` lists them newest first with the field changes (owner in full, scoped readers from the submission on) and `GET /api/v1/awards/{id}/audit-trail` gives `audit:read` holders the audit rows of the award and its request, also after a draft was deleted. Table trigger rows now name the signed-in actor and the request correlation id, and `DELETE` rows point at the deleted record; new drafts start at `version` 1
- GDPR data portability: `GET /api/v1/users/me/export` downloads everything held about the caller as one JSON attachment (PRIVACY_BY_DESIGN §6.2, format 1.0: profile, roles, delegations with the other party by name only, awards in every status, document metadata, consents, devices and the caller's own activity with IP addresses), once a minute, audited as `DATA_EXPORT` with section counts and announced by email; «Мої дані» section with the download button on `/profile`
- Profile management: `PATCH /api/v1/users/me` corrects first and last name (registration rules, other properties refused with 422 `not-allowed`, one retry on a concurrent write) and audits `PROFILE_UPDATED` with the changed fields only; `POST /api/v1/users/me/email-change` (current password, lockout-counted) and the public `POST /api/v1/auth/email-change/confirm` move the sign-in address after confirmation from the new mailbox, warn the current address at request time (a password reset, "not me" revocation or lockout cancels a pending change), sign the user out everywhere and notify the old address (`EMAIL_CHANGE` tokens with `new_email_address`, V022); `GET /users/me` names the faculty. Angular `/profile` with the data card, name form and address dialog, public `/confirm-email-change`, «Мій профіль» in the user menu
- Award category suggestion: `GET /api/v1/award-categories/suggestions` ranks up to three active categories from the title and awarding organisation with the reasons `KEYWORD` (Ukrainian and English stems in `award_categories.keywords`, V021, seeded), `ORGANISATION` (the university unit the organisation names) and `HISTORY` (the caller's most used categories); 30 of 30 labelled awards find their level in the top three. Angular: suggestion chips under the category field, debounced 400 ms, never replacing a chosen category
- Award date and duplicate checks: award dates in the future or more than 50 years back are refused (`future`, `too-old`); drafts carry the warnings `RECENT_DATE` (last 30 days) and `POSSIBLE_DUPLICATE` (same owner, same date, `pg_trgm` title similarity ≥ 0.6, with the matching awards); a possible duplicate is submitted only with `acknowledgeDuplicate` (409 `award-possible-duplicate` otherwise) and the audit row records the confirmation. Angular: limited date picker, recent-date hint, duplicate note and confirmation dialog
- Award drafts and submission: `POST`/`GET /api/v1/awards` and `GET`/`PUT`/`DELETE /api/v1/awards/{id}` keep an award as a `DRAFT` owned by the caller (a title in one language is enough, fields checked as they are filled, 422 `validation-failed` per field); `POST /awards/{id}/submit` checks completeness (`award-incomplete`), sets the level base score and creates the request at the faculty secretary with an `AWARD_SUBMITTED` audit row, once only under a row lock (`award-stale`, `award-not-editable`); submitted awards are readable within the reader's organisation scope, drafts by the owner only. V020 adds `awards.organization_id`, draft-nullable columns with `ck_awards_title`/`ck_awards_complete` and `ck_awards_date` on the Kyiv calendar. Angular «Мої нагороди»: list with status chips and filters, mobile-first form with category picker, restore of interrupted input and a leave warning, confirmation and read-only view
- Award category catalogue: `GET /api/v1/award-categories` returns the active categories as a tree with Ukrainian and English names, cached for an hour with an `ETag` (304 on a match); all nine recognition levels carry their minimum approval level and impact base score; categories for speciality, college, local and regional recognition; the category seed upserts instead of truncating, so a seed change never touches awards; `openapi.yml` award schemas follow the schema of record (integer ids, award and request status sets, `awardingOrganization`, Ukrainian fields)
- Approval authority delegation: `GET`/`POST /api/v1/delegations` and `DELETE /api/v1/delegations/{id}` lend an approval role to a colleague for at most 90 days (`role_delegations`, V018; typed refusals `delegation-not-holder`, `delegation-bad-delegate`, `delegation-period`, `delegation-overlap`, `delegation-not-active`). The delegate's token gains the `delegations` claim, the borrowed `role_scopes` entry and the role's reading and approving permissions only — never user management, and a borrowed role cannot be lent on. A delegation expires by calendar date without any job; revoking it, or revoking the underlying role, signs the delegate out everywhere. Both are audited (`DELEGATION_CREATED`, `DELEGATION_REVOKED`) and emailed; Angular `/delegations` page with state chips, delegate dialog and the "acting for" banner in the header
- Role assignment and membership confirmation: `POST /api/v1/users/{id}/roles` and `DELETE /api/v1/users/{id}/roles/{roleId}` grant and take back roles below the caller's level inside their organisation subtree (typed refusals `role-above-level`, `role-organization-mismatch`, `role-already-assigned`, `role-last-own`); revocation ends the assignment yesterday and signs the holder out everywhere; both are audited (`ROLE_ASSIGNED`, `ROLE_REVOKED`) and emailed; `uk_user_roles_current` keeps a role unique per organisation (V017); Angular `/admin/users` and `/admin/users/:id` with filters, the unconfirmed badge, one-click confirmation and assign/revoke dialogs
- Organisation-scoped permission model: access tokens carry `role_scopes`; `@PreAuthorize` rules resolve "inside my subtree" and "below my level" from an in-memory organisation tree; every refusal is audited (`ACCESS_DENIED`) and answered with a typed 403 naming the missing permission or scope; `user:read:scope` and `user:manage:scope` for the approval roles; user directory `GET /api/v1/users` (scope, organisation, role, status, unconfirmed, free text; pages of up to 100) and `GET /api/v1/users/{id}` with the role history
- New-device sign-in notification: browsers are recognised by a fingerprint of browser and OS family plus accepted languages (`user_devices`); an unknown browser triggers a "New sign-in" email with browser, OS, IP, time and a 24-hour "This was not me" link (`/security/not-me`, `POST /api/v1/auth/security/revoke`) that ends every session, forgets the devices, disables the current password and sends a reset link; `SECURITY_REVOKE` audit event
- Login protection: account lockout after 5 failures in 15 minutes (30 minutes, Redis-backed, admins notified by email), 20 requests per minute per address on the authentication endpoints (429 with `Retry-After`), authentication events in `audit_logs` with IP, user agent and correlation id (`X-Correlation-Id`), monthly partitions through 2027-12 (V016)
- Password reset by a 1-hour email link (`/forgot-password`, `/reset-password`), neutral responses for unknown addresses, all sessions revoked on reset; the verification page now asks for the registration password before activating an account
- Employee self-registration with an institutional address and department, verification email (24-hour single-use link, Mailpit locally), resend with a one-minute throttle, public organisation directory; registration, pending and verification pages in Ukrainian and English
- Authorization server (OAuth 2.1 / OpenID Connect) with a public PKCE browser client, RS256 tokens, refresh-token rotation with reuse detection, server-side login page in Ukrainian and English, `GET /api/v1/users/me`; Angular auth shell with runtime localisation
- User domain entities (`User`, `Organization`, `UserRole`) and repositories over the existing schema; V014 adds the authorization-server tables, `one_time_tokens` and `user_devices`; demo accounts seeded in the `local` and `docker` profiles

### Changed
- The conditional document check guarantee bounds the share of wrong documents among those matching at its own epsilon, 5 % by default, so batch approval stays available once 3000 documents carry reviewer marks
- The dashboard timeline keeps a fixed height and scrolls inside, shows the newest award first and always links to all awards.
- Every page uses one page header: breadcrumb on detail and form pages, title, subtitle and actions with the same spacing and type, wrapping on a phone.
- Reviews and the reviewed award show one main action (approve, plus return on the award) and keep the others in a More actions menu; the award page uses the shared page header.
- A click anywhere on a row of My awards or Reviews opens the award; links keep middle click and keyboard use.
- Units are picked from one searchable faculty-department tree, and category filters are typeaheads (9.2.18).
- New award page: document preview beside the form with read fields outlined, a ready-to-submit panel without a document, UK/EN tabs, a category typeahead and a segmented recipient control (9.2.16).
- Privacy notice 1.2, the invitation mail and the compliance documents name the public task (GDPR Art. 6(1)(e)) as the basis of the award record
- Nightly document check threshold bounds the share of wrong awards among the matching ones once 3000 documents carry reviewer marks (Bonferroni over the tested values); the approval dialog states which bound holds (9.7.21).
- Duplicate model fitted from the heuristic start and 20 random EM starts, keeping the best run that passes the D-class check; the model report states how much the start matters (9.7.19).
- Review queue in check order ranks awards to check by a monotone (PAV) estimate of document error; awards of one step by deadline (9.7.20).
- Frontend unit-test coverage reported in CI and enforced by thresholds (lines 95.6 %, build fails below 94 %)
- The weekly duplicate-model refit waits for 10 000 candidate pairs (was 2000) (3.4.19)
- Growth and decline highlights switch to a beta-binomial test when a chi-square test finds the units of a level overdispersed (5.3.5)
- Board report: the faculty comparison shows the empirical-Bayes estimate per 100 members next to the raw rate and charts the faculties in its order
- OCR suggestions name the award by its kind as printed («Почесна грамота», «Сертифікат учасника») without the issuer, take the issuing unit above its parent body, and no longer turn award verbs or misread lines into titles; the field model is refitted on these readings and the shipped threshold is 0.96 (3.4.9)
- Analytics highlights carry their test: growth and decline by an exact binomial test with Benjamini-Hochberg, lagging units by an empirical-Bayes posterior, above average by a funnel limit; the comparison ranks by the estimate and the projection shows a 90 % interval with the chosen model (5.3.4)
- Document check and review pane use the calibrated probability that a read field is right (field model, APP_OCR_MODEL_ENABLED) (3.4.4)
- Wrong-field model trained on the private set of real certificates (leave-one-person-out AUC 0.946, Brier 0.057), with lookup baselines in the model report; the labelling tool renders PDF pages itself.
- OCR suggestions read misread script-font kind words (title marked at 75 %) and never take stamp text such as «Печатка» for the title; the field bench reaches 76 % (go).
- The getting-started tour shows each role its own stops: the award path for employees, the review queue and unit analytics for reviewers, users and compliance for the administrator and the data protection officer.
- Outgoing mail shows the sender name «Award Monitoring System» (`APP_MAIL_FROM_NAME`).
- The first visit after sign-in starts the language, brand and sign-in requests while the page loads; Lighthouse reports first and repeat visits separately.
- Route 53 health check with a mail alarm for the demo server; the uptime workflow runs daily and checks the certificate expiry.
- A click anywhere on a row of the users table or of the unit comparison tables opens the person or the unit.
- Shared award page shows the main document on a stage beside the facts, and the review path to the owner and reviewers (9.2.7)
- Demo mail through Gmail SMTP with an app password instead of Brevo (Feature 9.2)
- One «Аналітика» section: the university and unit pages share a side rail and layout, and /analytics lands by role (9.7.12).
- ChNU brand shows logo mark 9; the getting-started checklist is a brand card with a progress ring; switching units on unit analytics keeps the page in place (9.7.11)
- Award detail and privacy in two columns, the users toolbar under the title, command centre panes with the widget header, a 404 tile, and the gold logo on the sign-in page.
- Profile: a burgundy banner and sections chosen on the left (name, sign-in address, notifications as switches, privacy, roles), the section kept in the address.
- Hall of Fame: this year as the page hero with a progress ring, thick year bars, a this-year-against-last scoreboard and equal record cards.
- University analytics: one faculties tile with a previous-period tick, full-width year columns with the hatched projection, highlights capped at four with «Усі N».
- Unit analytics: small column charts per department, a podium of top performers, one department comparison table with inline bars and neutral chips, paired bars for levels and categories.
- My dashboard: awards by year as three number cards over thick year bars, categories as the top three cards and a ranked list.
- Shell and panes take the canvas look: no top bar, search, language, theme, notifications and the account at the bottom of the sidebar; every pane header has an icon, a tinted strip and the «Графік / Таблиця» switch.
- Compliance sections with counts and a retention run-duration chart, and delegations with a detail pane (period, days left, can and cannot), in the split layout (9.5.7).
- Unit analytics in the split layout with the department list and its approved counts; university analytics as a bento grid with faculty bars; period chips on both pages (9.5.6).
- Reviews show the selected request beside the queue, with its route and all decisions in the pane and the selection in the URL (9.5.5).
- Users page with the selected person in a pane beside the list, the account counts in the header and membership confirmation in the pane (9.5.4).
- Achievements as a story feed: recipient chips, the highlight of the month and the awards grouped by year under the total count (9.5.3).
- My dashboard in the split layout: profile, summary and facts beside the charts and the latest awards; widgets move within their column (9.5.2).
- Role-aware start pages and menu (no Home for roles with a start page, no personal sections for the administrator and the data protection officer), up to four Hall of Fame facts, sign-in page without the award count, personal awards in the local seed (SCRUM-161).
- Award list starts its status-count and category requests in separate tasks, shortening its longest load task; Lighthouse timeline and profile tools measure at the phone size (9.3.21)
- Remaining screens (dashboard, profile, notifications, delegations, compliance, admin, analytics, achievements, privacy, error pages) in the new look; Stylelint colour rules in the gate and CI.
- Review queue with document, fields and checklist, J/K/A/R shortcuts and a 10 s «Скасувати» before a decision is sent (9.3.6).
- Award list with status chips and counts, skeleton rows and empty states; «Шлях нагороди» on the award page; new awards start from their document with «Інший файл» (9.3.5).
- Sign-in page in the new look with the approved-award count and claim; account pages share its brand panel (9.3.4).
- Two-hue ChNU theme (burgundy light, aurora dark), Manrope and Onest fonts, Lucide icons (9.3.1)
- Award list on phones: filters behind a Filters button and 10 awards a page; plain dates formatted without Intl (9.2.1, Lighthouse /awards 76 to 79)
- Rate limits keyed by account, user and address: 600 sign-in requests a minute per address, 10 sign-in posts per account, 600 API requests and 5 reports or exports a minute per user, and the award_rate_limited_total metric.
- Authorization codes, access, id and refresh tokens are stored as SHA-256 hashes; existing sessions are converted in place (V050).
- The erasure request and the scheduled erasure share one set of checks (legal hold, last system administrator).
- Marking all notifications read from the toolbar menu keeps the menu open, and a failed mark-read is reported instead of being ignored
- Backend split into 13 Spring Modulith modules with verified boundaries and generated module diagrams (7.1.2)
- Award submissions are counted in Prometheus (awards.submissions by start level and resubmission); the review queue gauges are filled at startup, and the business meters that nothing recorded were removed.
- Shared helpers for award titles and links, problem messages, field errors and Kyiv dates; the gate runs the production build.
- The decision dialog (panel and batch) stays open until the answer, names the cause of a failure and keeps the typed comment, also across a sign-in.
- Every throttled request answers the same 429 `too-many-requests` problem with `Retry-After` and `retryAfter` (verification and confirmation emails, data export, sign-in endpoints, uploads); a multipart body over the limit answers 413 with `maxSize`; `RequestThrottle` moved to `common/limit`; shared document helpers in the backend tests, seed accounts exported from the E2E helpers and the document E2E tests run on fresh accounts; `tools/puml-check.ps1` checks that every diagram parses
- Documentation reconciled with the code after Epic 3: as-built container, deployment, ERD (V026), domain class, package, submission sequence, data-flow, state and use-case diagrams with document storage and the malware scanner; Documents folder in the Postman collection; `openapi.yml` rate limits as implemented; ADR-005/017 addenda (upload counter, `minio-init`, `clamav`, production overlay); as-built stack addendum in TECH_STACK; migration list to V026 with the demo seed; data architecture, project plan, code map and development environment updated; Ukrainian copies of the thesis-cited documents brought up to date and ADR-022 translated
- Review decisions of 2026-10-04 in the code: every recognition level is final at the faculty secretary except national and international (rector's secretary), base scores UNIVERSITY 50 and LOCAL 60 (V026 rescores submitted awards); review periods count working days (`app.workflow.review-working-days`, default 3, Monday to Friday, same Kyiv time); roles each role may grant (secretaries confirm `EMPLOYEE`, the dean appoints faculty secretaries, the rector deans and the rector's secretary, the administrator any role) in the API and the assign dialog; the system administrator no longer reads awards (keeps the audit trail); "this was not me" links survive an address change, a new one goes to the old address with the notice, and using one moves the account back; GDPR export format 1.1 with `award_versions`; «Мої нагороди» pages with a paginator instead of the first 100; V026 removes historical password hashes from `users` audit snapshots; local seed adds `gdpr@chnu.edu.ua`
- Decisions of the design review of 2026-10-04 recorded: ADR addenda (006 Spring events with a publication registry, Kafka only for external consumers; 007 PostgreSQL full-text search evaluated first; 008 reverse proxy confirmed; 018/020/021 production on university infrastructure, one deployment per university), proposed ADR-022 (modular monolith, deployment per university, service extraction criteria), RBAC matrix (final approval by recognition level, roles each role may assign, system administrator without award reading), revised Feature 2.1 D-3 and 2.3 D-2 (working-day review period), Epic 9 production hardening in the plan and backlog; the behaviour changes follow in a Sprint 4 fix story
- CI blocks on lint and end-to-end tests: the frontend job fails on any ESLint or Prettier finding, and a `Playwright E2E` job runs the whole browser suite against PostgreSQL, Redis, Mailpit, MinIO, the backend on the `local` profile and the nginx configuration, uploading the HTML report, traces and backend log when it fails (ADR-019 addendum); the audit-log step of the award history test checks the row it expanded instead of the first row
- `tools/e2e.ps1 -Grep <pattern>` runs only matching Playwright tests; a running `award-backend` container is paused for the run instead of blocking it. `tools/reset-db.ps1` restarts a running `award-backend` so the rebuilt database gets its migrations at once
- Documentation reconciled with the code after Epic 2: ADR addenda for the deferred stack (Kafka, Elasticsearch, gateway, Kubernetes, cloud) and the embedded authorization server, as-built ERD, domain class, package, container, submission sequence and data-flow diagrams, planned operations marked in `openapi.yml`, Postman collection on the OAuth 2.0 PKCE flow, RBAC award read rows
- Ukrainian copies of the thesis-cited documents (`docs/ua`) brought up to date with Epics 1 and 2: ADR addenda, data dictionary, database standards, architecture and migration strategy, authentication and privacy design, RBAC matrix, project plan, data governance and the as-built diagrams
- The audit trigger no longer copies `password_hash` into the snapshots of `users` rows (V022); rows written earlier are unchanged
- `openapi.yml` marks optional values with OpenAPI 3.1 type arrays (`type: [string, 'null']`) instead of the 3.0 `nullable` keyword, which 3.1 validators reject
- Self-registration no longer grants the `EMPLOYEE` role: an institutional address proves employment, not membership of a department, so the first role is the confirmation by somebody who may manage it (`membershipConfirmed` on `GET /users/me`, banner on the home page). Registering an address whose `PENDING` account has an expired verification link replaces that account instead of answering 409
- Registration resend and password-reset request are no longer refused with 500 while Redis is unavailable: their one-per-minute throttle fails open like the login counters, with an error log entry
- Backend quality gates are now enforced in `mvn verify`: unit, integration (`*IT`) and functional (`*FT`) tests on TestContainers, JaCoCo line coverage ≥ 85%, Checkstyle, PMD 7 and SpotBugs with zero tolerance
- Base package renamed to `ua.edu.chnu.awards`
- Frontend runs client-side only; SSR scaffold removed (ADR-013 addendum)
- Docker Compose adds Mailpit (SMTP) and MinIO (S3) for local development
- CI backend job runs a single `mvn verify`; static analysis is a blocking step
- README rewritten as a plain project description: scope, delivered epics, technology, local start and a map of the main documents; the phase-by-phase lists of the planning stage are left to the documents themselves

### Fixed
- Board report PDF: the key figures follow the title block on page 1 instead of a mostly blank cover page
- The privacy centre has its own side-menu and command-palette entry; the development build calls the API on 127.0.0.1.
- The unit filter on the achievement and review lists uses the same outline look as the other filter fields.
- Unit analytics: the period and comparison selects share the toolbar row with Customise instead of stacking above it.
- A rollback dispatch with restore_database no longer fails in the deploy script test before reaching the server.
- Demo deploys run every step (a pre-deploy call no longer swallows the rest of the script) and fail when a service is not on the release image.
- A customised Unit analytics layout saves each widget once, and the unit list keeps its side column while a unit loads or fails (9.2.27)
- Analytics panes, role panel buttons and the review filters keep a gap at every width (9.2.17).
- University forecast and its 90 % interval for the running year never fall below the awards already approved that year (9.2.15)
- Document check threshold calibrated on a random audit sample; batch approvals no longer count as reviewer marks (3.4.18)
- Document check: when no threshold passes the learn-then-test walk, no award matches, including awards read with probability 1, and bulk approval stays off until the next calculation finds one
- A document thumbnail clicked while its file is loading opens the viewer once the file arrives, and a refused held decision keeps its message when the shown request left the queue meanwhile
- The kind read from the image as «Dyplom» suggests the Ukrainian title «Диплом» (3.4.16).
- The field mark in the document check panel names the reviewer who holds the request on a 409 request-claimed and reloads the pane (SCRUM-234).
- The award form and the status of a new reading judge a recognised field by its calibrated probability against the threshold in force, as the review pane does (SCRUM-233).
- The private dataset run names the files it skips for their format on the console (3.4.12).
- Threshold calibration skips while the field model is off; award titles and issuers are stored in NFC so decomposed copies are found as duplicates; a missing issuer counts as missing in the duplicate model.
- Review labels: documents are verified only on the final approval, only the fields the pane showed are confirmed, marks reset on a new reading, and an issuer alias needs two owners (3.4.7)
- A refused field mark or hand-over keeps its reason on screen instead of the generic 'request no longer in the queue' notice.
- The OCR engine answers an upload over the size limit with a 413 the client receives, instead of resetting the connection (SCRUM-223).
- Issuer alias votes follow the recognised text, one certificate per award votes, and vote values are normalised
- OCR engine reads an image again as one block, then as sparse text, when the automatic page layout finds no text (stamped, skewed scans)
- Dashboard preferences are saved per field, so a theme picked on a stale page keeps another device's layout, and a failed save returns to the last saved choice with a notice (9.4.9).
- Review queue: the in-rework count stays current after a decision, a link to an award no longer in the tab shows a notice, and the document sweep runs at 04:30 Kyiv time
- Backup health and the restore lock survive a deploy (state on its own volume); a restore names an unreachable remote; mail failures and lockout notices log no e-mail address
- A secretary or administrator can move a confirmed employee to another department from the user card; the role dialog notes that an extra Employee role does not move the person.
- User and people searches find names typed with combining marks, and registration, profile and added-person names accept them (stored composed).
- Back from a person's, request's or delegation's pane at phone width returns to the list at the same scroll position, with the focus on the chosen row.
- Dashboard header shows approved and under-review counts and keeps the period and actions beside the title at 1280 px
- Reviews and users close a selected request or person that left the list after a refresh, with a snack bar that says why.
- The side-menu logo opens the signed-in person's home (9.4.8).
- The «Awards this year» card names the compared months and shows this year's count for them («22 за січень–жовтень 2026 · 28 за ті самі місяці 2025»); no comparison in January.
- Spreadsheet import reads text saved with decomposed letters (NFD) as composed text, so such rows match stored people and awards (2.5.6).
- A decision held in the review queue when a revoked role or delegation ends the session is named after the next sign-in, instead of disappearing silently
- Review queue shortcuts (J/K/A/R) keep working after a checklist item is ticked.
- Record pages show the not-found card for a missing record; the command palette finds sections from text typed in decomposed form
- End-to-end review queue specs filter by unit and walk every page; specs wait for the app shell after signing in
- Spring Boot 3.5.16 and patched Tomcat, Netty and Alpine packages: the images carry no fixable critical vulnerabilities
- The unit picker of the award form shows a unit the person can no longer choose as no longer available instead of an empty value (8.1.9).
- A backend answer that arrives after the browser lost its connection no longer ends the offline state (8.1.8).
- Unknown paths show the not-found page with its own title instead of redirecting to the home page (8.2.4).
- A restored award copy for a unit the person can no longer choose shows the recipient message and can be saved for the person (8.1.7).
- Opening a saved draft without a connection shows the network message with Try again instead of an empty form; the draft loads when the connection returns (8.1.6).
- Signing out from an award form with unsaved values asks first; staying keeps the session and the local copy, online and offline (8.1.5).
- A new award whose save answer was lost, or that two offline tabs save, is created once (Idempotency-Key on POST /awards).
- Award search finds joined tokens (2024-2025, 3.5, chnu.edu.ua), letters typed in decomposed form and owner names with any apostrophe or spacing
- Analytics pages switch every label to English and back without a reload; a double click on «Звіт для ради» sends one export (5.3.4)
- Flaky and failing end-to-end specs fixed at the cause; progress bars have an accessible name and the review queue fits at 1280 px.
- Revoking the last active SYSTEM_ADMIN or GDPR_OFFICER is refused with 409 role-last-holder, and such revocations wait for running erasures.
- Unit analytics: Retry also reloads a failed unit list, the export and department links keep the shown years over New Year, and a single-year report header reads 2026 instead of 2026–2026.
- Dashboard and summary refuse a future or reversed period, keep the widget choice safe after a failed load, report a failed public-awards check, wait with Print for the figures, and group categories beyond the 12 largest into Other.
- Nightly erasure run moved from 03:30 to 02:30 Kyiv time, so it no longer skips the spring-forward night or runs twice on the fall-back night (6.2.4).
- Mails no longer wait for a reverse DNS lookup of the server: the Message-ID host comes from the sender address and the SMTP greeting host from APP_MAIL_EHLO_HOST (SCRUM-93)
- A notification page past the end (e.g. `?page=999`) moves to the last page instead of showing an empty list without a paginator (SCRUM-84).
- Saving notification preferences sends only the changed types, so a stale tab no longer reverts changes made in another tab
- Passed-on award notifications name the level the award moved to (uk + en).
- A reviewer at the same level can take over a request whose holder lost the approving role (4.1.6).
- An undelivered mail is logged once, without a second ERROR stack trace from the async handler (7.1.3).
- A repeated department move answers 409 membership-already-confirmed instead of role-already-assigned (SCRUM-81).
- The forgot-password form shows a retry-later message instead of a raw key when the request is rate limited.
- The edit form of a returned or withdrawn draft no longer offers «Видалити чернетку», which could only end in an error (#199).
- The review list stacks the deadline chips and lets «Керівника повідомлено …» wrap, so every column fits at 1280 px without a horizontal scrollbar (#202).
- Achievement cards switch the title, unit and category to the new language at once instead of after a reload (#204).
- Anonymous calls to the organisation list count against the public rate limit of the client address (4.3.6).
- A retry on the achievements pages no longer replaces the list of a later filter change (SCRUM-62)
- Correction form, history, delegations and the admin user page show dates day first; datepicker labels are translated; translation files are revalidated after a release (SCRUM-60)
- Releasing or handing over a review nobody holds answers 409 instead of 500; after a batch with failed items the queue reloads so a retry uses current versions (Feature 4.1 validation)
- Role assignment and delegation dialogs start on the Kyiv calendar day like the server, so a browser in another time zone or after 21:00 UTC no longer proposes a start date the server refuses as past; CI mounts the nginx `backend-proxy.conf` snippet for the browser tests, and the delegation and role FTs compare with the Kyiv date at any hour
- Documents after the Feature 3.1 validation: an upload to a draft deleted in another window clears the documents section, turns the form into a new draft and saves it again on «Спробувати ще раз» instead of retrying a missing award; an upload to a draft submitted elsewhere opens the award page; a file added while «Зберегти чернетку» is still saving waits for that save; downloads through the frontend nginx keep the backend's `sandbox` policy without a second site policy; storage-down behaviour (upload and download 503, deletion leaving the object for the sweep) is tested. Refactored: one Redis fixed-window counter for the sign-in and upload limits, one confirmation dialog helper, shared document test fixtures and E2E helpers, award permission expressions in one place
- CI after the malware scanning story: the documents E2E spec is formatted, the phone test «f9» waits for the cancelled dialog to close before reopening it, and `tools/e2e.ps1` uses `D:\Tools\ms-playwright` when `PLAYWRIGHT_BROWSERS_PATH` is not set
- Manual runs of Features 2.1 and 2.2: «Зберегти чернетку» works right after an incomplete «Подати»; «Скасувати» leaves the award form; Swagger UI is served at `http://localhost/swagger-ui/` so its sign-in stays on one origin
- Dates are shown and typed day first in the UI language (`дд.мм.рррр`, `dd/mm/yyyy`) with a calendar picker instead of the browser's own date field; form values stay ISO dates and unreadable input is explained
- Swagger UI authorization: the token request's CORS preflight with `X-Requested-With` is accepted
- Database views and functions follow the award model: `vw_active_awards`, `vw_pending_requests` and `vw_award_statistics` take the organisation from `awards.organization_id` (the department of the submission) instead of the owner's current one; `fn_calculate_impact_score` uses the application's base scores; `fn_can_user_approve_award` reads the award organisation, accepts a delegation in effect, and refuses the owner, users who cannot sign in and requests that are no longer open
- Award screens after the Epic 2 refactor sweep: the submission confirmation shows a server failure as an error instead of «Не знайдено»; the award form's date limits follow the Kyiv day when the form stays open past midnight; the edit page is guarded by `award:update:own`, the permission its save needs
- Award status after the Feature 2.3 validation: review periods count Kyiv calendar days, so a period across a clock change ends on the right date; an overdue current level shows its revised due date; a request without a stored deadline answers the deadline its estimate uses; a returned request says «Очікує ваших виправлень» on the home card and in the award list; after a 403 or 404 the panel clears the timeline and names the reason; a changed delay reason is announced
- Award history after the Feature 2.2 validation: a page of the history or the audit log refused with 404 or 403 says that the award or the access is no longer available instead of offering a retry that cannot succeed; «Експорт CSV» reloads the audit log from its first page, so the export's own row is shown and no row repeats; downloads release the file only after the browser has taken it (an unattached link revoked at once could cancel it in Firefox and Safari)
- A sign-in in the same second as a sign-out-everywhere (password reset, "this was not me", address change, role or delegation revocation) was refused with 401: access tokens carry `iat_ms` and the not-before instant is kept in milliseconds
- Address change after the Feature 1.3 validation: a lock set by five wrong passwords on the sign-in form cancels a pending address change and a link opened while the address is locked answers 410 and a new request 423 `account-locked` (no further password guesses); confirming a change also cancels the «Це був не я» links mailed to the old address; the confirm page answers the account id (`EmailChangeResponse.userId`) and keeps the local session of a different signed-in user; a request or export that does not commit gives its one-minute claim back (`RequestThrottle.claimForTransaction`, also for registration resend and password reset)
- Awards after the Feature 2.1 validation: the confirmation page confirms only the caller's own submitted award (a draft opens its form, anything else «Не знайдено»); a 502, 503 or 504 from the proxy while the backend restarts reads as «Сервер недоступний»; a draft deleted in another window turns the typed values into a new unsaved draft; signing out with a filled form no longer re-saves the local copy, and signing in removes the copies of other users; suggestion requests send at most 300 characters per field; a non-numeric or overflowing id answers 400 `invalid-parameter` as problem details; «Вийти» after being signed out everywhere ends on the login page instead of an error page. Added: «Видалити чернетку» on the draft form and detail with a confirmation, and «Показано перші 100 з N» when the list holds more than one page
- Roles and delegations after the Feature 1.2 validation: a stale membership confirmation no longer moves a user back (409 `membership-already-confirmed`; a department move names `fromOrganizationId`) and a move takes back delegations received for organisations where the user no longer holds a role; a role revoked before it started cannot be revoked twice; deleted accounts are neither listed nor readable by id; two simultaneous delegation revocations end it once (row locks on every revocation path); the browser app reloads the page after a 409, answers a 401 with one refresh (shared with the expiry timer) before signing out and keeps the session when a refresh fails for a network reason, translates 429 in the admin and delegation dialogs and shows «Не знайдено» for a non-numeric user id; the `local` profile keeps its generated signing key across restarts
- Sign-in flow after the manual run: the browser app returns to the login page when its refresh token stops working instead of showing an empty page, and starts even when its stored token has expired; a login form posted with a stale CSRF token (after a server restart) explains that the page expired; signing in at `/login` directly, `/login` while signed in and `/` all land on the app; the authorization server has a branded error page; a password reset refuses the current password (`password-same-as-current`); a reset or "this was not me" now refuses access tokens issued before it at once (`auth:nbf:` in Redis, fail-open); the dev start script warns when `localhost:6379` is not the compose Redis; a 429 from the request limit now carries the CORS headers so the browser app can tell it from an outage, and the `local` profile allows 120 requests a minute; login sessions are tracked by cookie only (no `;jsessionid=` in URLs)
- Authorization server: the PKCE verifier was not checked on the browser client's code exchange; refresh is refused for suspended, inactive or deleted accounts; id tokens are no longer accepted as API bearer tokens; account status is disclosed only after a correct password; production refuses to start without a configured signing key and hides stack traces and Swagger; nginx sends the security headers on every response with a strict script policy
- Swagger UI shows an Authorize button that signs in through the authorization server (PKCE) or accepts a pasted token
- Container stack: nginx proxies the authorization-server endpoints, the docker profile logs to the console, allowed origins and redirect URIs cover both `http://localhost` and the dev server

### Removed
- H2 test database; tests use PostgreSQL and Redis containers

### Planned
- Phase 18: Portfolio Preparation & Presentation
- Phase 19: Final Review & Sign-off

## [0.18.0] - 2026-01-10 - Sprint 1: Development Environment

### Added
- Spring Boot 3.5 project with PostgreSQL 17
- Angular 20 frontend scaffold
- GitHub Actions CI/CD pipeline
- SonarQube integration (85% coverage gate)
- Flyway migration framework

### Infrastructure
- Docker Compose for local development
- Redis caching layer configured

**Sprint Stats**: 14 points | 7 stories | Velocity: 14

## [0.17.0] - 2026-01-06 - Phase 17 Complete: Documentation & Knowledge Management

### Added
- **API Documentation (`docs/api/`)**
  - `openapi.yml` - Complete OpenAPI 3.1 specification:
    - 25+ REST endpoints across 6 resource categories
    - Authentication (login, refresh, logout)
    - Awards CRUD and workflow operations
    - Documents upload and management
    - Users profile and admin management
    - Reports and analytics endpoints
    - RFC 7807 Problem Details error format
    - Reusable components and schemas
  - `postman-collection.json` - API testing collection:
    - 20+ requests organized by resource
    - Automated test scripts for validation
    - Environment variable support
    - Token auto-population after login

- **Operations Documentation (`docs/operations/`)**
  - `TROUBLESHOOTING.md` - Comprehensive troubleshooting guide:
    - Quick reference table for common issues
    - Authentication, server, performance, connectivity sections
    - Kubectl commands and diagnostic queries
    - Kibana log queries and Grafana dashboard links
    - Common error codes with actions
  - `runbooks/DEPLOYMENT_RUNBOOK.md` - Deployment procedures:
    - Pre-deployment checklist
    - Blue-Green deployment steps
    - Database migration procedures
    - Emergency hotfix deployment
    - Post-deployment verification
  - `runbooks/INCIDENT_RESPONSE_RUNBOOK.md` - Incident response:
    - 4 severity levels (P1-P4) with response times
    - Incident workflow diagram
    - P1-P3 specific procedures with commands
    - Post-incident checklist
    - Post-mortem template

- **User Documentation (`docs/user/`)**
  - `USER_GUIDE.md` - End-user documentation:
    - Getting started and login instructions
    - Award submission workflow (4 steps)
    - Document management guidelines
    - Status tracking and meanings
    - Profile and notification settings
    - FAQ with 10+ common questions
  - `ADMIN_GUIDE.md` - Administrator guide:
    - Role hierarchy and permissions
    - User management (CRUD, bulk operations)
    - Award category management
    - Workflow configuration
    - Reports and analytics
    - GDPR compliance tasks
    - Audit log searching
  - `training/README.md` - Training materials:
    - 3 training tracks (End User, Reviewer, Admin)
    - Quick start guides for each role
    - Training schedule and onboarding
    - Hands-on exercises
    - Certification requirements

- **Technical Writing Standards (`docs/TECHNICAL_WRITING_STANDARDS.md`)**
  - Document structure and header template
  - Writing style principles and voice
  - Formatting standards (headings, code blocks, tables)
  - Terminology consistency guidelines
  - Bilingual support instructions
  - Review process and quality checklist

- **Ukrainian Translations (`docs/ua/`)**
  - `user/USER_GUIDE_ua.md` - User guide translation
  - `user/ADMIN_GUIDE_ua.md` - Admin guide translation
  - `user/training/README_ua.md` - Training materials translation
  - `TECHNICAL_WRITING_STANDARDS_ua.md` - Writing standards translation
  - `operations/runbooks/INCIDENT_RESPONSE_RUNBOOK_ua.md` - Incident response translation

### Deliverables Completed
- [x] API specification (`docs/api/openapi.yml`)
- [x] Postman collection (`docs/api/postman-collection.json`)
- [x] Troubleshooting guide (`docs/operations/TROUBLESHOOTING.md`)
- [x] Deployment runbook (`docs/operations/runbooks/DEPLOYMENT_RUNBOOK.md`)
- [x] Incident response runbook (`docs/operations/runbooks/INCIDENT_RESPONSE_RUNBOOK.md`)
- [x] User guide (`docs/user/USER_GUIDE.md`)
- [x] Administrator guide (`docs/user/ADMIN_GUIDE.md`)
- [x] Training materials (`docs/user/training/README.md`)
- [x] Technical writing standards (`docs/TECHNICAL_WRITING_STANDARDS.md`)
- [x] Ukrainian translations (5 documents)
- [x] Updated README with Phase 17 completion status
- [x] Updated CHANGELOG with Phase 17 deliverables

### Portfolio Value
This phase demonstrates:
- **API design** with comprehensive OpenAPI 3.1 specification
- **Developer experience** through Postman collection with automated tests
- **Operational excellence** with deployment and incident response runbooks
- **User-centric documentation** with guides for all user types
- **Training development** with structured learning paths and certification
- **Documentation standards** ensuring quality and consistency
- **Bilingual capability** with complete Ukrainian translations

### Statistics
- **25+ API endpoints** documented in OpenAPI specification
- **20+ Postman requests** with automated test scripts
- **3 runbooks** covering deployment, troubleshooting, and incidents
- **3 user docs** (User Guide, Admin Guide, Training)
- **3 training tracks** for different user roles
- **5 Ukrainian translations** for Phase 17 documentation

## [0.16.0] - 2026-01-06 - Phase 16 Complete: Release & Deployment Strategy

### Added
- **Release Management Framework (`docs/deployment/RELEASE_MANAGEMENT.md`)**
  - Semantic Versioning 2.0.0 strategy
  - 4 release types: Major, Minor, Patch, Emergency
  - Release workflows with approval gates
  - Branch strategy (main, release/*, develop, feature/*, hotfix/*)
  - Pre-release, release day, and post-release checklists
  - DORA metrics targets

- **Environment Promotion Strategy (`docs/deployment/ENVIRONMENT_PROMOTION.md`)**
  - 5-stage pipeline: DEV → INT → UAT → PREPROD → PROD
  - Environment definitions with data and access policies
  - Promotion gates with automated and manual criteria
  - Environment configuration matrix (replicas, resources, logging)
  - Deployment triggers and automation
  - Rollback strategy per environment

- **Kubernetes Manifests (`infra/k8s/`)**
  - `deployment.yml` - Production-grade K8s deployment:
    - Namespace configuration
    - Backend Blue-Green deployments (blue/green)
    - Frontend deployment with nginx
    - Services (ClusterIP)
    - Ingress with TLS
    - Service accounts
    - ConfigMap for application settings
    - HorizontalPodAutoscaler (3-10 replicas)
    - PodDisruptionBudget (min 2 available)
    - NetworkPolicy for backend isolation
  - `secrets.yml` - Secret templates (database, Redis, JWT, API keys)

- **Dockerfiles**
  - `backend/Dockerfile` - Multi-stage Java 21 build:
    - Maven build stage with dependency caching
    - Layered JAR extraction for optimal caching
    - Eclipse Temurin JRE 21 Alpine runtime (~200MB)
    - Non-root user security
    - Health check configuration
    - JVM container optimizations
  - `frontend/Dockerfile` - Multi-stage Angular build:
    - Node 20 Alpine build stage
    - Production Angular build
    - nginx Alpine runtime (~25MB)
    - Non-root nginx user
    - Health check configuration
  - `frontend/nginx.conf` - Production nginx:
    - Gzip compression
    - Security headers (CSP, X-Frame-Options, etc.)
    - Static asset caching (1 year)
    - Angular routing support (SPA)
    - API proxy configuration

- **Ukrainian Translations (`docs/ua/`)**
  - `monitoring/MONITORING_OBSERVABILITY_ua.md` - Phase 15 translation
  - `deployment/RELEASE_MANAGEMENT_ua.md` - Release management
  - `deployment/ENVIRONMENT_PROMOTION_ua.md` - Environment promotion

### Deliverables Completed
- [x] Release Management Framework (`docs/deployment/RELEASE_MANAGEMENT.md`)
- [x] Environment Promotion Strategy (`docs/deployment/ENVIRONMENT_PROMOTION.md`)
- [x] Kubernetes deployment manifests (`infra/k8s/deployment.yml`)
- [x] Kubernetes secrets template (`infra/k8s/secrets.yml`)
- [x] Backend Dockerfile (`backend/Dockerfile`)
- [x] Frontend Dockerfile (`frontend/Dockerfile`)
- [x] Nginx configuration (`frontend/nginx.conf`)
- [x] Ukrainian translation - Monitoring (`docs/ua/monitoring/MONITORING_OBSERVABILITY_ua.md`)
- [x] Ukrainian translation - Release Management (`docs/ua/deployment/RELEASE_MANAGEMENT_ua.md`)
- [x] Ukrainian translation - Environment Promotion (`docs/ua/deployment/ENVIRONMENT_PROMOTION_ua.md`)
- [x] Updated README with Phase 16 completion status
- [x] Updated CHANGELOG with Phase 16 deliverables

### Portfolio Value
This phase demonstrates:
- **Release engineering** with semantic versioning and release type classification
- **Environment management** through structured promotion pipeline
- **Kubernetes expertise** with production-grade manifests and security policies
- **Container optimization** using multi-stage builds and minimal images
- **Infrastructure as Code** with declarative Kubernetes resources
- **Security practices** with non-root containers, network policies, and secrets management
- **Operational readiness** with HPA, PDB, health checks, and rollback strategies

### Statistics
- **2 deployment docs** covering release management and environment promotion
- **4 release types** with defined workflows and approvals
- **5 environments** in promotion pipeline with gate criteria
- **10+ Kubernetes resources** in deployment manifest
- **2 Dockerfiles** with multi-stage builds
- **3 Ukrainian translations** for Phase 15-16 documentation

## [0.15.0] - 2026-01-06 - Phase 15 Complete: Monitoring & Observability Strategy

### Added
- **Observability Stack (`infra/docker-compose.monitoring.yml`)**
  - Prometheus for metrics collection with 15-day retention
  - Grafana for visualization with provisioned datasources
  - Jaeger for distributed tracing via OpenTelemetry
  - ELK Stack (Elasticsearch, Logstash, Kibana) for log aggregation
  - Alertmanager for alert routing and notifications

- **Prometheus Configuration (`infra/prometheus/`)**
  - `prometheus.yml` - Scrape configuration for Spring Boot Actuator
  - `alert-rules.yml` - Comprehensive alerting rules covering:
    - Application health (service down, error rate, response time)
    - JVM resources (memory, GC, threads)
    - Database connections (pool exhaustion, slow queries)
    - Business metrics (award backlog, submission failures)
    - Security alerts (authentication failures, unusual traffic)

- **Alertmanager Configuration (`infra/alertmanager/alertmanager.yml`)**
  - Severity-based routing (critical, warning)
  - Team-based channels (backend, security, business)
  - Inhibition rules to reduce alert noise
  - Webhook receivers (extensible to Slack, PagerDuty, email)

- **Logstash Pipeline (`infra/logstash/logstash.conf`)**
  - TCP/UDP input for Spring Boot JSON logs
  - Field extraction and normalization
  - Elasticsearch output with daily index rotation

- **Grafana Dashboards (`infra/grafana/`)**
  - Datasource provisioning (Prometheus, Jaeger, Elasticsearch)
  - Application overview dashboard with key metrics panels

- **Micrometer Configuration (`backend/.../config/`)**
  - `MetricsConfiguration.java` - Common tags, meter filters, @Timed support
  - `ObservabilityConfiguration.java` - @Observed annotation support

- **Business Metrics Service (`backend/.../metrics/BusinessMetricsService.java`)**
  - Award submission counters (success/failed)
  - Award approval counters (by level and decision)
  - Pending requests gauge
  - Document processing timer and failure counter
  - User registration and session metrics

- **Structured Logging (`backend/.../resources/logback-spring.xml`)**
  - Development profile: Human-readable colored console output
  - Production profile: JSON format with LogstashEncoder
  - MDC context fields: trace_id, span_id, user_id, request_id
  - Async appender for high-throughput Logstash delivery
  - Rolling file appender with compression

- **Application Configuration Updates**
  - Actuator endpoints: health, metrics, prometheus, loggers
  - Prometheus metrics export with SLO histograms
  - OpenTelemetry tracing configuration
  - Health probes for Kubernetes (liveness, readiness)

- **Dependencies Added to `pom.xml`**
  - `spring-boot-starter-actuator` - Production-ready features
  - `spring-boot-starter-aop` - Aspect support for metrics
  - `micrometer-registry-prometheus` - Prometheus exporter
  - `micrometer-tracing-bridge-otel` - OpenTelemetry bridge
  - `opentelemetry-exporter-otlp` - OTLP trace export
  - `logstash-logback-encoder` - JSON logging

- **Documentation (`docs/monitoring/MONITORING_OBSERVABILITY.md`)**
  - Observability architecture overview
  - Metrics configuration and usage examples
  - Distributed tracing with OpenTelemetry
  - Structured logging strategy
  - Alerting rules and SLA targets
  - Grafana dashboard creation guide
  - Kibana log analysis queries
  - Production recommendations and troubleshooting

### Deliverables Completed
- [x] Observability Stack (`infra/docker-compose.monitoring.yml`)
- [x] Prometheus configuration (`infra/prometheus/prometheus.yml`)
- [x] Alerting rules (`infra/prometheus/alert-rules.yml`)
- [x] Alertmanager configuration (`infra/alertmanager/alertmanager.yml`)
- [x] Logstash pipeline (`infra/logstash/logstash.conf`)
- [x] Grafana provisioning (`infra/grafana/provisioning/`)
- [x] Grafana dashboard (`infra/grafana/dashboards/application-overview.json`)
- [x] Metrics configuration (`MetricsConfiguration.java`, `ObservabilityConfiguration.java`)
- [x] Business metrics service (`BusinessMetricsService.java`)
- [x] Structured logging (`logback-spring.xml`)
- [x] Updated `application.yaml` with observability settings
- [x] Updated `pom.xml` with observability dependencies
- [x] Monitoring documentation (`docs/monitoring/MONITORING_OBSERVABILITY.md`)
- [x] Updated README with Phase 15 completion status
- [x] Updated CHANGELOG with Phase 15 deliverables

### Portfolio Value
This phase demonstrates:
- **Observability expertise** with complete monitoring stack implementation
- **Metrics engineering** using Micrometer with custom business metrics
- **Distributed tracing** via OpenTelemetry and Jaeger integration
- **Log management** with structured JSON logging and ELK pipeline
- **SLA monitoring** through Prometheus alerting rules (99.9% uptime, <200ms P99)
- **Infrastructure knowledge** with Docker Compose orchestration
- **Production readiness** with environment-specific configurations

### Statistics
- **1 Docker Compose file** orchestrating 7 monitoring services
- **5 alerting rule groups** with 15+ alert definitions
- **7 custom business metrics** for award system monitoring
- **3 environment profiles** for logging (dev/staging/production)
- **1 Grafana dashboard** with 8 panels
- **6 new dependencies** added for observability

## [0.14.0] - 2026-01-06 - Phase 14 Complete: CI/CD Pipeline Design

### Added
- **CI/CD Pipeline Architecture (`.github/workflows/ci-cd.yml`)**
  - Multi-stage pipeline for Java Spring Boot + Angular applications
  - Backend build with Maven, JUnit tests, JaCoCo coverage
  - Frontend build with npm, linting, and Angular production build
  - Code quality analysis with Checkstyle, PMD, SpotBugs, SonarQube
  - Security scanning with OWASP Dependency Check and Trivy
  - Docker image builds with GitHub Container Registry
  - Kubernetes deployment with Blue-Green strategy
  - Environment-specific deployments (staging, production)
  - Automatic rollback on health check failures

- **Quality Gates Configuration**
  - SonarQube integration with 85% coverage threshold
  - Quality gate wait enabled for pipeline blocking
  - External analyzer integration (Checkstyle, PMD, SpotBugs reports)
  - OWASP Dependency Check report integration

- **Deployment Strategies Documentation (`docs/deployment/DEPLOYMENT_STRATEGIES.md`)**
  - Blue-Green deployment (primary production strategy)
  - Canary deployment for high-risk features
  - Rolling deployment for routine updates
  - A/B testing for feature experiments
  - Environment promotion flow (Dev → Staging → UAT → Production)
  - Rollback procedures and health check configurations
  - DORA metrics targets defined

- **Ukrainian Translation (`docs/ua/deployment/DEPLOYMENT_STRATEGIES_ua.md`)**
  - Complete Ukrainian translation of deployment strategies

### Deliverables Completed
- [x] CI/CD Pipeline (`.github/workflows/ci-cd.yml`)
- [x] Quality Gates (existing `sonar-project.properties` referenced)
- [x] Deployment Strategies (`docs/deployment/DEPLOYMENT_STRATEGIES.md`)
- [x] Ukrainian translation (`docs/ua/deployment/DEPLOYMENT_STRATEGIES_ua.md`)
- [x] Updated README with Phase 14 completion status
- [x] Updated CHANGELOG with Phase 14 deliverables

### Portfolio Value
This phase demonstrates:
- **DevOps expertise** with enterprise-grade CI/CD pipeline design
- **Quality engineering** through automated quality gates and security scanning
- **Deployment strategies** covering Blue-Green, Canary, Rolling, and A/B patterns
- **Infrastructure knowledge** with Kubernetes deployment configurations
- **Security awareness** with OWASP and Trivy vulnerability scanning
- **Reliability engineering** with health checks and automatic rollbacks

### Statistics
- **1 comprehensive CI/CD workflow** with 8 jobs covering full pipeline
- **4 deployment strategies** documented with implementation details
- **85% coverage** quality gate enforced in pipeline
- **2 security scanners** integrated (OWASP, Trivy)
- **2 deployment environments** configured (staging, production)

## [0.13.0] - 2026-01-06 - Phase 13 Complete: Quality Assurance Strategy

### Added
- **Spring Boot Application (`backend/`)**
  - Just an Initialized Spring Boot Application
  - Testing dependencies in `pom.xml`

- **Angular Application (`frontend/`)**
  - Generated Node Modules
  - Generated rgrx packages
  - Configuration files

## [0.12.0] - 2026-01-03 - Phase 12 Complete: Development Environment & Toolchain

### Added
- **Development Environment & Toolchain**
  - Automated development environment setup scripts for Windows and Unix
  - IntelliJ IDEA code style configuration based on Google Java Style Guide
  - Comprehensive code quality tool integration (Checkstyle, PMD, SpotBugs, SonarQube)
  - Cross-IDE EditorConfig for consistent code formatting

- **Development Setup Scripts (`tools/`)**
  - `dev-environment-setup.sh` - Unix/Linux/macOS automated setup with Docker services
  - `dev-environment-setup.ps1` - Windows PowerShell automated setup with prerequisite checks
  - PostgreSQL 16 and Redis 7 Docker container configuration
  - Optional Kafka and Elasticsearch setup for advanced development

- **Code Quality Configurations (`tools/quality/`)**
  - `checkstyle.xml` - 100+ rules based on Google Java Style with enterprise customizations
  - `checkstyle-suppressions.xml` - Exclusions for tests, DTOs, and configuration classes
  - `pmd-ruleset.xml` - Static analysis rules optimized for Spring Boot applications
  - `spotbugs-excludes.xml` - Exclusions for Spring, JPA, Lombok, and DTO patterns

- **IDE Configuration**
  - `.idea/codeStyles/Project.xml` - IntelliJ IDEA Java code style settings
  - `.idea/codeStyles/codeStyleConfig.xml` - Project-level code style enablement
  - Import ordering: java → javax → jakarta → org → com → project
  - 4-space indentation for Java, 2-space for XML/YAML/TypeScript

- **SonarQube Integration (`sonar-project.properties`)**
  - Project configuration for SonarQube/SonarCloud analysis
  - Quality gate: 85% coverage, 3% max duplication, A ratings
  - Coverage exclusions for config, DTOs, entities
  - Integration with Checkstyle, PMD, SpotBugs reports
  - OWASP Dependency Check report integration

- **EditorConfig (`.editorconfig`)**
  - Cross-IDE code style settings for consistent formatting
  - Language-specific settings for Java, TypeScript, XML, YAML, SQL
  - Unix line endings for source files, Windows for PowerShell scripts

- **Documentation (`docs/development/`)**
  - `DEVELOPMENT_ENVIRONMENT.md` - Complete setup guide with prerequisites
  - `CODE_QUALITY_TOOLS.md` - Quality tool integration and usage guide
  - IDE configuration instructions for IntelliJ and VS Code
  - Troubleshooting guide for common development issues

### Deliverables Completed
- [x] Development environment setup scripts (Bash + PowerShell)
- [x] IntelliJ IDEA code style configuration
- [x] Checkstyle configuration with suppressions
- [x] PMD ruleset for Spring Boot
- [x] SpotBugs exclusion filter
- [x] SonarQube project properties
- [x] EditorConfig for cross-IDE consistency
- [x] Development environment documentation
- [x] Code quality tools integration guide
- [x] Updated README with Phase 12 completion status
- [x] Updated CHANGELOG with Phase 12 deliverables

### Portfolio Value
This phase demonstrates:
- **DevOps expertise** with automated environment setup and Docker orchestration
- **Code quality commitment** through comprehensive static analysis tooling
- **Enterprise standards** with Google Java Style adoption and quality gates
- **Cross-platform support** with both Windows and Unix setup scripts
- **Tool integration** connecting multiple quality tools with SonarQube dashboard
- **Documentation skills** with clear setup and usage guides
- **IDE proficiency** with IntelliJ IDEA configuration best practices

### Statistics
- **2 setup scripts** covering Windows and Unix platforms
- **100+ Checkstyle rules** for code style enforcement
- **5 PMD rule categories** with Spring Boot optimizations
- **85% coverage** quality gate for SonarQube
- **10+ file types** configured in EditorConfig
- **2 comprehensive docs** covering setup and quality tools

## [0.11.0] - 2025-12-17 - Phase 11 Complete: Project Management & Agile Framework

### Added
- **Project Management & Agile Framework**
  - Solo Scrum methodology adapted for single developer productivity
  - Complete Work Breakdown Structure with 4-phase development plan
  - Project planning with Fibonacci estimation and velocity tracking
  - Comprehensive quality gates and Definition of Done standards

- **Agile Methodology (`docs/project-management/AGILE_METHODOLOGY.md`)**
  - Solo Scrum framework selection with detailed rationale
  - 2-week sprint structure with adapted ceremonies
  - Sprint planning, daily review, sprint review, retrospective formats
  - Kanban elements: WIP limits (3 in-progress), flow metrics
  - GitHub-based tooling: Issues, Projects, labels, branch strategy
  - Definition of Ready (DoR) for user stories
  - Velocity planning with 15-20 story points per sprint target
  - Communication and reporting cadence

- **Work Breakdown Structure (`docs/project-management/WORK_BREAKDOWN_STRUCTURE.md`)**
  - 4-phase development plan: Foundation → Core → Advanced → Production
  - 16 sprints mapped across 32 weeks (~8 months)
  - 154 story points distributed across 14 user stories
  - Epic-to-user story mapping with point allocation
  - Dependency diagram showing critical path
  - 4 milestones with clear deliverable targets
  - Task breakdown by phase with priorities and sprint assignments

- **Project Plan (`docs/project-management/PROJECT_PLAN.md`)**
  - High-level schedule with sprint calendar
  - Fibonacci story point scale (1-21) with effort mapping
  - Three-point estimation for high-risk items
  - Sprint-by-sprint planning for initial sprints
  - Risk-adjusted schedule with 15% buffer
  - Release strategy: alpha → beta → RC → stable
  - Semantic versioning with pre-release conventions
  - Progress tracking metrics and burndown approach
  - Documentation update triggers

- **Quality Gates (`docs/project-management/QUALITY_GATES.md`)**
  - Comprehensive Definition of Done for stories, tasks, and bug fixes
  - Sprint quality gate with pass/fail criteria
  - Milestone quality gates (M1-M4) with evidence requirements
  - SonarQube quality gate configuration (85% coverage, A ratings)
  - Code review self-checklist
  - Test pyramid targets: 60-70% unit, 20-30% integration, 5-10% E2E
  - Test coverage requirements by layer
  - Security checklist per feature
  - Performance thresholds (<200ms P99 API response)
  - WCAG AA accessibility checklist
  - Quality metrics dashboard definition

### Deliverables Completed
- [x] Agile Methodology (`docs/project-management/AGILE_METHODOLOGY.md`)
- [x] Work Breakdown Structure (`docs/project-management/WORK_BREAKDOWN_STRUCTURE.md`)
- [x] Project Plan (`docs/project-management/PROJECT_PLAN.md`)
- [x] Quality Gates (`docs/project-management/QUALITY_GATES.md`)
- [x] Updated README with Phase 11 completion status
- [x] Updated CHANGELOG with Phase 11 deliverables

### Portfolio Value
This phase demonstrates:
- **Agile methodology expertise** with practical Solo Scrum adaptation
- **Project planning skills** through comprehensive WBS and timeline
- **Estimation proficiency** using Fibonacci and three-point techniques
- **Quality management** with enterprise-grade DoD and quality gates
- **Process maturity** balancing enterprise standards with solo feasibility
- **Tool proficiency** with GitHub-based project management approach

### Statistics
- **4 comprehensive documents** covering project management framework
- **16 sprints** planned across 32 weeks of development
- **154 story points** mapped to 14 user stories
- **4 milestones** with quality gate criteria
- **85%+ coverage** target defined with SonarQube integration

## [0.10.0] - 2025-12-16 - Phase 10 Complete: Security Architecture & Privacy Design

### Added
- **Security Architecture & Privacy Design**
  - Comprehensive Zero Trust security architecture implementation
  - STRIDE-based threat modeling with detailed risk assessment
  - Privacy by Design implementation following 7 foundational principles
  - OAuth2 + JWT authentication and RBAC/ABAC authorization design

- **Security Architecture (`docs/security/SECURITY_ARCHITECTURE.md`)**
  - Zero Trust architecture model with 6 core principles
  - Security zones architecture (Perimeter, DMZ, Application, Data)
  - Identity & Access Management (IAM) design with OAuth2/JWT
  - Network security with TLS 1.3 and service mesh (Istio mTLS)
  - Data protection with AES-256 encryption and key hierarchy (KEK/DEK)
  - Application security with OWASP Top 10 mitigations
  - Infrastructure security with Kubernetes pod security policies
  - Defense-in-depth layers (7 layers from Governance to Application)
  - Security monitoring architecture with SIEM integration
  - Compliance mapping (GDPR, ISO 27001, SOC 2)

- **Threat Model (`docs/security/THREAT_MODEL.md`)**
  - Complete asset inventory across Data, System, and Infrastructure categories
  - STRIDE methodology implementation for systematic threat identification
  - Component-based threat analysis (Web App, Auth Service, Award Service, Database)
  - 25+ identified threats with risk scoring (likelihood × impact)
  - Detailed threat scenarios (Account Takeover, Data Manipulation, API Breach)
  - Risk heat map visualization with priority classification
  - Mitigation controls matrix with technical implementations
  - Security monitoring rules and detection logic
  - Residual risk assessment post-mitigation
  - Threat model maintenance and review schedule

- **Privacy by Design (`docs/security/PRIVACY_BY_DESIGN.md`)**
  - Implementation of all 7 Privacy by Design foundational principles
  - Data minimization service with purpose-based data collection
  - Purpose limitation enforcement with ABAC policy engine
  - Comprehensive consent management system with granular controls
  - Right to erasure (GDPR Art. 17) implementation with cascading deletion
  - Data portability (GDPR Art. 20) with JSON/CSV/PDF export formats
  - Breach notification process with 72-hour DPA notification workflow
  - Privacy controls dashboard wireframe for user self-service
  - Anonymization service with K-anonymity and pseudonymization
  - GDPR rights implementation status checklist

- **Authentication & Authorization (`docs/security/AUTHENTICATION_AUTHORIZATION.md`)**
  - OAuth2 authorization flow with Spring Authorization Server
  - JWT token architecture (Access, Refresh, ID tokens)
  - RS256 asymmetric signing with key rotation (90-day cycle)
  - Multi-factor authentication (TOTP, SMS, Email, WebAuthn/FIDO2)
  - Risk-based MFA determination with adaptive authentication
  - RBAC role hierarchy (7 roles: Employee to System Admin)
  - Permission matrix with 15+ granular permissions
  - ABAC policy engine for organizational scope and risk-based access
  - Token lifecycle management with Redis-backed blacklisting
  - Session management with concurrent session limits
  - Security audit events and monitoring

### Deliverables Completed
- [x] Security Architecture (`docs/security/SECURITY_ARCHITECTURE.md`)
- [x] Threat Model (`docs/security/THREAT_MODEL.md`)
- [x] Privacy by Design (`docs/security/PRIVACY_BY_DESIGN.md`)
- [x] Authentication & Authorization (`docs/security/AUTHENTICATION_AUTHORIZATION.md`)
- [x] Updated README with Phase 10 completion status
- [x] Updated CHANGELOG with Phase 10 deliverables

### Portfolio Value
This phase demonstrates:
- **Security architecture expertise** with comprehensive Zero Trust implementation
- **Threat modeling skills** using industry-standard STRIDE methodology
- **Privacy engineering** with complete Privacy by Design implementation
- **Authentication design** with OAuth2, JWT, and MFA architecture
- **Authorization patterns** using hybrid RBAC/ABAC model
- **Compliance awareness** with GDPR rights implementation and audit frameworks
- **Enterprise security** following OWASP, NIST, and ISO 27001 standards
- **Risk management** through systematic threat identification and mitigation

### Statistics
- **4 comprehensive documents** covering all security architecture aspects
- **25+ threats** identified and analyzed using STRIDE methodology
- **7 Privacy by Design principles** fully implemented
- **7 user roles** with 15+ permissions defined
- **6 defense-in-depth layers** documented
- **4 MFA methods** designed (TOTP, SMS, Email, WebAuthn)

## [0.9.0] - 2025-12-15 - Phase 9 Complete: Data Architecture & Database Design

### Added
- **Data Architecture & Database Design**
  - Comprehensive database design standards for PostgreSQL 16
  - Complete data dictionary for all 14 system entities
  - Domain-Driven Design data architecture with bounded contexts
  - Flyway migration strategy with zero-downtime deployment approach
  - Database performance optimization strategy

- **Database Design Standards (`docs/database/DATABASE_DESIGN_STANDARDS.md`)**
  - PostgreSQL 16 naming conventions for all database objects
  - Table, column, constraint, and index naming patterns
  - Standard entity structure with audit columns and optimistic locking
  - Audit trail, hierarchical data, temporal data, and document patterns
  - GDPR compliance patterns for data classification and erasure support

- **Data Dictionary (`docs/database/DATA_DICTIONARY.md`)**
  - Complete documentation of all 14 entities across 5 domains
  - User Domain: users, user_roles, organizations
  - Award Domain: awards, award_categories, documents
  - Workflow Domain: award_requests, review_decisions
  - Compliance Domain: audit_logs, consent_records
  - Notification Domain: notifications, notification_preferences
  - 100+ attributes with data types, constraints, and business rules
  - Entity relationship summary with cardinality matrix

- **Data Architecture (`docs/database/DATA_ARCHITECTURE.md`)**
  - Domain-Driven Design principles with bounded contexts
  - Aggregate root identification for each domain
  - Logical and physical data model mapping
  - Multi-layer validation architecture (presentation → API → service → database)
  - Data quality dimensions and measurement targets
  - Data lineage tracking for award lifecycle
  - Master data management for reference entities
  - Data integration patterns (internal and external)
  - GDPR data classification and protection implementation

- **Migration Strategy (`docs/database/MIGRATION_STRATEGY.md`)**
  - Flyway Community configuration and migration file structure
  - Version numbering conventions and migration templates
  - Environment-specific execution strategy (dev → staging → production)
  - Backward compatibility rules for zero-downtime deployments
  - Multi-phase migration examples for complex changes
  - Data archival strategy with partition management
  - GDPR data deletion procedures with anonymization
  - Backup strategy (full, WAL archiving, logical)
  - Recovery procedures with RPO/RTO definitions
  - Rollback strategy and manual rollback scripts

- **Performance Strategy (`docs/database/PERFORMANCE_STRATEGY.md`)**
  - Index type selection guide (B-tree, GIN, GiST, full-text)
  - Comprehensive indexing plan for all core entities
  - Table partitioning strategy for audit_logs and notifications
  - Query optimization guidelines with example patterns
  - Anti-patterns to avoid with solutions
  - HikariCP connection pool configuration and sizing guidelines
  - Multi-layer caching architecture (L1 Caffeine + L2 Redis)
  - PostgreSQL configuration tuning recommendations
  - Performance monitoring queries and metrics
  - Load testing scenarios and success criteria

- **Ukrainian Translations (`docs/ua/database/`)**
  - DATABASE_DESIGN_STANDARDS_ua.md
  - DATA_DICTIONARY_ua.md
  - DATA_ARCHITECTURE_ua.md
  - MIGRATION_STRATEGY_ua.md
  - PERFORMANCE_STRATEGY_ua.md

### Deliverables Completed
- [x] Database Design Standards (`docs/database/DATABASE_DESIGN_STANDARDS.md`)
- [x] Data Dictionary (`docs/database/DATA_DICTIONARY.md`)
- [x] Data Architecture (`docs/database/DATA_ARCHITECTURE.md`)
- [x] Migration Strategy (`docs/database/MIGRATION_STRATEGY.md`)
- [x] Performance Strategy (`docs/database/PERFORMANCE_STRATEGY.md`)
- [x] Ukrainian translations (5 documents)
- [x] Updated README with Phase 9 completion status
- [x] Updated CHANGELOG with Phase 9 deliverables

### Portfolio Value
This phase demonstrates:
- **Database design expertise** with comprehensive PostgreSQL 16 standards and naming conventions
- **Data modeling skills** using Domain-Driven Design with bounded contexts and aggregate roots
- **Enterprise data architecture** covering quality, lineage, and master data management
- **DevOps knowledge** through Flyway migration strategy with zero-downtime deployment patterns
- **Performance engineering** with indexing, partitioning, caching, and optimization strategies
- **Compliance awareness** with GDPR-compliant data classification and retention automation
- **Operational readiness** with backup/recovery procedures and defined RPO/RTO targets
- **Bilingual documentation** maintaining 100% Ukrainian translation coverage

### Statistics
- **5 comprehensive documents** covering all data architecture aspects
- **14 entities** fully documented with 100+ attributes
- **5 database domains** with complete relationship mapping
- **RPO/RTO defined** for 5 recovery scenarios
- **10 Ukrainian translations** maintained for bilingual support

## [0.8.0] - 2025-12-10 - Phase 8 Complete: System Design & Modeling

### Added
- **System Design & Modeling**
  - Comprehensive system design specification document with ASCII diagrams for review
  - Complete C4 architecture diagrams (Context, Container, Component, Code levels)
  - Full UML behavioral diagram suite (Use Case, Sequence, Activity, State Machine)
  - Complete UML structural diagrams (Class, Component, Deployment, Package)
  - Data flow diagrams at multiple levels with BPMN workflow modeling
  - Entity Relationship Diagram for database schema design
  - Network architecture diagram with security zones and firewall rules
  - Reusable PlantUML templates with enterprise documentation standards

- **C4 Architecture Diagrams (`docs/diagrams/`)**
  - System Context diagram showing external actors and system boundaries
  - Container diagram with technology stack and inter-container communication
  - Component diagram detailing Core API Service internal structure
  - Code diagram showing Award module class structure and relationships

- **UML Behavioral Diagrams (`docs/diagrams/uml/`)**
  - Use Case diagram with all 7 actors and 30+ use cases across 6 packages
  - Sequence diagrams for award submission and multi-level approval workflow
  - Activity diagram showing complete award lifecycle with swimlanes
  - State machine diagrams for Award Request, User Account, and Document entities

- **UML Structural Diagrams (`docs/diagrams/uml/`)**
  - Domain class diagram with 10+ entities, enumerations, and relationships
  - Component diagram showing service architecture and dependencies
  - Deployment diagram with Kubernetes production topology
  - Package diagram showing Java backend module organization

- **Data Flow Diagrams (`docs/diagrams/data-flow/`)**
  - DFD Level 0 (Context) showing system boundary and external data flows
  - DFD Level 1 showing 8 major processes and 7 data stores
  - DFD Level 2 for award submission process decomposition
  - BPMN approval workflow with multi-level decision routing
  - ERD database schema with complete entity relationships and indexes
  - Network architecture with DMZ, Application, Data, and Management zones

- **PlantUML Templates (`docs/diagrams/templates/`)**
  - C4 diagram template with styling and component examples
  - Sequence diagram template with async and conditional patterns
  - State machine template with styling and transition examples
  - Class diagram template with stereotype and relationship examples
  - Deployment diagram template with Kubernetes and cloud patterns
  - README with standards, conventions, and usage instructions

### Deliverables Completed
- [x] System Design Specification (`docs/diagrams/SYSTEM_DESIGN_SPECIFICATION.md`)
- [x] C4 Context Diagram (`docs/diagrams/c4-context.puml`)
- [x] C4 Container Diagram (`docs/diagrams/c4-container.puml`)
- [x] C4 Component Diagram (`docs/diagrams/c4-component.puml`)
- [x] C4 Code Diagram (`docs/diagrams/c4-code.puml`)
- [x] Use Case Diagram (`docs/diagrams/uml/use-case-diagram.puml`)
- [x] Sequence Diagram - Award Submission (`docs/diagrams/uml/sequence-award-submission.puml`)
- [x] Sequence Diagram - Approval Workflow (`docs/diagrams/uml/sequence-approval-workflow.puml`)
- [x] Activity Diagram (`docs/diagrams/uml/activity-award-lifecycle.puml`)
- [x] State Machine - Award Request (`docs/diagrams/uml/state-machine-award-request.puml`)
- [x] State Machine - User Account (`docs/diagrams/uml/state-machine-user-account.puml`)
- [x] State Machine - Document (`docs/diagrams/uml/state-machine-document.puml`)
- [x] Class Diagram (`docs/diagrams/uml/class-diagram-domain.puml`)
- [x] Component Diagram (`docs/diagrams/uml/component-diagram.puml`)
- [x] Deployment Diagram (`docs/diagrams/uml/deployment-diagram.puml`)
- [x] Package Diagram (`docs/diagrams/uml/package-diagram.puml`)
- [x] DFD Level 0 (`docs/diagrams/data-flow/dfd-level0-context.puml`)
- [x] DFD Level 1 (`docs/diagrams/data-flow/dfd-level1-processes.puml`)
- [x] DFD Level 2 (`docs/diagrams/data-flow/dfd-level2-award-submission.puml`)
- [x] BPMN Workflow (`docs/diagrams/data-flow/bpmn-approval-workflow.puml`)
- [x] ERD Schema (`docs/diagrams/data-flow/erd-database-schema.puml`)
- [x] Network Architecture (`docs/diagrams/data-flow/network-architecture.puml`)
- [x] PlantUML Templates (5 templates + README)
- [x] Updated README with Phase 8 completion status
- [x] Updated CHANGELOG with Phase 8 deliverables

### Portfolio Value
This phase demonstrates:
- **System design expertise** with comprehensive C4 model implementation across all 4 levels
- **UML proficiency** through complete behavioral and structural diagram suites
- **Data modeling skills** with ERD design and data flow analysis at multiple levels
- **Infrastructure knowledge** with production-grade Kubernetes deployment architecture
- **Security awareness** with network architecture showing proper security zone separation
- **Process modeling** using BPMN for complex multi-level approval workflows
- **Professional standards** with reusable PlantUML templates and documentation
- **Enterprise methodology** following industry-standard diagram conventions and C4 model

### Statistics
- **20+ PlantUML diagrams** created covering all system aspects
- **10+ domain entities** documented with full relationships
- **7 actors** and **30+ use cases** identified and documented
- **4 levels** of C4 architecture diagrams
- **3 state machine diagrams** for key entity lifecycles
- **5 reusable templates** with standards documentation

## [0.7.0] - 2025-01-16 - Phase 7 Complete: Technical Strategy & Architecture Planning

### Added
- **Technical Strategy & Architecture Planning**
  - Comprehensive technology stack selection with enterprise Java focus
  - Architecture Decision Records (ADR) framework with template and key decisions
  - Enterprise integration patterns covering REST APIs, event-driven architecture, and modular monolith design
  - Complete evaluation matrix for microservices vs modular monolith architecture decision
  - Detailed implementation patterns for security, resilience, and data consistency

- **Architecture Documentation**
  - Complete architecture documentation structure in `/docs/architecture/`
  - Technology stack selection document with comprehensive justifications and ADR references
  - Architecture Decision Records directory with template and key technology decisions
  - Enterprise integration patterns document covering API design, event-driven architecture, security patterns

- **Technology Framework**
  - Spring Boot 3.2+ selection with comprehensive ecosystem evaluation
  - PostgreSQL 16 selection with performance and feature analysis
  - Java 21 LTS adoption with modern language features assessment
  - Kafka-based event-driven architecture with comprehensive event schema design
  - OAuth2+JWT security implementation with RBAC pattern design

### Deliverables Completed
- [x] Technology Stack Selection (`docs/architecture/TECH_STACK.md`)
- [x] Architecture Decision Records framework (`docs/architecture/adr/ADR-TEMPLATE.md`)
- [x] Key ADR documents (ADR-001 Backend Framework, ADR-004 Database)
- [x] Enterprise Integration Patterns (`docs/architecture/INTEGRATION_PATTERNS.md`)
- [x] Updated README with Phase 7 completion status
- [x] Enhanced project timeline with architecture planning milestones

### Portfolio Value
This phase demonstrates:
- **Technology leadership** with comprehensive enterprise Java stack selection and justification
- **Architectural thinking** through systematic decision-making using Architecture Decision Records
- **Enterprise patterns** with detailed integration patterns covering REST APIs, event-driven architecture, and security
- **Solo developer expertise** with practical technology choices balancing enterprise capabilities and development feasibility
- **System design** through modular monolith architecture with clear migration path to microservices
- **Professional methodology** using industry-standard ADR framework and comprehensive documentation

## [0.6.0] - 2025-01-16 - Phase 6 Complete: Compliance & Regulatory Framework

### Added
- **Compliance & Regulatory Framework**
  - Comprehensive data governance framework with 4-tier classification system
  - Zero Trust security architecture with STRIDE threat modeling methodology
  - Complete GDPR Article 35 Privacy Impact Assessment (DPIA)
  - Enterprise-grade compliance monitoring and audit systems
  - Privacy-by-design technical implementation with automated controls

- **Compliance Documentation**
  - Complete compliance documentation structure in `/docs/compliance/`
  - Data governance framework with retention policies and access controls
  - Security framework implementation with threat analysis and mitigation
  - Privacy impact assessment with comprehensive risk evaluation and safeguards

- **Privacy & Security Controls**
  - Granular consent management system with versioning and withdrawal mechanisms
  - Automated data retention and deletion procedures with user controls
  - Multi-layer security architecture with continuous monitoring and incident response
  - Privacy-preserving technical safeguards with encryption and anonymization

### Deliverables Completed
- [x] Data Governance Framework (`docs/compliance/DATA_GOVERNANCE.md`)
- [x] Security Framework Implementation (`docs/compliance/SECURITY_FRAMEWORK.md`)
- [x] Privacy Impact Assessment (`docs/compliance/PRIVACY_IMPACT.md`)
- [x] Complete compliance directory structure
- [x] Updated README with Phase 6 completion status
- [x] Enhanced project timeline with compliance milestones

### Portfolio Value
This phase demonstrates:
- **Compliance expertise** with comprehensive GDPR, WCAG AA, and regulatory framework implementation
- **Enterprise security** through Zero Trust architecture and systematic threat modeling
- **Privacy engineering** with privacy-by-design methodology and technical safeguards
- **Risk management** through comprehensive privacy impact assessment and mitigation strategies
- **Regulatory awareness** with detailed compliance monitoring and audit frameworks
- **Professional methodology** using enterprise-grade compliance and security practices

## [0.5.0] - 2025-01-15 - Phase 5 Complete: Risk Assessment & Feasibility Analysis

### Added
- **Risk Management Framework**
  - Comprehensive risk register with 23 identified risks across 5 categories
  - Technical feasibility study with 8.5/10 overall feasibility score
  - Business case analysis with career-focused ROI framework (280-430% projected returns)
  - Compliance assessment covering GDPR, WCAG AA, and Ukrainian regulatory requirements
  - Portfolio risk analysis demonstrating low risk with high career advancement potential

- **Risk Documentation**
  - Complete risk documentation structure in `/docs/risk/`
  - Enterprise-grade risk assessment methodology with quantified scoring
  - Professional feasibility analysis with technical and operational validation
  - Career-focused business case adapted for portfolio/open-source context

- **Strategic Analysis**
  - Technical feasibility validation across performance, integration, scalability, and technology stack
  - Comprehensive compliance framework with implementation timelines and effort estimates
  - Portfolio risk assessment with market positioning and career advancement strategies
  - Business case analysis demonstrating strong return on investment for career development

### Deliverables Completed
- [x] Risk Register (`docs/risk/RISK_REGISTER.md`)
- [x] Technical Feasibility Study (`docs/risk/FEASIBILITY_STUDY.md`)
- [x] Business Case Analysis (`docs/risk/BUSINESS_CASE.md`)
- [x] Compliance Assessment (`docs/risk/COMPLIANCE_ASSESSMENT.md`)
- [x] Portfolio Risk Analysis (`docs/risk/PORTFOLIO_RISK_ANALYSIS.md`)
- [x] Complete risk directory structure
- [x] Updated README with Phase 5 completion status
- [x] Enhanced project timeline with validated feasibility

### Portfolio Value
This phase demonstrates:
- **Risk management expertise** with comprehensive identification, assessment, and mitigation strategies
- **Feasibility analysis capabilities** using professional validation methodologies and technical assessment
- **Business acumen** through career-focused ROI analysis and strategic investment planning
- **Compliance awareness** with detailed regulatory framework and implementation strategies
- **Strategic thinking** through portfolio risk assessment and market positioning analysis
- **Enterprise methodology** using professional risk management and feasibility assessment practices

## [0.4.0] - 2025-08-01 - Phase 4 Complete: Business Requirements Documentation

### Added
- **Business Requirements Framework**
  - Comprehensive Business Requirements Document with 12 detailed sections
  - Complete functional and non-functional requirements specification
  - Detailed user stories with acceptance criteria and definition of done
  - Requirements traceability matrix ensuring 100% coverage

- **Requirements Documentation**
  - Complete requirements documentation structure in `/docs/requirements/`
  - Enterprise-grade user story format with 4 personas and 6 epics
  - Professional requirements traceability with validation framework
  - Comprehensive scope definition and future roadmap planning

- **Requirements Analysis**
  - 13 functional epics covering all system capabilities
  - 11 non-functional requirement categories with specific metrics
  - 14 detailed user stories with 154 total story points
  - Complete validation and verification planning framework

### Deliverables Completed
- [x] Business Requirements Document (`docs/requirements/BUSINESS_REQUIREMENTS.md`)
- [x] User Stories (`docs/requirements/USER_STORIES.md`) 
- [x] Requirements Traceability Matrix (`docs/requirements/TRACEABILITY_MATRIX.md`)
- [x] Complete requirements directory structure
- [x] Updated README with Phase 4 completion status
- [x] Enhanced project structure with requirements documentation

### Portfolio Value
This phase demonstrates:
- **Requirements engineering expertise** with comprehensive business analysis and specification
- **Enterprise methodology** using professional requirements gathering and validation techniques
- **Stakeholder alignment** through detailed user stories and acceptance criteria mapping
- **Quality assurance** with complete traceability matrix and verification planning
- **System thinking** through comprehensive scope definition and architectural planning

## [0.3.0] - 2025-07-30 - Phase 3 Complete: Market Research & Competitive Analysis

### Added
- **Market Research Framework**
  - Comprehensive competitive analysis with feature comparison matrix
  - Technology trends evaluation and risk assessment
  - User research with detailed personas and journey mapping
  - Market analysis with TAM/SAM/SOM sizing for Ukrainian education sector

- **Research Documentation**
  - Complete research documentation structure in `/docs/research/`
  - Bilingual research support (English/Ukrainian) in `/docs/ua/research/`
  - Professional competitive analysis with SWOT framework
  - Technology stack evaluation adapted for solo developer context

- **Business Intelligence**
  - Market opportunity assessment for 281 Ukrainian universities
  - User persona development for 4 key stakeholder types
  - Competitive positioning strategy with unique value propositions
  - Portfolio-focused business model framework

### Deliverables Completed
- [x] Competitive Analysis (`docs/research/COMPETITIVE_ANALYSIS.md`)
- [x] Technology Trends Analysis (`docs/research/TECH_TRENDS.md`) 
- [x] User Research & Personas (`docs/research/USER_RESEARCH.md`)
- [x] Market Analysis (`docs/research/MARKET_ANALYSIS.md`)
- [x] Ukrainian translations of all research documents
- [x] Updated README with Phase 3 completion status
- [x] Enhanced project structure with research documentation

### Portfolio Value
This phase demonstrates:
- **Market analysis expertise** with comprehensive competitive landscape evaluation
- **Technology assessment** using modern stack evaluation and risk frameworks
- **User-centered design** through detailed persona development and journey mapping
- **Business acumen** with market sizing and opportunity assessment
- **International expertise** through bilingual documentation and cultural adaptation

## [0.2.0] - 2025-07-30 - Phase 2 Complete: Stakeholder Analysis & Alignment

### Added
- **Stakeholder Management Framework**
  - Comprehensive stakeholder register with influence/interest analysis
  - RACI matrix defining roles, responsibilities, and decision authority
  - RBAC matrix for role-based access control framework
  - Stakeholder engagement plan with communication strategies
  - Requirements gathering framework with workshop planning methodology

- **Documentation Enhancement**
  - Complete stakeholder documentation structure in `/docs/stakeholders/`
  - Bilingual documentation support (English/Ukrainian)
  - Professional engagement templates and workflows
  - Crisis communication protocols and change management processes

- **Process & Governance**
  - Multi-level escalation paths and decision frameworks
  - Meeting governance standards and communication matrices
  - Feedback management systems and continuous improvement processes
  - Quality assurance metrics and validation techniques

### Deliverables Completed
- [x] Stakeholder Register (`docs/stakeholders/stakeholder_register.md`)
- [x] RACI Matrix (`docs/stakeholders/RACI_matrix.md`) 
- [x] RBAC Matrix (`docs/stakeholders/RBAC_matrix.md`)
- [x] Stakeholder Engagement Plan (`docs/stakeholders/stakeholder_engagement_plan.md`)
- [x] Requirements Gathering Framework (`docs/stakeholders/requirements_gathering_framework.md`)
- [x] Bilingual documentation framework
- [x] Updated project charter with stakeholder information
- [x] Enhanced README with Phase 2 completion status

### Portfolio Value
This phase demonstrates:
- **Stakeholder management expertise** with comprehensive analysis and engagement strategies
- **Enterprise governance** through RACI/RBAC matrices and decision frameworks
- **Communication planning** with multi-level strategies and crisis protocols
- **Process design** using structured requirements gathering methodologies
- **International project experience** through bilingual documentation support

## [0.1.0] - 2025-07-28 - Phase 1 Complete

### Added
- **Project Foundation**
  - Enterprise pre-development roadmap (8-week methodology)
  - Comprehensive project charter with business case
  - Vision and mission statements with strategic objectives
  - Success metrics framework using OKRs
  - Multi-audience elevator pitch collection
  - Professional README with project overview

- **Documentation Structure**
  - Complete documentation architecture in `/docs` folder
  - Business requirements foundation
  - Professional contributing guidelines
  - Project changelog (this file)
  - MIT license for open source compliance

- **Business Analysis**
  - Detailed system requirements (bilingual: EN/UA)
  - SMART objectives with measurable targets
  - Executive one-pager materials
  - Strategic alignment with university objectives

- **Technical Planning**
  - Technology stack selection (Java 21, Spring Boot 3.2+)
  - Architecture principles and design guidelines
  - Quality assurance strategy framework
  - Security and compliance planning

### Deliverables Completed
- [x] Product Vision Statement (`docs/VISION.md`)
- [x] Mission Statement (included in vision document)
- [x] Success Metrics & OKRs (`docs/SUCCESS_METRICS.md`)
- [x] Elevator Pitch Collection (`docs/ELEVATOR_PITCH.md`)
- [x] Project Charter (`docs/business/PROJECT_CHARTER.md`)
- [x] SMART Objectives (`docs/initiation/SMART_objectives.md`)
- [x] System Description (bilingual)
- [x] Executive One-Pager
- [x] Professional README
- [x] Contributing Guidelines
- [x] Project License

### Portfolio Value
This phase demonstrates:
- **Strategic thinking** beyond coding capabilities
- **Business acumen** with ROI analysis and stakeholder management
- **Communication skills** through multiple presentation formats
- **Process maturity** using enterprise-grade methodologies
- **Technical leadership** readiness for senior developer roles

## [0.0.1] - 2025-07-28 - Project Initialization

### Added
- Initial repository setup
- Git configuration and .gitignore
- Basic project structure
- Enterprise development roadmap template

---

## Release Types

### Major (x.0.0)
- Complete system architecture changes
- Breaking API changes
- Major new feature releases
- Significant technology stack updates

### Minor (x.y.0) 
- New features and enhancements
- Non-breaking API additions
- Documentation improvements
- Performance optimizations

### Patch (x.y.z)
- Bug fixes
- Security patches
- Minor documentation updates
- Configuration improvements

---

## Phase Milestones

### Pre-Development Phases (v0.x.x)
- **v0.1.0**: Project Initiation & Vision ✅
- **v0.2.0**: Stakeholder Analysis & Alignment ✅
- **v0.3.0**: Market Research & Competitive Analysis ✅
- **v0.4.0**: Business Requirements Documentation ✅
- **v0.5.0**: Risk Assessment & Feasibility Analysis ✅
- **v0.6.0**: Compliance & Regulatory Framework ✅
- **v0.7.0**: Technical Strategy & Architecture Planning ✅
- **v0.8.0**: System Design & Modeling ✅
- **v0.9.0**: Data Architecture & Database Design ✅
- **v0.10.0**: Security Architecture & Privacy Design ✅
- **v0.11.0**: Project Management & Agile Framework ✅
- **v0.12.0**: Development Environment & Toolchain ✅
- **v0.13.0**: Quality Assurance Strategy ✅
- **v0.14.0**: CI/CD Pipeline Design ✅
- **v0.15.0**: Monitoring & Observability Strategy ✅
- **v0.16.0**: Release & Deployment Strategy ✅
- **v0.17.0**: Documentation & Knowledge Management ✅
- **v0.18.0**: Portfolio Preparation & Presentation

### Development Phases (v1.x.x)
- **v1.0.0**: MVP Release (Core functionality)
- **v1.1.0**: Authentication & Authorization
- **v1.2.0**: Award Management Workflows
- **v1.3.0**: Document Processing & AI Parsing
- **v1.4.0**: Analytics & Reporting Dashboard

### Production Phases (v2.x.x)
- **v2.0.0**: Production-ready release
- **v2.1.0**: Performance optimization
- **v2.2.0**: Advanced analytics features
- **v2.3.0**: Mobile optimization

---

## Links

- [Project Charter](docs/business/PROJECT_CHARTER.md)
- [Enterprise Roadmap](Enterprise_Pre-Development_Roadmap.md)
- [Contributing Guidelines](CONTRIBUTING.md)
- [Issue Tracker](https://github.com/StKostyk/award-monitoring-system/issues)
- [Pull Requests](https://github.com/StKostyk/award-monitoring-system/pulls) 
