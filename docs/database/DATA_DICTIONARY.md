# Data Dictionary
## Award Monitoring & Tracking System

> **Phase 9 Deliverable**: Data Architecture & Database Design  
> **Document Version**: 1.2  
> **Last Updated**: December 2026  
> **Author**: Stefan Kostyk  
> **Total Entities**: 26, plus 3 authorization-server tables  
> **Classification**: Internal

---

## Executive Summary

This Data Dictionary provides comprehensive documentation for all database entities in the Award Monitoring & Tracking System. Each entity includes attribute definitions, data types, constraints, business rules, and relationships. This document serves as the authoritative reference for database schema implementation during the development phase.

### Entity Domains

| **Domain** | **Entities** | **Purpose** |
|------------|--------------|-------------|
| **User Domain** | `users`, `user_roles`, `role_delegations`, `organizations`, `dashboard_preferences` | Identity, access control, approval authority lent to a colleague, organizational structure, colour scheme, dashboard layouts and getting-started progress |
| **Authentication Domain** | `one_time_tokens`, `user_devices`, `oauth2_*` | Email links, known browsers, authorization-server state |
| **Award Domain** | `awards`, `award_versions`, `award_categories`, `documents`, `ocr_alias_votes`, `ocr_field_reviews`, `ocr_risk_thresholds`, `duplicate_model_fits` | Core business entities for award management, issuer names learned from corrections, reviewer marks on read fields, the document check threshold, the duplicate model |
| **Workflow Domain** | `award_requests`, `review_decisions`, `review_templates` | Multi-level approval workflow tracking |
| **Compliance Domain** | `audit_logs`, `consent_records`, `legal_holds`, `erasure_requests`, `retention_runs` | GDPR compliance, audit trails, erasure and retention |
| **Notification Domain** | `notifications`, `notification_preferences`, `event_publication` | Communication, user preferences, event publication registry |

---

## 1. User Domain

### 1.1 Entity: `users`

**Description**: Central identity entity representing all system users including employees, administrators, and approvers. Contains authentication credentials and profile information.

**Business Rules**:
- Email address must be unique across all users
- Users belong to exactly one primary organization
- Status transitions: PENDING → ACTIVE ↔ INACTIVE → SUSPENDED → RETIRED/MEMORIAL
- A faculty secretary or dean can add a colleague without an account (2.5.1): status `UNCLAIMED`, `added_by_id` set, no role, no sign-in; without a known address the row holds a placeholder `unclaimed-<uuid>@unclaimed.invalid`, so `email_address` stays NOT NULL and unique; no mail goes to any `*.invalid` address
- Password hash uses BCrypt algorithm with strength 12

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `user_id` | `BIGSERIAL` | NO | Auto | PK | Unique user identifier |
| `email_address` | `VARCHAR(255)` | NO | - | UK | User's email (login credential); `unclaimed-<uuid>@unclaimed.invalid` for a person without an account whose address is unknown, replaced once one is entered |
| `first_name` | `VARCHAR(100)` | NO | - | - | User's first name (GDPR: Personal Data) |
| `last_name` | `VARCHAR(100)` | NO | - | - | User's last name (GDPR: Personal Data) |
| `password_hash` | `VARCHAR(255)` | NO | - | - | BCrypt hashed password (GDPR: Confidential) |
| `account_status` | `VARCHAR(20)` | NO | `'PENDING'` | CK | Account state (see enum below) |
| `organization_id` | `BIGINT` | NO | - | FK→organizations | Primary organizational unit |
| `last_login_at` | `TIMESTAMPTZ` | YES | - | - | Last successful authentication timestamp |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |
| `status_changed_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | When `account_status` last changed: set by `trg_users_status_changed` (`fn_users_status_changed`, `BEFORE UPDATE OF account_status`, only when the value differs); backfilled with `updated_at` (V045, 6.2.3); the `former-staff` retention policy counts its period from it |
| `version` | `BIGINT` | NO | `1` | - | Optimistic locking version |
| `added_by_id` | `BIGINT` | YES | - | FK→users (`fk_users_added_by`, ON DELETE SET NULL) | Faculty secretary or dean who added the person without an account (V051, 2.5.1); null for self-registered accounts |
| `invited_at` | `TIMESTAMPTZ` | YES | - | - | When the last invitation to register went to the person (V051); null when none did; a repeat is refused within `app.people.invitation-interval` |

**Status Values** (`account_status`):
| Value | Description | Transitions To |
|-------|-------------|----------------|
| `PENDING` | Awaiting email verification | ACTIVE |
| `ACTIVE` | Normal active state | INACTIVE, SUSPENDED |
| `INACTIVE` | Temporarily disabled | ACTIVE, SUSPENDED |
| `SUSPENDED` | Administrative hold | ACTIVE, RETIRED |
| `RETIRED` | Former employee (read-only access) | MEMORIAL |
| `MEMORIAL` | Deceased (awards preserved, no access) | - |
| `UNCLAIMED` | Person without an account added by a faculty secretary or dean (2.5.1): random password hash, no role, sign-in answers as a wrong password | PENDING (claim by registration, 2.5.3), DELETED (removal while every award is a draft) |
| `DELETED` | Erased on request (GDPR, 6.1.5): the row stays with `first_name` `Erased`, `last_name` `#<id>`, `email_address` `erased-<id>@erased.invalid`, a random password hash and no `last_login_at`; the old address can register a new account | - |

**Indexes**:
- `pk_users` - Primary key on `user_id`
- `uk_users_email` - Unique on `email_address`
- `idx_users_organization` - B-tree on `organization_id`
- `idx_users_status` - B-tree on `account_status`
- `idx_users_status_changed` - Composite on `(account_status, status_changed_at)` (V045)
- `uk_users_email_lower` - Unique expression index on `LOWER(email_address)` (V015); addresses are stored lower-case
- `idx_users_unclaimed` - Partial on `(organization_id, last_name)` where `account_status = 'UNCLAIMED'` (V051): the people list and the duplicate check

**Relationships**:
- BELONGS TO `organizations` (N:1) via `organization_id`
- ADDED BY `users` (N:1, optional) via `added_by_id`
- HAS MANY `user_roles` (1:N)
- HAS MANY `awards` (1:N)
- HAS MANY `audit_logs` (1:N)
- HAS MANY `consent_records` (1:N)
- HAS MANY `legal_holds` (1:N)
- HAS MANY `erasure_requests` (1:N)
- HAS MANY `notifications` (1:N)

---

### 1.2 Entity: `user_roles`

**Description**: Role assignments linking users to specific roles within organizational contexts. Supports temporal validity for role transitions and history tracking.

**Business Rules**:
- Users can have multiple roles across different organizations
- Role validity period cannot have `valid_to` before `valid_from - 1`: revocation ends an assignment on the previous day, so a role taken back on the day it began ends one day before it started and the day stays free for a fresh assignment (V017)
- Current roles are those where `valid_from <= CURRENT_DATE AND (valid_to IS NULL OR valid_to >= CURRENT_DATE)`
- The same role is held at most once per organization while it is open-ended (`uk_user_roles_current`); nothing is ever deleted, so the history stays readable
- Role hierarchy determines approval authority; a role is granted only by somebody holding a role strictly above it inside the same organization subtree

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `user_role_id` | `BIGSERIAL` | NO | Auto | PK | Unique role assignment identifier |
| `user_id` | `BIGINT` | NO | - | FK→users | User receiving the role |
| `role_type` | `VARCHAR(30)` | NO | - | CK | Role type (see enum below) |
| `organization_id` | `BIGINT` | NO | - | FK→organizations | Organizational scope of role |
| `valid_from` | `DATE` | NO | `CURRENT_DATE` | - | Role effective start date |
| `valid_to` | `DATE` | YES | - | CK | Role effective end date (NULL=open-ended); revocation sets it to yesterday |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `created_by` | `BIGINT` | YES | - | FK→users | Admin who assigned the role |

**Role Types** (`role_type`):
| Value | Description | Permissions Level |
|-------|-------------|-------------------|
| `EMPLOYEE` | Standard employee | Submit own awards |
| `FACULTY_SECRETARY` | Faculty administrative secretary | First-level approval, faculty reports |
| `DEAN` | Faculty dean | Second-level approval, faculty management |
| `RECTOR_SECRETARY` | Rector's office secretary | Third-level approval, university reports |
| `RECTOR` | University rector | Final approval authority |
| `SYSTEM_ADMIN` | Technical administrator | System configuration, user management |
| `GDPR_OFFICER` | Data protection officer | Privacy compliance, data exports |

**Indexes**:
- `pk_user_roles` - Primary key on `user_role_id`
- `idx_user_roles_user` - B-tree on `user_id`
- `idx_user_roles_org` - B-tree on `organization_id`
- `idx_user_roles_current` - Partial index for active roles
- `uk_user_roles_current` - Partial unique index on `(user_id, role_type, organization_id) WHERE valid_to IS NULL` (V017)

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`
- BELONGS TO `organizations` (N:1) via `organization_id`

---

### 1.3 Entity: `organizations`

**Description**: Hierarchical organizational structure representing the university, faculties, and departments. Self-referencing for parent-child relationships.

**Business Rules**:
- University is the root organization (no parent)
- Faculties belong to University
- Departments belong to Faculties
- Organization hierarchy determines approval workflow routing
- Organization deletion requires no dependent users

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `org_id` | `BIGSERIAL` | NO | Auto | PK | Unique organization identifier |
| `name` | `VARCHAR(255)` | NO | - | - | Organization full name |
| `name_uk` | `VARCHAR(255)` | YES | - | - | Ukrainian name |
| `code` | `VARCHAR(50)` | YES | - | UK | Internal organization code |
| `org_type` | `VARCHAR(20)` | NO | - | CK | Organization level type |
| `parent_org_id` | `BIGINT` | YES | - | FK→organizations | Parent organization (NULL for root) |
| `hierarchy_path` | `LTREE` | YES | - | - | Materialized path for queries |
| `depth` | `INTEGER` | NO | `0` | - | Hierarchy depth level |
| `is_active` | `BOOLEAN` | NO | `TRUE` | - | Active status flag |
| `review_working_days` | `INTEGER` | YES | - | CK 1–20 | A faculty's review period: working days each faculty level (faculty secretary, dean) has for a request of the faculty or its departments; NULL = `app.workflow.review-working-days`. Set by the dean through `PUT /organizations/{id}/review-period` (V032, 4.2.1) |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |

**Organization Types** (`org_type`):
| Value | Description | Depth |
|-------|-------------|-------|
| `UNIVERSITY` | Top-level institution | 0 |
| `COLLEGE` | Applied college of the university | 1 |
| `FACULTY` | Academic faculty or institute | 1 |
| `SPECIALITY` | Study programme within the college | 2 |
| `DEPARTMENT` | Academic department within a faculty | 2 |

**Indexes**:
- `pk_organizations` - Primary key on `org_id`
- `uk_organizations_code` - Unique on `code` (where not null)
- `idx_organizations_parent` - B-tree on `parent_org_id`
- `gist_organizations_path` - GiST on `hierarchy_path` for tree queries

**Relationships**:
- BELONGS TO `organizations` (N:1, self-reference) via `parent_org_id`
- HAS MANY `organizations` (1:N, children)
- HAS MANY `users` (1:N)
- HAS MANY `user_roles` (1:N)

---

### 1.4 Entity: `one_time_tokens`

**Description**: Single-use tokens delivered by email for address verification, password reset, security revocation and sign-in address change. Only the SHA-256 hash of the token is stored; the raw value exists solely in the email link.

**Business Rules**:
- A token is redeemable once: `used_at` is set on first use and later attempts are rejected
- Lifetime by purpose: `EMAIL_VERIFICATION` 24 hours, `PASSWORD_RESET` 1 hour, `SECURITY_REVOKE` 24 hours, `EMAIL_CHANGE` 1 hour
- An `EMAIL_CHANGE` token carries the requested address in `new_email_address`; a `SECURITY_REVOKE` token may carry the previous sign-in address after an address change (V026), and redeeming it moves the account back there unless another account uses it; no other purpose carries an address. A confirmed change binds the user's unused "not me" links to the old address and issues one more for the notice to the old address; a password reset and the link of a new device cancel only the unbound ones. A new request cancels the user's earlier unused `EMAIL_CHANGE` tokens; a confirmed change cancels the unused `PASSWORD_RESET` tokens
- The `one-time-tokens` retention policy deletes rows used or expired longer ago than `app.retention.one-time-tokens` (default 30 days) in the nightly retention run (6.2.1, §4.5)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `id` | `BIGSERIAL` | NO | Auto | PK | Unique token identifier |
| `token_hash` | `VARCHAR(64)` | NO | - | UK | SHA-256 hex digest of the token |
| `user_id` | `BIGINT` | NO | - | FK→users | Owner of the token |
| `purpose` | `VARCHAR(30)` | NO | - | CK | `EMAIL_VERIFICATION`, `PASSWORD_RESET`, `SECURITY_REVOKE`, `EMAIL_CHANGE` |
| `new_email_address` | `VARCHAR(255)` | YES | - | CK | `EMAIL_CHANGE`: requested sign-in address, lower case, always present; `SECURITY_REVOKE`: the address to restore after an address change, otherwise null; null for other purposes (GDPR: Personal Data) |
| `expires_at` | `TIMESTAMPTZ` | NO | - | - | Moment after which the token is rejected |
| `used_at` | `TIMESTAMPTZ` | YES | - | - | Moment of redemption (NULL while unused) |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |

**Indexes**: `pk_one_time_tokens`, `uk_one_time_tokens_hash`, `idx_one_time_tokens_user`, `idx_one_time_tokens_expires`

**Relationships**: BELONGS TO `users` (N:1) via `user_id`, deleted with the user

---

### 1.5 Entity: `user_devices`

**Description**: Browsers a user has signed in from. A sign-in whose fingerprint is unknown for the user creates a row and triggers a notification email.

**Business Rules**:
- Fingerprint is a SHA-256 digest of browser family, operating-system family and accept-language
- One row per user and fingerprint; `last_used_at` and `last_ip_address` are refreshed on every sign-in
- A "this was not me" confirmation (`SECURITY_REVOKE` token) removes every row of the user, so each browser announces itself again after the password is reset; rows are also removed with the user
- The `devices` retention policy deletes rows with `last_used_at` older than `app.retention.devices` (default 730 days); the next sign-in from such a browser counts as a new device (6.2.1)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `id` | `BIGSERIAL` | NO | Auto | PK | Unique device identifier |
| `user_id` | `BIGINT` | NO | - | FK→users | Owner of the device |
| `fingerprint` | `VARCHAR(64)` | NO | - | UK (with `user_id`) | Device fingerprint digest |
| `browser` | `VARCHAR(100)` | YES | - | - | Browser name and version for display |
| `operating_system` | `VARCHAR(100)` | YES | - | - | Operating system for display |
| `last_ip_address` | `VARCHAR(45)` | YES | - | - | IPv4/IPv6 address of the last sign-in (GDPR: Technical ID) |
| `first_seen_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | First sign-in from this device |
| `last_used_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Most recent sign-in from this device |

**Indexes**: `pk_user_devices`, `uk_user_devices_fingerprint`, `idx_user_devices_last_used`

**Relationships**: BELONGS TO `users` (N:1) via `user_id`, deleted with the user

---

### 1.6 Authorization server tables

`oauth2_registered_client`, `oauth2_authorization` and `oauth2_authorization_consent` follow the reference schema of Spring Authorization Server with the PostgreSQL adjustments it recommends (`blob` → `TEXT`, `timestamp` → `TIMESTAMPTZ`). Their columns are owned by the library and are not listed here; `oauth2_authorization.principal_name` holds the user's email address and is indexed for revocation queries. Token values in `oauth2_authorization` (authorization code, access, id and refresh token, user and device code) are stored as SHA-256 hashes, `sha256:` followed by 64 lower-case hex digits, and the first four are indexed for lookups by value (V050, 9.1.1; GDPR: Confidential); access to the table is limited to the application role. The `authorizations` retention policy deletes `oauth2_authorization` rows whose every expiry column is null or older than `app.retention.authorizations` (default 1 day), so an authorization with a live refresh token stays (6.2.1).

---

### 1.7 Entity: `role_delegations`

**Description**: Temporary handover of an approval role to a colleague. The delegate borrows the reading and approving permissions of the role for a bounded period; user management never travels with a delegation (V018).

**Business Rules**:
- Only the four approval roles can be lent: `FACULTY_SECRETARY`, `DEAN`, `RECTOR_SECRETARY`, `RECTOR` (`ck_role_delegations_type`)
- The delegator must hold that role in that organization on the day they lend it, and must hold it themselves: borrowed authority is never passed on
- The delegate must be another active user holding a current role inside the organization's subtree (`ck_role_delegations_parties`)
- The period is mandatory at both ends and lasts at most 90 days (`ck_role_delegations_dates`); it simply stops applying after `valid_to`, without any job
- One standing delegation of a role per organization per delegator at a time: overlapping periods are refused by the application
- A delegation taken back keeps its row with `revoked_at` and `revoked_by`; revoking the underlying role takes back what it had lent in the same transaction, and moving the delegate to another department takes back what they had borrowed for organizations in which they no longer hold any role
- Every revocation path locks the rows it ends (`SELECT … FOR UPDATE`), so two revocations arriving at once end a delegation once
- The delegate carries the borrowed authority in the `delegations` token claim (`ROLE:orgId:delegatorId`) and in `role_scopes`, and is signed out everywhere when it is taken back

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `delegation_id` | `BIGSERIAL` | NO | Auto | PK | Unique delegation identifier |
| `delegator_id` | `BIGINT` | NO | - | FK→users | User who lends the approval authority |
| `delegate_id` | `BIGINT` | NO | - | FK→users, CK | User who borrows it; never the delegator |
| `organization_id` | `BIGINT` | NO | - | FK→organizations | Organizational scope of the lent role |
| `role_type` | `VARCHAR(30)` | NO | - | CK | Approval role being lent |
| `reason` | `VARCHAR(500)` | YES | - | - | Why the authority was handed over, shown to the delegate |
| `valid_from` | `DATE` | NO | - | CK | First day the borrowed authority applies |
| `valid_to` | `DATE` | NO | - | CK | Last day it applies; at most `valid_from + 90` |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `revoked_at` | `TIMESTAMPTZ` | YES | - | - | When it was taken back before its last day |
| `revoked_by` | `BIGINT` | YES | - | FK→users | Who took it back |

**States** (derived, never stored):
| Value | Meaning |
|-------|---------|
| `active` | `revoked_at IS NULL` and today lies between `valid_from` and `valid_to` |
| `upcoming` | `revoked_at IS NULL` and `valid_from` is in the future |
| `expired` | `revoked_at IS NULL` and `valid_to` has passed |
| `revoked` | `revoked_at IS NOT NULL` |

**Indexes**:
- `pk_role_delegations` - Primary key on `delegation_id`
- `idx_role_delegations_delegate` - Partial B-tree on `(delegate_id, valid_from, valid_to) WHERE revoked_at IS NULL`, read when a token is issued
- `idx_role_delegations_delegator` - B-tree on `delegator_id`
- `idx_role_delegations_role` - Partial B-tree on `(delegator_id, role_type, organization_id) WHERE revoked_at IS NULL`, read when the underlying role is revoked

**Relationships**:
- BELONGS TO `users` (N:1) via `delegator_id`, `delegate_id` and `revoked_by`
- BELONGS TO `organizations` (N:1) via `organization_id`

---

### 1.8 Entity: `dashboard_preferences`

**Description**: The colour scheme and the dashboard layouts a person chose (V046, 5.1.2; V052, 9.4.1) and the getting-started progress (V055, 9.7.9). No row means the system scheme, every dashboard in its default layout and no progress saved.

**Business Rules**:
- At most one row per account; a save replaces the whole choice (`insert ... on conflict (user_id) do update`), last write wins
- `layouts` maps a dashboard (`MY_AWARDS`, `HALL_OF_FAME`, `COMMAND_CENTRE`, `UNIT_ANALYTICS` since 9.2.24, V069) to `{"order": [...], "hidden": [...]}`; both lists hold widgets of that dashboard only (`MY_AWARDS`: `KPI`, `FACT`, `TREND`, `LEVEL_STAIRS`, `IN_PROGRESS`, `LATEST`, `BY_CATEGORY`, `RANK`, `VISIBILITY`; `HALL_OF_FAME`: `KPI`, `TREND`, `RACE`, `RECORDS`, `FACT`, `TOP`, `LEVEL_MAP`; `COMMAND_CENTRE`: `TODAY`, `QUEUE`, `UNITS`, `TOP`; `UNIT_ANALYTICS`: `TOTALS`, `TREND`, `TOP`, `HIGHLIGHTS`, `COMPARISON`, `BY_CATEGORY`, `BY_LEVEL`, `BY_SOURCE`), without duplicates; the service rejects anything else with `invalid-parameter` naming the field. A missing dashboard keeps its default; widgets missing from `order` follow in their default order
- V052 moved the V046 `hidden_widgets` lists into `layouts.MY_AWARDS.hidden` with the 9.4 names (`SUMMARY`→`KPI`, `YEAR_TREND`→`TREND`, `BY_LEVEL`→`LEVEL_STAIRS`, `BY_CATEGORY` and `RANK` unchanged, `TIMELINE` dropped) and removed the column
- `onboarding` holds `{"done": [step keys], "dismissed": bool, "tourSeen": bool}`, written only by `PUT /users/me/onboarding` with its own upsert (a new row gets the default scheme and layouts; the dashboard save leaves the column alone). `done` holds stored steps of the caller's current roles only (`PROFILE`, `VISIBILITY`, `NOTIFICATIONS`, `REVIEW_QUEUE`, `IMPORT`); `NOTICE`, `FIRST_AWARD` and `DELEGATE` are decided from `consent_records`, `awards` and `role_delegations` and never stored. Keys of a role the person lost stay until the next save and are ignored
- Not audited (no trigger, no audit row): it records a display choice, not a processing decision
- Personal data: part of the export (`dashboard_preferences`, `color_scheme`, `layouts` and `updated_at` since format 1.8, `onboarding` since 1.9) and deleted by the erasure (`RoleErasure`, order 20, count `dashboardPreferencesDeleted`)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `user_id` | `BIGINT` | NO | - | PK, FK→users (`ON DELETE CASCADE`) | The account the choice belongs to |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | When the choice was last saved |
| `color_scheme` | `VARCHAR(10)` | NO | `'SYSTEM'` | CHECK `ck_dashboard_preferences_color_scheme` (`SYSTEM`, `LIGHT`, `DARK`) | `SYSTEM` follows the browser |
| `layouts` | `JSONB` | NO | `'{}'` | - | Widget order and hidden widgets per dashboard |
| `onboarding` | `JSONB` | NO | `'{}'` | - | Getting-started progress: stored steps, hidden checklist, seen tour |

**Indexes**: `pk_dashboard_preferences`

**Relationships**: BELONGS TO `users` (1:1) via `user_id`, deleted with the user

---

## 2. Award Domain

### 2.1 Entity: `awards`

**Description**: Core business entity representing professional achievements, recognition, and awards received by employees. Contains both public award information and metadata.

**Business Rules**:
- Each award belongs to exactly one user (owner). A personal award (`recipient_org_id` NULL) was received by its owner; a unit award (`recipient_org_id` set, V027) was received by a faculty or department and its owner is the faculty secretary or dean who entered and submitted it (own or delegated role whose scope covers the unit)
- A unit award belongs to the unit: `organization_id` = `recipient_org_id` from the first save (`ck_awards_recipient`), so scoped reads and reviewer routing follow the unit; the duplicate check compares it with the awards of the same unit only (other people's drafts left out), and it is part of the owner's GDPR export
- An award is entered as a `DRAFT` and may be saved with a title alone (Ukrainian or English, `ck_awards_title`); category, awarding organization and award date are required once it leaves `DRAFT` (`ck_awards_complete`, V020)
- `organization_id` of a personal award is the owner's department: set when the draft is created, refreshed at submission and kept afterwards, so scoped reads and reviewer routing do not follow a later transfer
- Only the owner may change or delete a `DRAFT`; a submitted award is changed only by the workflow
- Awards must be categorized via `category_id` before submission
- Award status follows defined workflow progression
- Verified awards display a verification badge
- Impact score calculated based on category level and awarding organization
- An award is seen by its owner and the reviewers whose scope covers it; beyond them only by the owner's choice for an approved personal award (`visibility`, V035, 4.3.1), while an approved unit award is shared with every signed-in user without a stored choice. Personal awards of a `DELETED` account are never shared; the erasure sets `visibility` to `PRIVATE` on the approved awards it keeps (6.1.5)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `award_id` | `BIGSERIAL` | NO | Auto | PK | Unique award identifier |
| `user_id` | `BIGINT` | NO | - | FK→users | Owner: the recipient of a personal award, the person who entered a unit award (V027); for a person without an account (2.5.2) the person, whose awards the faculty secretaries and deans of the person's department manage |
| `organization_id` | `BIGINT` | NO | - | FK→organizations | Owner's department at submission (V020); the recipient unit of a unit award |
| `recipient_org_id` | `BIGINT` | YES | - | FK→organizations; CK: NULL or = `organization_id`; partial index with `award_date` | Faculty or department that received the award; NULL for a personal award (V027) |
| `category_id` | `BIGINT` | YES (draft) | - | FK→award_categories | Award classification; required outside `DRAFT`; the root category of the closest level while a proposed category waits |
| `proposed_category` | `VARCHAR(100)` | YES | - | partial index on `lower(proposed_category)` | Category proposed when none of the catalogue fits (V068, 9.2.19); cleared when the award gets another category or an administrator settles it |
| `proposed_category_note` | `VARCHAR(500)` | YES | - | CK: only with `proposed_category` | Optional note to the administrator about the proposed category (V068) |
| `title` | `VARCHAR(500)` | YES | - | CK: `title` or `title_uk` | English title, stored in NFC (V064) |
| `title_uk` | `VARCHAR(500)` | YES | - | CK: `title` or `title_uk` | Ukrainian title, stored in NFC (V064) |
| `description` | `TEXT` | YES | - | App: ≤ 4000 | Detailed description |
| `description_uk` | `TEXT` | YES | - | App: ≤ 4000 | Ukrainian description |
| `awarding_organization` | `VARCHAR(255)` | YES (draft) | - | - | Organization that granted the award; required outside `DRAFT`; stored in NFC (V064) |
| `award_date` | `DATE` | YES (draft) | - | CK: ≤ today in Europe/Kyiv | Date award was granted; required outside `DRAFT`; the application also refuses dates more than 50 years back |
| `status` | `VARCHAR(20)` | NO | `'DRAFT'` | CK | Current workflow status |
| `verification_badge` | `BOOLEAN` | NO | `FALSE` | - | Set when a reviewer approves with «Документи перевірено» (the award has at least one document, 4.1.2) |
| `document_check` | `VARCHAR(10)` | YES | `NULL` | `MATCHES`, `CHECK`, `PENDING` (`ck_awards_document_check`) | How the submitted title, awarding organisation and date compare with the read certificates and diplomas (V059, 3.3.3); null without one |
| `document_confidence` | `NUMERIC(5,4)` | YES | `NULL` | 0-1 (`ck_awards_document_confidence`) | Lowest calibrated field probability among the compared fields (V059; the lowest reading confidence while the field model is off, 3.4.4); null without a reading |
| `document_check_model` | `VARCHAR(16)` | YES | `NULL` | - | Version of the field model the stored check used: the first 16 hex digits of the SHA-256 of `field-model.json`, `off` while the model is off (V061, 3.4.4); a start with another version recomputes the check of every pending award once; null before 3.4.4 |
| `impact_score` | `INTEGER` | YES | - | CK: 0-100 | Calculated significance score |
| `external_url` | `VARCHAR(2048)` | YES | - | - | Link to external verification |
| `creation_key` | `UUID` | YES | - | UQ with `user_id` (partial) | `Idempotency-Key` of the `POST /awards` request that created the draft, generated by the browser once per new award; a repeat with the same key answers this award instead of creating another (V049, 8.1.4). Not personal data; null for awards created without a key |
| `visibility` | `VARCHAR(20)` | NO | `'PRIVATE'` | CK: `PRIVATE`, `UNIVERSITY`, `PUBLIC` | Owner's choice for an approved personal award: `PRIVATE` (owner and scoped reviewers), `UNIVERSITY` (also signed-in colleagues on the achievements page), `PUBLIC` (also the public page, 4.3.2); written only by `PUT /awards/{id}/visibility`, without a new `version` or award version (V035) |
| `source` | `VARCHAR(10)` | NO | `'FORM'` | CK: `FORM`, `IMPORT` | How the award was entered: `FORM` (award form and review path) or `IMPORT` (an approved past award read from a faculty spreadsheet without a review request, 2.5.5; shown as «Імпортовано»); set once, never changed (V054) |
| `search_vector` | `TSVECTOR` | NO | generated | `GENERATED ALWAYS AS … STORED` | Words of `title` and `title_uk` (weight A), `awarding_organization` (B), `description` and `description_uk` (C), `simple` configuration, each text through `search_words()` (NFC, apostrophes `'`, `’`, `ʼ` and the backtick removed, every run of characters other than letters and digits read as a space, so `2024-2025` gives `2024` and `2025`); never written by the application (V047, 5.4.1; V048, 5.4.2) |
| `search_text` | `TEXT` | NO | generated | `GENERATED ALWAYS AS … STORED` | Lower-cased `search_words()` of `title`, `title_uk` and `awarding_organization`, for the trigram typo fallback (V047, V048) |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |
| `version` | `BIGINT` | NO | `1` | - | Optimistic locking version; a new draft starts at 1 and every save that changes a field adds 1 (`award_versions.version_number`) |

**Status Values** (`status`):
| Value | Description | Transitions To |
|-------|-------------|----------------|
| `DRAFT` | Initial state, being edited | PENDING |
| `PENDING` | Submitted, awaiting approval | APPROVED, REJECTED, DRAFT (returned for changes, or withdrawn by the owner before a claim) |
| `APPROVED` | Approved through workflow | ARCHIVED |
| `REJECTED` | Rejected during workflow; final | - |
| `ARCHIVED` | Historical record, no longer active | - |

**Impact Score Calculation** (0-100):
- Base score from the category's recognition level (§2.2: Speciality 10, Department 20, College 30, Faculty 40, Local 45, University 60, Regional 70, National 80, International 100)
- Modifiers based on awarding organization prestige

**Constraints added by V020**:
- `ck_awards_title` - `title IS NOT NULL OR title_uk IS NOT NULL`
- `ck_awards_complete` - `status = 'DRAFT'` or category, awarding organization and award date all present
- `ck_awards_visibility` - `visibility IN ('PRIVATE', 'UNIVERSITY', 'PUBLIC')` (V035)
- `ck_awards_visibility_personal` - `recipient_org_id IS NULL OR visibility = 'PRIVATE'`: a unit award has no stored choice (V035)
- `ck_awards_date` - recreated as `award_date <= (now() AT TIME ZONE 'Europe/Kyiv')::date`; the V005 version compared with the session date (UTC) and refused awards dated today between 00:00 and 03:00 Kyiv time
- `fk_awards_organizations` - `organization_id` → `organizations(org_id)`

**Proposed category (V068, 9.2.19)**: the person entering a draft proposes a name, the closest recognition level and an optional note; the draft takes the active root category of that level, so it can be submitted and analytics count it at that level. An administrator (`system:configure`) sees the waiting proposals grouped by name (case ignored) and level, and either adds the category under the root of the level (`is_system = FALSE`) or maps it to an existing active category; every award of the group moves to it, a submitted award's impact score follows the new level, and each award gets a `CORRECTED` version whose comment names the settlement. `ck_awards_proposed_category` - `proposed_category IS NOT NULL OR proposed_category_note IS NULL`.

**Submission** (`POST /awards/{id}/submit`): under a row lock on the draft, `status` becomes `PENDING`, `impact_score` the level base score, `organization_id` the owner's current department, one `award_requests` row is created (`SUBMITTED`, `FACULTY_SECRETARY`) and an `AWARD_SUBMITTED` row is written to `audit_logs` (`entity_type = 'awards'`, `entity_id` = the award). A draft with a possible duplicate (another award of the same block, owner or recipient unit, with a `pg_trgm` similarity of at least 0.3 on the lower-cased `title` or `title_uk` as candidates, then a title similarity of at least 0.5 and a duplicate probability of at least `app.duplicates.probability`, 0.5, by the model of `duplicate_model_fits`, §2.8) is submitted only when the owner confirms it; the audit row then carries `duplicateAcknowledged: true`. A returned or withdrawn draft keeps its `award_requests` row: the submission locks it before the draft and reuses it (`SUBMITTED` at the returning level after a return, at the start level after a withdrawal; reviewer cleared, new `submitted_at` and `deadline`), so its `review_decisions` stay on the timeline; the audit row carries `resubmittedFrom`. Such a draft cannot be deleted (409 `award-has-request`).

**Document check** (V059, 3.3.3): computed in the application, never while the award is a draft: at submission and resubmission, after a reviewer correction, when a reading of one of its documents finishes while the award is `PENDING`, and once at start for pending awards with a certificate or diploma and no check. Per field (`title_uk`, `awarding_organization`, `award_date`) the best reading of the certificates and diplomas is `MATCH` when equal after NFC, case, quotes, apostrophes, dashes and spaces (an issuer alias counts as equal) and read at or above `app.ocr.threshold`, `LOW` when equal below it, `DIFFERS` or `NOT_FOUND`. The award is `MATCHES` when all three match, `PENDING` while a certificate or diploma is `PENDING` or `PROCESSING`, `CHECK` otherwise (also when every one `FAILED`). Written with a plain `UPDATE` that leaves `version` unchanged and only when the value changes; the `awards` audit trigger records it.

**Withdrawal** (`POST /awards/{id}/withdraw`, V030): the owner of a `PENDING` award whose request is `SUBMITTED` or `ESCALATED` with no `current_reviewer_id` sets the request `WITHDRAWN` (deadline null) and the award `DRAFT`, under the same request row lock as a claim; `AWARD_WITHDRAWN` is written to `audit_logs` with the former status and level.

**Indexes**:
- `pk_awards` - Primary key on `award_id`
- `idx_awards_organization_status` - B-tree on `(organization_id, status)` for scoped reads (V020)
- `idx_awards_user_date` - B-tree on `(user_id, award_date DESC)` (V012), also used by the duplicate check of 2.1.2
- `idx_awards_user` - B-tree on `user_id`
- `idx_awards_category` - B-tree on `category_id`
- `idx_awards_status` - B-tree on `status`
- `idx_awards_date` - B-tree on `award_date DESC`
- `idx_awards_user_status` - B-tree on `(user_id, status)`
- `idx_awards_category_date` - B-tree on `(category_id, award_date DESC)`
- `idx_awards_category_status` - B-tree on `(category_id, status)` (V012)
- `idx_awards_pending` - Partial B-tree on `(user_id, created_at DESC)` where `status = 'PENDING'`
- `idx_awards_approved` - Partial B-tree on `award_date DESC` where `status = 'APPROVED'`
- `idx_awards_search` - Full-text GIN on `search_vector` (V047; replaces V005's `ftidx_awards_title` and `ftidx_awards_title_uk`, dropped)
- `trgm_awards_search` - Trigram GIN on `search_text` (V047)
- `trgm_awards_title` - Trigram GIN on `title` (V012)
- `idx_awards_title_lower_trgm`, `idx_awards_title_uk_lower_trgm` - Trigram GIN on `lower(title)` and `lower(title_uk)`, the candidate prefilter of the duplicate check (similarity at least 0.3, V063)
- `ix_awards_document_check` - B-tree on `(document_check, document_confidence)` for the reviewer queue's check filter and order (V059)
- `ux_awards_creation_key` - Partial unique B-tree on `(user_id, creation_key)` where `creation_key IS NOT NULL` (V049): two creations of one owner under one key store one draft, also when they arrive at once

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`
- BELONGS TO `award_categories` (N:1) via `category_id`
- BELONGS TO `organizations` (N:1) via `organization_id`, fixed at submission
- HAS MANY `documents` (1:N)
- HAS MANY `award_versions` (1:N), deleted with the award
- HAS ONE `award_requests` (1:1)

---

### 2.2 Entity: `award_categories`

**Description**: Classification system for awards defining categories, recognition levels, and approval requirements.

**Business Rules**:
- Categories are hierarchical (optional parent category)
- Recognition level determines minimum approval authority
- Categories with higher levels require escalation in workflow
- System-defined categories cannot be deleted

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `category_id` | `BIGSERIAL` | NO | Auto | PK | Unique category identifier |
| `name` | `VARCHAR(100)` | NO | - | UK | Category name (English) |
| `name_uk` | `VARCHAR(100)` | YES | - | - | Category name (Ukrainian) |
| `description` | `TEXT` | YES | - | - | Category description |
| `level` | `VARCHAR(20)` | NO | - | CK | Recognition level |
| `parent_category_id` | `BIGINT` | YES | - | FK→award_categories | Parent category |
| `sort_order` | `INTEGER` | NO | `0` | - | Display order |
| `is_active` | `BOOLEAN` | NO | `TRUE` | - | Active status |
| `is_system` | `BOOLEAN` | NO | `FALSE` | - | System-defined (non-deletable) |
| `keywords` | `TEXT[]` | NO | `'{}'` | - | Lower-case Ukrainian and English stems that suggest the category (V021) |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |

**Recognition Levels** (`level`, application enum `RecognitionLevel`):

The minimum approval level is the lowest role that may give the final approval; every role above it in the line Faculty Secretary → Dean → Rector's Secretary → Rector may approve as well. Only national and international awards climb past the faculty secretary (design review of 2026-10-04, V026 rescored submitted awards).

| Value | Description | Minimum Approval Level | Impact Base Score |
|-------|-------------|------------------------|-------------------|
| `SPECIALITY` | Recognition within an academic speciality | Faculty Secretary | 10 |
| `DEPARTMENT` | Department-level recognition | Faculty Secretary | 20 |
| `COLLEGE` | Recognition by a university college | Faculty Secretary | 30 |
| `FACULTY` | Faculty-level recognition | Faculty Secretary | 40 |
| `UNIVERSITY` | University-level recognition | Faculty Secretary | 50 |
| `LOCAL` | City or community recognition | Faculty Secretary | 60 |
| `REGIONAL` | Oblast-level recognition | Faculty Secretary | 70 |
| `NATIONAL` | National-level recognition | Rector's Secretary | 80 |
| `INTERNATIONAL` | International recognition | Rector's Secretary | 100 |

**Reference data**: rows are seeded by `R__seed_award_categories.sql` (one root per level, subcategories below it), upserted by `category_id`; system categories removed from the seed are deactivated, never deleted, so existing awards keep their category.

**Keywords** (category suggestion, V021): each keyword is one or more stems; a stem matches the start of a word of the award title or awarding organisation, the stems of one keyword match consecutive words. Keywords of a root name its recognition level («міжнародн», «international»), keywords of a subcategory its kind of award («best paper», «грант»). They are reference data written by the category seed.

**Indexes**:
- `pk_award_categories` - Primary key on `category_id`
- `uk_award_categories_name` - Unique on `name`
- `idx_award_categories_level` - B-tree on `level`
- `idx_award_categories_parent` - B-tree on `parent_category_id`
- `idx_award_categories_active` - Partial B-tree on `category_id` where `is_active`
- `idx_award_categories_sort` - B-tree on `(sort_order, name)`
- `idx_award_categories_keywords` - GIN on `keywords` (V021)

**Relationships**:
- BELONGS TO `award_categories` (N:1, self-reference) via `parent_category_id`
- HAS MANY `award_categories` (1:N, children)
- HAS MANY `awards` (1:N)

---

### 2.3 Entity: `documents`

**Description**: File metadata for documents attached to awards (Feature 3.1). The content is kept in the private S3 bucket `award-documents` (MinIO, ADR-021), encrypted at rest by the storage; only metadata is in the database. Columns for AI-parsed results are reserved for the deferred OCR features (3.2, 3.3).

**Business Rules**:
- Documents belong to an award; `request_id` is reserved for documents added during a resubmission (Epic 4)
- Upload and deletion only on the owner's `DRAFT`; documents of a submitted award are frozen (Feature 3.1 D-5)
- Maximum file size: 10MB per document; at most 10 documents per award; one copy of a file per award (`uq_documents_award_checksum`)
- Allowed formats: PDF, JPEG (`.jpg`, `.jpeg`), PNG, WEBP, decided from the leading bytes of the content; `file_type` and `mime_type` come from the content, never from the request
- Object key `awards/<award_id>/<random UUID>`: no file name or personal data in the key (Feature 3.1 D-1)
- The object is written before the row and removed when the transaction rolls back; objects of deleted rows are removed after the commit; a daily sweep removes objects older than 24 h that no row refers to
- Readers of a document are the readers of its award; every download writes a `DOCUMENT_DOWNLOAD` row to `audit_logs`
- The owner of an approved personal award shared at `UNIVERSITY` or `PUBLIC` may show chosen documents to colleagues (`shown_to_colleagues`, V037, 4.3.8): any signed-in user then lists them on `GET /achievements/{id}` and downloads them (`DOCUMENT_DOWNLOAD` with `via: colleague`) while the award stays shared and the owner's account is not `DELETED`. The public page never serves a document. Going back to `PRIVATE` clears every flag of the award; `PUBLIC` ↔ `UNIVERSITY` keeps them
- AI parsing (deferred) extracts metadata from scanned certificates; a confidence score below 0.7 triggers manual review

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `document_id` | `BIGSERIAL` | NO | Auto | PK | Unique document identifier |
| `award_id` | `BIGINT` | YES | - | FK→awards | Associated award |
| `request_id` | `BIGINT` | YES | - | FK→award_requests | Associated request |
| `file_name` | `VARCHAR(255)` | NO | - | - | Uploaded name: last path segment, control characters removed, extension of the content, max 255 characters |
| `file_type` | `VARCHAR(50)` | NO | - | CK | Format found in the content: `PDF`, `JPEG`, `PNG`, `WEBP` (`JPG` allowed by the check, not written) |
| `mime_type` | `VARCHAR(100)` | YES | - | - | Media type of the format; the download is served with it |
| `file_size` | `BIGINT` | NO | - | CK: ≤10485760 | File size in bytes |
| `storage_bucket` | `VARCHAR(100)` | NO | - | - | Object storage bucket name |
| `storage_key` | `VARCHAR(500)` | NO | - | - | Object key `awards/<award_id>/<random UUID>` |
| `storage_url` | `VARCHAR(2048)` | YES | - | - | Unused: downloads go through `GET /api/v1/documents/{id}`, no pre-signed URLs |
| `checksum_sha256` | `VARCHAR(64)` | YES | - | UQ with `award_id` | SHA-256 of the content, hex; one copy of a file per award |
| `parsed_metadata` | `JSONB` | YES | - | - | The reading by the OCR engine (structure below, Feature 3.2); personal data of the owner: in the owner's export, erased with the row, left out of the audit trail (V056) |
| `confidence_score` | `NUMERIC(5,4)` | YES | - | CK: 0-1 | Confidence of the reading; below 0.7 the status is `MANUAL_REVIEW` (the lowest of `titleUk`, `awardingOrganization` and `awardDate`, 0 when one is missing; since 3.4.4 their calibrated probabilities while the field model is on) |
| `processing_status` | `VARCHAR(20)` | NO | `'PENDING'` | CK | Reading state (values below); the application writes `PENDING` or `SKIPPED` at upload, V056 moved earlier rows to `SKIPPED` |
| `processed_at` | `TIMESTAMPTZ` | YES | - | - | When the reading finished (`COMPLETED`, `MANUAL_REVIEW`, `FAILED`) |
| `uploaded_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Upload timestamp |
| `uploaded_by` | `BIGINT` | NO | - | FK→users | Uploader user ID |
| `document_type` | `VARCHAR(30)` | NO | `'SUPPORTING_DOCUMENT'` | CK | Chosen by the uploader: `CERTIFICATE`, `DIPLOMA`, `SUPPORTING_DOCUMENT`, `PHOTO` (V025) |
| `description` | `VARCHAR(500)` | YES | - | - | Optional note of the uploader (V025) |
| `shown_to_colleagues` | `BOOLEAN` | NO | `FALSE` | - | Owner's choice to show the document to signed-in colleagues while its approved personal award is shared; written only by `PUT /documents/{id}/sharing` and cleared when the award returns to `PRIVATE` (V037) |
| `audit_sample` | `BOOLEAN` | NO | `FALSE` | - | In the random audit sample: drawn at upload of a certificate or diploma with probability `app.ocr.risk.audit-share` (0.10), independent of the reading; such an award is never decided in a batch, and only these documents' reviewer marks calibrate the document check threshold (V065, 3.4.18; earlier documents stay outside) |

**Processing Status Values** (`processing_status`):
| Value | Description | Next States |
|-------|-------------|-------------|
| `PENDING` | A certificate or diploma queued for reading (`DocumentQueued` in the event registry) | PROCESSING |
| `PROCESSING` | An attempt has started; stays here between attempts while the engine is unavailable, and a restart leaves it here for the retry | COMPLETED, MANUAL_REVIEW, FAILED |
| `COMPLETED` | Read with a confidence of 0.7 or more | VERIFIED |
| `MANUAL_REVIEW` | Read with a confidence below 0.7; the owner checks the suggestions | VERIFIED |
| `FAILED` | Refused by the engine (413, 415, 422), content missing, or the engine unavailable for `app.ocr.max-attempts` (3) attempts | - |
| `SKIPPED` | Not read: another document type, uploaded before Feature 3.2, or reading switched off (V056) | - |
| `VERIFIED` | A certificate or diploma of an award approved with `verified: true` (3.3.4) | - |

**Parsed Metadata JSONB Structure**:
```json
{
  "engine": {"name": "tesseract", "version": "5.3.4", "languages": "ukr+eng",
    "languageData": "ukr 1:4.1.0-2, eng 1:4.1.0-2", "kindModel": "1ff204b0e525f199"},
  "source": "OCR",
  "attempts": 1,
  "pages": 1,
  "millis": 6400,
  "text": "ПОЧЕСНА ГРАМОТА …",
  "fields": {
    "titleUk": {"value": "Почесна грамота Міністерства освіти і науки України", "confidence": 0.86,
      "features": {"lineConfidence": 0.86, "rule": "ANCHORED", "length": 51, "letterShare": 0.8824,
        "featuresVersion": 1, "source": "OCR", "pages": 1, "angle": -2.1, "grayRange": 0.62,
        "meanConfidence": 0.81, "lineCount": 9}}
  },
  "outcome": {"titleUk": "ACCEPTED", "awardingOrganization": "CORRECTED", "awardDate": "ACCEPTED"}
}
```

`engine` names the engine, its language data and the version of its kind model (`languageData` and `kindModel` since 3.4.10, `off` while no model is loaded). `text` is the recognised text, at most 20 000 characters; `fields` holds the fields found (`titleUk`, `descriptionUk`, `awardingOrganization`, `awardDate` as ISO date), each `{value, confidence}`, the awarding organisation with `recognised` when a learned alias replaced the suggestion (the key its votes use, 3.2.7); a field not found is absent.
`features` (3.4.1, `featuresVersion` 1) are numbers for the recognition models of 3.4.4, never text of the
document: the field's `lineConfidence` (mean of its lines), the `rule` that placed it (`ANCHORED`, `POSITIONAL`,
`FALLBACK`, `GUESSED`, `IMAGE`: the kind word recognised from the image, 3.4.10, its line confidence being the
calibrated probability), `issuerSimilarity` (issuer only: similarity to the nearest known issuer, 1 for a learned
alias), `length` and `letterShare` of the value, `dateComplete` (date only), then the document numbers repeated in
every field: `source`, `pages`, `angle` (largest applied deskew over the preprocessed pages, degrees) and
`grayRange` (smallest gray range before the stretch, 0 to 1), both absent for a text layer or when no page was
preprocessed, `meanConfidence` of all lines and `lineCount`. Readings stored before 3.4.1 have no `features`; no
API answer returns them, only the owner's export.
While an attempt runs only `attempts` is set; a failure stores `attempts` and `error` (the engine's code,
`unavailable` or `content-missing`). `outcome` (3.2.5) is added when the award is submitted, once per document:
per suggested field `ACCEPTED` (submitted value equal to the suggestion after NFC and whitespace normalisation),
`CORRECTED` or `CLEARED` (submitted empty); a resubmission leaves it unchanged.

**Indexes**:
- `pk_documents` - Primary key on `document_id`
- `idx_documents_award` - B-tree on `award_id`
- `idx_documents_request` - B-tree on `request_id`
- `idx_documents_uploader` - B-tree on `uploaded_by`
- `idx_documents_status` - B-tree on `processing_status`
- `idx_documents_pending` - Partial B-tree on `uploaded_at` where `processing_status = 'PENDING'`
- `idx_documents_uploaded` - B-tree on `uploaded_at DESC` (V012)
- `idx_documents_type` - B-tree on `file_type` (V012)
- `gin_documents_metadata` - GIN on `parsed_metadata`
- `gin_documents_metadata_path` - GIN on `parsed_metadata jsonb_path_ops`
- `uq_documents_award_checksum` - Unique B-tree on `(award_id, checksum_sha256)` (V025)
- `idx_documents_shown` - Partial B-tree on `award_id` where `shown_to_colleagues` (V037)
- `idx_documents_audit_sample` - Partial B-tree on `award_id` where `audit_sample` (V065)

**Relationships**:
- BELONGS TO `awards` (N:1) via `award_id`
- BELONGS TO `award_requests` (N:1) via `request_id`
- BELONGS TO `users` (N:1) via `uploaded_by`

---

### 2.4 Entity: `award_versions`

**Description**: One row per saved state of an award (Feature 2.2, V023), written by the application in the transaction of the change. It records the business fields as a snapshot; the field changes between two versions are computed when read. The table follows the award's lifecycle, while `audit_logs` stays the untouched compliance record (Feature 2.2 D-2).

**Business Rules**:
- A version is written after the award is flushed by the draft creation (`CREATED`), a save that moved `awards.version` (`UPDATED`; a save without a change writes none) and the submission (`SUBMITTED`); a failed save writes none, as it rolls back with the change
- A reviewer's correction of a pending award (4.2, story 2.4.1) writes a `CORRECTED` version with the reviewer as actor and the reason in `comment`, in the transaction of the correction
- `version_number` is the award's `version` after the change; V023 wrote one `BASELINE` row per existing award with its current state and version and no actor
- Rows are immutable: `trg_award_versions_immutable` refuses every update except clearing `actor_id` (`ON DELETE SET NULL` when the actor's account is erased)
- Deleted with the award (`ON DELETE CASCADE`); an erasure deletes every award of the person that is not `APPROVED` with its versions, keeps the approved ones with theirs, and clears `actor_id` wherever the person acted (6.1.5)
- Readable by the owner in full and, from the first `SUBMITTED` version (or the `BASELINE` of an award submitted before V023), by readers whose scope covers `awards.organization_id`

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `version_id` | `BIGSERIAL` | NO | Auto | PK | Row identifier |
| `award_id` | `BIGINT` | NO | - | FK→awards `ON DELETE CASCADE` | The award |
| `version_number` | `BIGINT` | NO | - | UNIQUE with `award_id` | `awards.version` after the change |
| `action` | `VARCHAR(20)` | NO | - | CHECK | `BASELINE`, `CREATED`, `UPDATED`, `SUBMITTED`, `DECIDED` (a reviewer decision changed the award's status, V029), `CORRECTED` (a reviewer corrected a pending award, V034) |
| `actor_id` | `BIGINT` | YES | - | FK→users `ON DELETE SET NULL` | Who saved the version; NULL for baselines and erased accounts |
| `snapshot` | `JSONB` | NO | - | - | `title`, `titleUk`, `description`, `descriptionUk`, `awardingOrganization`, `awardDate` (ISO date), `categoryId`, `status`, `impactScore`, `verificationBadge`, `externalUrl`, `organizationId` |
| `changed_fields` | `TEXT[]` | YES | - | - | Snapshot keys that differ from the previous version; NULL for the first |
| `comment` | `TEXT` | YES | - | - | The reviewer's reason for a `CORRECTED` version (1–1000 characters, checked by the application); NULL otherwise (V034) |
| `created_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the version was saved |

**Constraints**:
- `uk_award_versions_number` - `UNIQUE (award_id, version_number)`
- `ck_award_versions_action` - action in the list above
- `fk_award_versions_awards`, `fk_award_versions_actor`

**Indexes**:
- `pk_award_versions` - Primary key on `version_id`
- `uk_award_versions_number` - also serves the reads by award, newest first
- `idx_award_versions_actor` - B-tree on `actor_id` for clearing the actor on erasure

**Relationships**:
- BELONGS TO `awards` (N:1) via `award_id`
- BELONGS TO `users` (N:1) via `actor_id`

---

### 2.5 Entity: `ocr_alias_votes`

**Description**: Corrections of the awarding organisation suggested by the reading of a certificate (V057, 3.2.5). When an owner submits an award with another awarding organisation than the one suggested, the normalised suggestion and the submitted value are kept as that owner's vote.

**Business Rules**:
- One vote per owner and recognised text (`uk_ocr_alias_votes_field_recognised_user`); a newer correction replaces the value and `created_at` (`insert ... on conflict do update`), the latest wins
- A later reading applies the owner's own vote once at least two owners voted for its value (3.4.7; until then the reading stays as read); another owner's value applies once at least two owners voted for it (the value with most owners, then the newest) and only when it names a known issuer (`ocr/issuers.txt` or an active unit), suggested by the canonical name. The suggestion then has rule certainty 1.0
- `recognised` is the stored suggestion (the canonical name of a known issuer, the header line as read otherwise) after `SimilarityUtils.normalise` (NFC, lower case, one apostrophe, no quotes, single spaces); when a learned alias produced the suggestion, the suggestion it replaced (`recognised` in the stored field), so a correction of the alias replaces that vote (3.2.7)
- `value` is the submitted awarding organisation in NFC with single spaces (V058 normalised the earlier rows); only the first uploaded certificate of an award with an issuer suggestion votes
- Only the awarding organisation is voted on; titles, dates and names never are
- Not audited (no trigger): the submission that caused it is audited
- Personal data: part of the export (`ocr_alias_votes` since format 1.10) and deleted by the erasure (`DocumentErasure`, order 35, count `aliasVotesDeleted`); the account row is anonymised, not deleted, so the cascade does not apply there

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `vote_id` | `BIGSERIAL` | NO | auto | PK | Identifier |
| `field` | `VARCHAR(30)` | NO | - | CHECK `ck_ocr_alias_votes_field` (`AWARDING_ORGANIZATION`) | The corrected field |
| `recognised` | `VARCHAR(500)` | NO | - | - | The suggestion as read, normalised |
| `value` | `VARCHAR(255)` | NO | - | - | The value submitted instead |
| `user_id` | `BIGINT` | NO | - | FK→users (`ON DELETE CASCADE`) | The owner who voted |
| `created_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the vote was cast or last replaced |

**Indexes**: `ocr_alias_votes_pkey`, `uk_ocr_alias_votes_field_recognised_user`, `idx_ocr_alias_votes_field_recognised` on `(field, recognised)`

**Relationships**: BELONGS TO `users` (N:1) via `user_id`

---

### 2.6 Entity: `ocr_field_reviews`

**Description**: Reviewer marks on the fields a certificate or diploma read (V060, 3.3.4). A reviewer who may decide the open request flags the fields read wrong in the review pane; an approval with `verified: true` that completes the award adds an unflagged row for every other field the pane showed. The rows are the labels of the field model and the threshold guarantee of Feature 3.4.

**Business Rules**:
- One row per document and field (`uk_ocr_field_reviews_document_field`); `PUT /documents/{id}/field-flags` replaces the flagged rows of the document: named fields are flagged with the confidence of their reading (`insert ... on conflict do update`, the last reviewer and time kept), flagged rows of fields no longer named are deleted
- A verified approval (single or batch) that completes the award inserts unflagged rows for the fields the pane showed (title, issuer and date of the document the check names for each) without a row (`on conflict do nothing`), so a flag stays a flag; the document's `processing_status` becomes `VERIFIED` in the same transaction; an approval that passes the request on writes nothing (3.4.7)
- A new reading attempt of a document deletes its rows, so marks never apply to a newer reading (3.4.7)
- `confidence` is the value the pane showed: the reading confidence until 3.4.4, the calibrated probability after it
- No content: the field key, the confidence and the flag only; never the read or submitted value
- Not audited (no trigger): the decision that verifies is audited
- Personal data of the reviewer: part of the export (`ocr_field_reviews` since format 1.11, the reviewer's own marks without the document); on the erasure `reviewer_id` becomes null (`DocumentErasure`, count `fieldMarksReleased`) and the marks stay as labels; rows of the erased person's own documents go with the documents (cascade)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `review_id` | `BIGSERIAL` | NO | auto | PK | Identifier |
| `document_id` | `BIGINT` | NO | - | FK→documents (`ON DELETE CASCADE`) | The read document |
| `field` | `VARCHAR(30)` | NO | - | CHECK `ck_ocr_field_reviews_field` (`titleUk`, `descriptionUk`, `awardingOrganization`, `awardDate`) | The read field |
| `confidence` | `NUMERIC(5,4)` | NO | - | CHECK `ck_ocr_field_reviews_confidence` (0 to 1) | The confidence the reviewer was shown |
| `flagged` | `BOOLEAN` | NO | - | - | True when marked as read wrong |
| `reviewer_id` | `BIGINT` | YES | - | FK→users (`ON DELETE SET NULL`) | Who marked or verified last; null after the erasure |
| `reviewed_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the row was written or last replaced |

**Indexes**: `ocr_field_reviews_pkey`, `uk_ocr_field_reviews_document_field`, `idx_ocr_field_reviews_field_reviewed` on `(field, reviewed_at)` (calibration window of 3.4.5), `idx_ocr_field_reviews_reviewer` on `(reviewer_id)` (export, erasure)

**Relationships**: BELONGS TO `documents` (N:1) via `document_id`; → `users` (N:1, reviewer, optional)

---

### 2.7 Entity: `ocr_risk_thresholds`

**Description**: Runs of the document check calibration (V062, 3.4.5). Each run of the job (`APP_OCR_CALIBRATION_CRON`, default 05:00 Kyiv) chooses the threshold on the lowest field probability by Learn-then-Test: 0.99, 0.98, …, 0.50 are tested in order, each with the binomial p-value P(Bin(n, ε) ≤ k), and the last one before the first p-value above δ is kept (1 when 0.99 already fails), so at most ε of the checked awards are `MATCHES` with a wrong field, with probability at least 1 − δ.

**Business Rules**:
- The latest row is in force while the field model is on; without a row the counts shipped in `field-model.json` give the threshold (not stored); with the model off the reading threshold `app.ocr.threshold` (0.7) applies and no bound is shown
- Calibration units: one per document with `processing_status` `VERIFIED` and marks on title, issuer or date in `ocr_field_reviews` within `app.ocr.risk.window-days` (365), its lowest marked probability floored to hundredths, wrong when a field is flagged; at least `app.ocr.risk.min-units` (200) of them → source `MARKS`, otherwise the shipped counts → `SHIPPED`
- Every run stores a row under a transaction-scoped advisory lock; when the threshold differs from the previous row (or there is none) the job writes one `OCR_THRESHOLD_COMPUTED` audit row, so two instances or two runs a day audit one change once; every run then recomputes the check of every pending award with a certificate or diploma (only a differing check is written, and an award that fails is retried on the next run)
- Aggregates only: no document, person or text; not audited by trigger

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `computation_id` | `BIGSERIAL` | NO | auto | PK | Identifier |
| `threshold` | `NUMERIC(3,2)` | NO | - | CHECK `ck_ocr_risk_thresholds_threshold` (0.50 to 1.00) | Lowest field probability an award needs for `MATCHES`; 1 stands for no threshold when no tested value passed, and then no award matches |
| `epsilon` | `NUMERIC(4,3)` | NO | - | - | Bound on the share of checked awards that are `MATCHES` and wrong (`JOINT`, `app.ocr.risk.epsilon`, 0.02), or on the share of wrong ones among `MATCHES` (`CONDITIONAL`, `app.ocr.risk.conditional-epsilon`, 0.05, 9.7.23) |
| `delta` | `NUMERIC(4,3)` | NO | - | - | Allowed probability that the bound fails (`app.ocr.risk.delta`, 0.10) |
| `source` | `VARCHAR(10)` | NO | - | CHECK `ck_ocr_risk_thresholds_source` (`MARKS`, `SHIPPED`) | Where the calibration units came from |
| `units` | `INTEGER` | NO | - | CHECK `ck_ocr_risk_thresholds_counts` (errors between 0 and units) | Calibration documents (n) |
| `errors` | `INTEGER` | NO | - | - | Documents at or above the threshold with a wrong field (k), an estimate and not a bound |
| `curve` | `JSONB` | NO | - | - | Every tested threshold with `threshold`, `units`, `errors`, `pValue`, the failing one last |
| `computed_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the job ran |
| `error_steps` | `JSONB` | YES | - | - | Monotone (pool-adjacent-violators) estimate of document error over the calibration documents of the run: steps `from`, `units`, `wrong`, lowest probability first; orders `CHECK` awards in the review queue (V066, 9.7.20); null for runs stored before |
| `guarantee` | `VARCHAR(11)` | NO | `'JOINT'` | CHECK `ck_ocr_risk_thresholds_guarantee` (`JOINT`, `CONDITIONAL`) | Which share epsilon bounds: `MATCHES` and wrong among all checked (`JOINT`), or wrong among `MATCHES` (`CONDITIONAL`, Bonferroni over the 50 tested values, from `app.ocr.risk.conditional-min-units` marked documents, 3000) (9.7.21) |

**Indexes**: `ocr_risk_thresholds_pkey`, `idx_ocr_risk_thresholds_computed` on `(computed_at DESC)`

**Relationships**: none

### 2.8 Entity: `duplicate_model_fits`

**Description**: Fits of the duplicate model (V063, 3.4.6). Two awards of one block (personal awards of the same owner, unit awards of the same recipient unit) with a title similarity of at least 0.3 form a candidate pair with a comparison vector: title (highest `pg_trgm` similarity of `title` and `title_uk`: ≥ 0.9, ≥ 0.7, ≥ 0.5, below), date (same, ≤ 7 days, ≤ 366 days, more), issuer (equal text after trimming and lower-casing, similarity ≥ 0.8, different, blank), category (same, different) and a shared document file (a document of each with the same `checksum_sha256`). The Fellegi-Sunter model with three latent classes, duplicate D, series S (the same event of another year) and unrelated U, gives P(D | γ) = π_D ∏ θ_Dj(γ_j) / Σ_c π_c ∏ θ_cj(γ_j); a pair is a possible duplicate from `app.duplicates.probability` (0.5) with a title similarity of at least 0.5 (two different awards of one day with the same issuer and a weakly similar title would otherwise be reported).

**Business Rules**:
- The weekly job (`APP_DUPLICATE_FIT_CRON`, default Monday 05:30 Kyiv) fits π and θ by EM (add-one smoothing, stops on a log-likelihood gain under 1e-6 or after 300 iterations; runs from the heuristic start and 20 random starts with a fixed seed and keeps the passing run with the highest log-likelihood, 9.7.19; D is the class with the most pairs at the top title level and a date within 7 days; a fit whose D class is not closer in title and date than the others or weighs more than one half does not pass, and when no run passes the shipped parameters are stored instead; each block contributes at most 200 pairs) when the database has at least `app.duplicates.min-pairs` (10 000) candidate pairs → source `EM`; otherwise it stores the parameters shipped in `duplicates/duplicate-model.json` → `SHIPPED`
- The latest row is in force from the start of the application and after each run; without a row the shipped parameters apply
- Every run stores a row under a transaction-scoped advisory lock; no audit row (the table is the record of the fits)
- Aggregates only: no award, person or text; not audited by trigger

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `fit_id` | `BIGSERIAL` | NO | auto | PK | Identifier |
| `source` | `VARCHAR(10)` | NO | - | CHECK `ck_duplicate_model_fits_source` (`EM`, `SHIPPED`) | Fitted on the database or shipped |
| `pairs` | `INTEGER` | NO | - | CHECK `ck_duplicate_model_fits_counts` (pairs and iterations ≥ 0) | Candidate pairs the parameters were fitted on |
| `match_share` | `NUMERIC(6,5)` | NO | - | CHECK `ck_duplicate_model_fits_share` (0 to 1) | Weight of the duplicate class π_D |
| `parameters` | `JSONB` | NO | - | - | `classes` (`D`, `S`, `U`), `weights`, `theta` per field (`title`, `date`, `issuer`, `category`, `file`): one row of level probabilities per class |
| `iterations` | `INTEGER` | NO | - | - | EM iterations; 0 for shipped parameters |
| `log_likelihood` | `DOUBLE PRECISION` | YES | - | - | Final log-likelihood; null for shipped parameters |
| `fitted_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the job ran |

**Indexes**: `duplicate_model_fits_pkey`, `idx_duplicate_model_fits_fitted` on `(fitted_at DESC)`

**Relationships**: none

---

## 3. Workflow Domain

### 3.1 Entity: `award_requests`

**Description**: Workflow tracking entity for award approval process. Each award has exactly one request that tracks its journey through the multi-level approval workflow.

**Business Rules**:
- One-to-one relationship with awards (each award has exactly one request)
- Workflow levels: Faculty Secretary → Dean → Rector Secretary → Rector
- Transitions follow the table of ADR-023: a reviewer approves, rejects, returns or escalates at the request's level; an approval below the category's minimum level, or an escalation (any level below the rector), moves the request to the next level not passed over with a fresh deadline and no reviewer; a return gives the award back as a draft without reviewer or deadline; approval and rejection set `completed_at` (4.1.2)
- `deadline` is the end of the current level's review period: set at submission to `submitted_at` moved by the level's working days (Monday to Friday, same Kyiv time of day, so a clock change does not move it; a weekend start counts from Monday 00:00) and reset at every level change and resubmission by the Epic 4 workflow. The faculty levels use the faculty's `organizations.review_working_days` when set (4.2.1), the rector's levels and a faculty without its own value `app.workflow.review-working-days` (default 3); a period change leaves stored deadlines as they are; requests submitted before V024 were back-filled with `submitted_at` + 3 days, and deadlines stored before 2.1.8 (SCRUM-43) keep their calendar-day value
- Expected completion is computed on read, never stored: the deadline plus each level's review period for every level still ahead on the approval path (faculty secretary up to the higher of the category's minimum approval level and the current level); a level past its deadline gets a fresh period from now
- A request past its deadline is marked overdue and explained; it is never escalated or expired automatically (`EXPIRED` stays in the check constraint, unused)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `request_id` | `BIGSERIAL` | NO | Auto | PK | Unique request identifier |
| `award_id` | `BIGINT` | NO | - | FK→awards, UK | Associated award (unique) |
| `submitter_id` | `BIGINT` | NO | - | FK→users | User who submitted first: the owner, or the secretary or dean who submitted the award of a person without an account (2.5.2), who then receives its review notices; kept on later submissions |
| `status` | `VARCHAR(20)` | NO | `'SUBMITTED'` | CK | Current request status |
| `current_reviewer_id` | `BIGINT` | YES | - | FK→users | Reviewer who claimed the request; NULL while nobody holds it (claim, release, hand-over, take-over since 4.1.1) |
| `current_level` | `VARCHAR(30)` | NO | - | CK | Current approval level |
| `submitted_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Submission timestamp |
| `deadline` | `TIMESTAMPTZ` | YES | - | - | End of the current level's review period (set at submission since V024) |
| `overdue_noticed_at` | `TIMESTAMPTZ` | YES | - | CK pair | When the hourly overdue job noticed the passed deadline and e-mailed the next level with a reviewer; cleared with every new deadline (other level, resubmission, return, withdrawal) (V033, 4.2.2) |
| `overdue_noticed_level` | `VARCHAR(30)` | YES | - | CK as `current_level`; CK pair | Level the request waited at when noticed; set and cleared together with `overdue_noticed_at` (`ck_award_requests_noticed_pair`) (V033) |
| `completed_at` | `TIMESTAMPTZ` | YES | - | - | Final decision timestamp |
| `rejection_reason` | `TEXT` | YES | - | - | Reason if rejected |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |
| `version` | `BIGINT` | NO | `0` | - | Optimistic lock version; raised by every claim, release, hand-over and decision; sent back as `requestVersion` (V028) |

**Request Status Values** (`status`):
| Value | Description | Transitions To |
|-------|-------------|----------------|
| `SUBMITTED` | Initial submission, waiting to be claimed | IN_REVIEW (claim), ESCALATED, APPROVED, REJECTED, RETURNED (a decision claims it in the same transaction), WITHDRAWN |
| `IN_REVIEW` | Claimed by `current_reviewer_id` | SUBMITTED or ESCALATED (release), ESCALATED, APPROVED, REJECTED, RETURNED |
| `ESCALATED` | Moved to a higher level by a decision, waiting to be claimed | IN_REVIEW (claim), ESCALATED, APPROVED, REJECTED, RETURNED, WITHDRAWN |
| `APPROVED` | Final approval granted | - |
| `REJECTED` | Final rejection | - |
| `RETURNED` | Returned for corrections | SUBMITTED (resubmission at the returning level) |
| `EXPIRED` | Unused (kept in the check constraint) | - |
| `WITHDRAWN` | Withdrawn by the owner before a claim (V030) | SUBMITTED (resubmission at the start level) |

**Approval Levels** (`current_level`):
| Value | Description | Next Level |
|-------|-------------|------------|
| `FACULTY_SECRETARY` | Initial review | DEAN |
| `DEAN` | Faculty-level approval | RECTOR_SECRETARY |
| `RECTOR_SECRETARY` | Rector's office review | RECTOR |
| `RECTOR` | Final approval authority | - |

**Indexes**:
- `pk_award_requests` - Primary key on `request_id`
- `uk_award_requests_award` - Unique on `award_id`
- `idx_requests_submitter` - B-tree on `submitter_id`
- `idx_requests_reviewer` - B-tree on `current_reviewer_id`
- `idx_requests_status` - B-tree on `status`
- `idx_requests_level` - B-tree on `current_level`
- `idx_requests_deadline` - Partial B-tree on `deadline` where `status IN ('SUBMITTED', 'IN_REVIEW', 'ESCALATED')`
- `idx_requests_reviewer_pending` - Partial B-tree on `(current_reviewer_id, deadline)` where `status IN ('SUBMITTED', 'IN_REVIEW')`
- `idx_requests_active` - Partial B-tree on `(current_reviewer_id, created_at DESC)` where `status IN ('SUBMITTED', 'IN_REVIEW', 'ESCALATED')`
- `idx_requests_status_level` - B-tree on `(status, current_level)` (V012)
- `idx_requests_submitted` - B-tree on `submitted_at DESC` (V012)
- `idx_requests_overdue_unnoticed` - Partial B-tree on `deadline` where `status IN ('SUBMITTED', 'IN_REVIEW', 'ESCALATED') AND overdue_noticed_at IS NULL` (V033, the overdue job)
- `idx_requests_open_level` - Partial B-tree on `(current_level, deadline, request_id)` where `status IN ('SUBMITTED', 'IN_REVIEW', 'ESCALATED')`: the reviewer queue (V028)

**Relationships**:
- BELONGS TO `awards` (1:1) via `award_id`
- BELONGS TO `users` (N:1) via `submitter_id`
- BELONGS TO `users` (N:1) via `current_reviewer_id`
- HAS MANY `review_decisions` (1:N)
- `documents.request_id` exists but is not used; documents belong to the award

---

### 3.2 Entity: `review_decisions`

**Description**: Individual approval/rejection decisions made at each level of the workflow. Provides complete audit trail of the approval process.

**Business Rules**:
- Each decision tied to one request and one reviewer
- Decision types: APPROVED, REJECTED, ESCALATED, RETURNED
- Decisions are immutable once recorded
- Comments required for rejections and returns
- Timestamp records exact decision moment
- Read by the status timeline (`GET /awards/{id}/status`), oldest first with the reviewer's name and, for a delegate, the delegator's, for everybody who may read the award; written by `POST /awards/{id}/decisions` at the level the request stood at (4.1.2)
- A level the request passed over (its only reviewer submitted the award) has no row; the status page shows it as skipped
- Part of the GDPR export (format 1.2, 4.3.4): the award owner gets the decisions on their awards (`review_decisions`, with the reviewer's and delegator's full names), the reviewer the decisions they made and the delegator those made under the lent role (`decisions_made`, award titles, comment, reviewer and delegator by name); no other column of another person leaves the database

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `decision_id` | `BIGSERIAL` | NO | Auto | PK | Unique decision identifier |
| `request_id` | `BIGINT` | NO | - | FK→award_requests | Associated request |
| `reviewer_id` | `BIGINT` | NO | - | FK→users | Decision maker |
| `decision` | `VARCHAR(20)` | NO | - | CK | Decision type |
| `level` | `VARCHAR(30)` | NO | - | CK | Approval level at decision |
| `comments` | `TEXT` | YES | - | - | Reviewer comments |
| `decided_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Decision timestamp |
| `delegator_id` | `BIGINT` | YES | - | FK→users | Holder of the role the reviewer borrowed ("за дорученням"); NULL for a decision under an own role (V028, written from 4.1.2) |

**Decision Types** (`decision`):
| Value | Description | Request Status After |
|-------|-------------|---------------------|
| `APPROVED` | Approved at this level | ESCALATED or APPROVED (final) |
| `REJECTED` | Rejected at this level | REJECTED |
| `ESCALATED` | Escalated one level up by the reviewer (any level below the rector) | ESCALATED |
| `RETURNED` | Returned to submitter for corrections | RETURNED |

**Indexes**:
- `pk_review_decisions` - Primary key on `decision_id`
- `idx_review_decisions_request` - B-tree on `request_id`
- `idx_review_decisions_reviewer` - B-tree on `reviewer_id`
- `idx_review_decisions_decided` - B-tree on `decided_at DESC`
- `idx_review_decisions_delegator` - Partial B-tree on `delegator_id` where not NULL (V028)

**Relationships**:
- BELONGS TO `award_requests` (N:1) via `request_id`
- BELONGS TO `users` (N:1) via `reviewer_id`
- BELONGS TO `users` (N:1) via `delegator_id`

### 3.3 Entity: `review_templates`

**Description**: Ready-made reviewer comments per decision, offered in the decision dialog; the chosen text fills the comment, which the reviewer may still edit (V031, 4.1.4).

**Business Rules**:
- Reference data maintained by migrations; no API writes them
- Read by `GET /reviews/templates?decision=` (`award:approve:level1`): active rows of the decision by `sort_order`, title and body in the caller's language, Ukrainian when the English text is empty
- English title and body are both set or both empty
- The seed holds three templates for `RETURN`, two for `REJECT`, one each for `ESCALATE` and `APPROVE`
- No row-audit trigger: the rows change only through migrations

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `template_id` | `BIGSERIAL` | NO | Auto | PK | Unique template identifier |
| `decision` | `VARCHAR(10)` | NO | - | CK (`APPROVE`, `REJECT`, `RETURN`, `ESCALATE`) | Decision the template is offered for |
| `title_uk` | `VARCHAR(120)` | NO | - | - | Name in the list, Ukrainian |
| `title_en` | `VARCHAR(120)` | YES | - | CK (set with `body_en`) | Name in the list, English |
| `body_uk` | `VARCHAR(2000)` | NO | - | - | Comment text, Ukrainian |
| `body_en` | `VARCHAR(2000)` | YES | - | CK (set with `title_en`) | Comment text, English |
| `sort_order` | `INTEGER` | NO | `0` | - | Position in the list, ascending |
| `active` | `BOOLEAN` | NO | `TRUE` | - | False when no longer offered |
| `created_at` | `TIMESTAMPTZ` | NO | `now()` | - | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `now()` | - | Last change (trigger `trg_review_templates_updated_at`) |

**Indexes**:
- `pk_review_templates` - Primary key on `template_id`
- `idx_review_templates_decision` - Partial B-tree on `(decision, sort_order)` where `active`

---

## 4. Compliance Domain

### 4.1 Entity: `audit_logs`

**Description**: Comprehensive audit trail for all significant system actions. Required for GDPR compliance and security monitoring.

**Business Rules**:
- All data modifications logged automatically via triggers
- Trigger rows carry the signed-in caller in `user_id` and the request's `correlation_id`: the transaction manager sets `app.current_user_id` and `app.correlation_id` with `set_config(…, true)` when a read-write transaction of a request with an access token begins (Feature 2.2, D-3); changes without a signed-in caller (migrations, seeds, jobs, sign-in and registration) keep `user_id` empty, as do rows written before 2.2.1
- Trigger rows take `entity_id` from the changed record's own key for `INSERT`, `UPDATE` and, since V023, `DELETE` (V013 used `user_id` of the deleted row, so older `DELETE` rows of `awards` point at the owner and of `user_roles` at the user)
- Logs are append-only (V043, ADR-024): `trg_audit_logs_guard` (`fn_audit_logs_guard`, `BEFORE UPDATE OR DELETE … FOR EACH ROW`, inherited by every partition) raises on every `DELETE` and on every `UPDATE` unless the transaction-local setting `app.audit_redaction` is `on` and only `old_values`, `new_values`, `ip_address` and `user_agent` change; the rules `audit_logs_no_update` and `audit_logs_no_delete` of V009 are gone
- Only `fn_redact_audit_subject(p_user_id, p_names, p_entities)` sets the flag (`SECURITY DEFINER`, called last in an erasure, 6.1.5): the person's own rows lose `ip_address` and `user_agent`; rows about the person (`users`, `USER`, `AUTHENTICATION`, `AUTHORIZATION`, `GDPR` with `entity_id` the person, and trigger rows of `consent_records`, `notification_preferences`, `notifications`, `user_roles`, `role_delegations`, `one_time_tokens`, `legal_holds`, `erasure_requests` whose snapshot `user_id`, `delegator_id` or `delegate_id` is the person) get `"[erased]"` for the personal keys listed in `fn_redact_audit_values`; rows of the awards, requests and documents deleted at the erasure, and decisions on those requests, become `{"erased": true}`; the person's names in the listed notifications of others become `Erased #<id>` (`fn_jsonb_replace_strings`); one `AUDIT_REDACTED` row records the counts
- Retention period: 7 years after the end of the month (`app.retention.audit-logs`, default `P7Y`), applied by whole partitions (6.2.3): the `audit-logs` policy calls `fn_drop_expired_audit_partitions(p_before, p_held)` (`SECURITY DEFINER`, `EXECUTE` revoked from `PUBLIC`), which detaches and drops every monthly partition whose upper bound is at or before `p_before`, except one holding a row by a held person (`user_id`) or about one (the person keys of `fn_redact_audit_subject`); the default partition is never dropped, single rows never deleted; it writes `AUDIT_PARTITIONS_DROPPED` and returns `dropped` and `held` partition names
- Partition by month for performance
- Stores both old and new values for change tracking

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `log_id` | `BIGSERIAL` | NO | Auto | PK | Unique log identifier |
| `user_id` | `BIGINT` | YES | - | FK→users | User who performed action (NULL for system) |
| `action_type` | `VARCHAR(50)` | NO | - | - | Type of action performed |
| `entity_type` | `VARCHAR(50)` | NO | - | - | Entity/table affected |
| `entity_id` | `BIGINT` | YES | - | - | ID of affected record |
| `old_values` | `JSONB` | YES | - | - | Previous values (for UPDATE/DELETE) |
| `new_values` | `JSONB` | YES | - | - | New values (for INSERT/UPDATE) |
| `changed_fields` | `TEXT[]` | YES | - | - | List of changed column names |
| `ip_address` | `INET` | YES | - | - | Client IP address (GDPR: Technical ID) |
| `user_agent` | `VARCHAR(500)` | YES | - | - | Client user agent |
| `correlation_id` | `UUID` | YES | - | - | Request correlation for tracing |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Log entry timestamp |

**Action Types** (common values):
- `INSERT`, `UPDATE`, `DELETE` - row changes written by the audit triggers (`entity_type` = table name); since V022 the snapshots of `users` rows leave out `password_hash` (rows written earlier keep it), and since V056 those of `documents` rows leave out `parsed_metadata` (the recognised text)
- `PROFILE_UPDATED`, `EMAIL_CHANGE_REQUESTED`, `EMAIL_CHANGED` - the user's own account changes written by the application (`entity_type` = `USER`, `entity_id` = the user); a name change stores the old and new values of the changed fields only in `old_values`/`new_values` with their names in `changed_fields`; the address events carry the requested address, or the old and new address
- `LOGIN_SUCCESS`, `LOGIN_FAILED`, `ACCOUNT_LOCKED`, `LOGOUT`, `EMAIL_VERIFIED`, `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET` - authentication events written by the application (`entity_type` = `AUTHENTICATION`, `entity_id` = user id, facts such as the failure reason in `new_values`)
- `REGISTRATION_REPLACED`, `ACCOUNT_CLAIMED` - a registration took over an abandoned `PENDING` row, or the row of a person added without an account (`new_values` = `organizationId`, plus `claim: true` for a claim), and the verification of a claimed account (`new_values` = `awards`, the awards waiting for the person); `entity_type` = `AUTHENTICATION`, `entity_id` = the account
- `ACCOUNT_LINKED` - a faculty secretary or dean joined a person without an account to a registered account: the person's awards moved to the account and the person row was scrubbed (`entity_type` = `USER`, `entity_id` = the person, `user_id` = the caller; `new_values` = `accountId`, `movedAwards`)
- `AWARD_IMPORTED` - a faculty secretary or dean imported a spreadsheet row as an approved award (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the caller; `new_values` = `file`, the file name without a path, and `row`, its row number); the people the import adds are `PERSON_ADDED` rows with `source` = `import`
- `ACCESS_DENIED`, `ROLE_ASSIGNED`, `ROLE_REVOKED` - authorization events written by the application (`entity_type` = `AUTHORIZATION`, `entity_id` = the user concerned; `new_values` carries the missing requirement for a refusal, or the actor, role, organization and validity for a role change)
- `DELEGATION_CREATED`, `DELEGATION_REVOKED` - approval authority lent and taken back (`entity_type` = `AUTHORIZATION`, `entity_id` = the delegate; `new_values` carries the actor, both parties, role, organization and period)
- `PASSWORD_CHANGE` - Security
- `CONSENT_GRANTED`, `CONSENT_WITHDRAWN` - Privacy
- `LEGAL_HOLD_PLACED`, `LEGAL_HOLD_LIFTED` - the GDPR officer placed or lifted a legal hold (`entity_type` = `GDPR`, `entity_id` = the account, `user_id` = the officer; `new_values` = `holdId` and `reasonLength`, never the text)
- `DATA_EXPORT` - the person downloaded their own data (`entity_type` = `GDPR`, `entity_id` = the user; `new_values` carries the entry count of each list section of the file)
- `AUDIT_EXPORT` - an `audit:read` holder downloaded the audit trail of an award as CSV (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the auditor; `new_values` = `rows` written and `truncated` when older rows beyond 10 000 were left out)
- `UNIT_REMINDED` - a faculty secretary or dean (own or delegated role) sent «Нагадати завідувачу» to a colleague of a department with no counted award this year (`entity_type` = `organizations`, `entity_id` = the department, `user_id` = the sender; `new_values` = `recipientId`, `year`). Written in the reminder's transaction under the department's advisory lock; the newest row within `app.reminders.unit-interval` refuses the next reminder with 409 `recently-reminded` and is the department's `lastReminderAt` (9.4.5)
- `OCR_THRESHOLD_COMPUTED` - the calibration job chose a document check threshold other than the previous one, or the first one (`entity_type` = `ocr_risk_thresholds`, `entity_id` = the computation, `user_id` null; `new_values` = `from` (absent on the first run), `to`, `guarantee`, `epsilon`, `source`, `units`, `errors`; a change of guarantee alone also counts, 9.7.21, and so does a change of epsilon alone, 9.7.23). Written in the job's transaction under its advisory lock (3.4.5)
- `ANALYTICS_EXPORTED` - a dean, faculty secretary or rector exported the analytics of a faculty or department (`entity_type` = `ANALYTICS`, `entity_id` = the unit, `user_id` = the exporter; `new_values` = `format` (`csv`, `xlsx`, `pdf`), the period `from` and `to`, the compared years `compareFrom` and `compareTo` (9.2.25), `language` and `peopleNamed`, the number of people named in the file); not written for a refused request (5.2.3). The rector or the rector's secretary exporting the board report writes the same row with `entity_id` = the university, `format` = `board-pdf` and `peopleNamed` = 0 (5.3.3). A person exporting their own approved awards for a CV writes it with `entity_id` = `user_id` = the person and `new_values` = `format` (`cv-pdf`, `cv-text`), `language` and `count`, never award content (9.4.4)
- `DOCUMENT_DOWNLOAD` - a reader of the award downloaded a document (`entity_type` = `documents`, `entity_id` = the document, `user_id` = the reader; `new_values` = `awardId`, and `via: colleague` when a colleague opened a document shown on a shared award, 4.3.8); uploads and deletions are the trigger's `INSERT` and `DELETE` rows with the caller as actor (Feature 3.1)
- `DOCUMENT_SHARING_CHANGED` - a document was shown to or hidden from colleagues (`entity_type` = `documents`, `entity_id` = the document, `user_id` = the award owner; `new_values` = `awardId`, `from`, `to` as booleans); written for an effective change by the owner and for each flag cleared when the award returns to `PRIVATE`; the record of the owner's consent (4.3.8)
- `DOCUMENT_REJECTED` - the malware scanner refused an upload (`entity_type` = `documents`, `entity_id` null since nothing was stored, `user_id` = the uploader; `new_values` = `awardId` and the `signature` ClamAV found; never the file name) (Feature 3.1.3)
- `AWARD_SUBMITTED`, `AWARD_WITHDRAWN` - the owner submitted a draft or took an unclaimed request back to a draft (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the owner; `new_values` carries `requestId` and `level`, `from` the status left on a withdrawal, `recipientOrganizationId` for a unit award on submission)
- `REVIEW_CLAIMED`, `REVIEW_TAKEN_OVER`, `REVIEW_RELEASED`, `REVIEW_HANDED_OVER` - the claim of a request changed (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the acting reviewer; `new_values` carries `requestId`, `level`, `previousReviewerId` on a take-over, `reviewerId` and `delegated` on a hand-over, `delegatorId` under a delegation)
- `REVIEW_DECISION` - one decision on a request (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the reviewer; `new_values` = `level`, `decision`, `requestStatus`, `newLevel`, and `delegatorId` under a delegation)
- `REVIEW_BATCH` - a reviewer applied one decision to several awards with `POST /reviews/decisions` (`entity_type` = `awards`, `entity_id` null, `user_id` = the reviewer; `new_values` = `decision`, `items`, `done`, `failed`); every decided item also has its own `REVIEW_DECISION` row (4.1.4)
- `REVIEW_PERIOD_CHANGED` - a dean (own role or a delegation) or a system administrator changed a faculty's review period with `PUT /organizations/{id}/review-period` (`entity_type` = `organizations`, `entity_id` = the faculty, `user_id` = the caller; `old_values`/`new_values` = `workingDays` (own value, null for the default) and `effectiveWorkingDays`; `new_values.delegatorId` under a delegation); an unchanged value writes no row (4.2.1)
- `REVIEW_OVERDUE_NOTICED` - the hourly overdue job marked an open request past its deadline (`entity_type` = `awards`, `entity_id` = the award, `user_id` NULL; `new_values` = `requestId`, `level`, `deadline`, `recipients` = user ids e-mailed, empty at the rector or without a reviewer above); once per level (4.2.2)
- `AWARD_CORRECTED` - a reviewer corrected the fields of a pending award (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the reviewer; `new_values` = `requestId`, `level`, `changes` = list of `field`, `from`, `to`, `reason`, `delegatorId` under a delegation); preceded by `REVIEW_CLAIMED` when the correction claimed the request (4.2, story 2.4.1)
- `AWARD_VISIBILITY_CHANGED` - the owner changed who sees an approved personal award (`entity_type` = `awards`, `entity_id` = the award, `user_id` = the owner; `new_values` = `from`, `to`); written only for an effective change and the record of the owner's consent to show the award (4.3.1)
- `ERASURE_POSTPONED` - a due erasure waits (`entity_type` = `GDPR`, `entity_id` = the account; `new_values` = `requestId`, `reason` `legal-hold` or `last-administrator`, `origin` `request` or `retention` (6.2.3)); once per request (6.1.5)
- `ERASURE_COMPLETED` - the account was erased (`entity_type` = `GDPR`, `entity_id` = the account; `new_values` = `requestId`, `origin` (6.2.3) and the counts each erasure contributor reported) (6.1.5)
- `RETENTION_RUN_COMPLETED` - a retention run ended (`entity_type` = `RETENTION`, `entity_id` = the run, no `user_id`; `new_values` = `status` and per policy `policy`, `affected`, `held`, `failed`) (6.2.1)
- `AUDIT_PARTITIONS_DROPPED` - written by `fn_drop_expired_audit_partitions` when it dropped at least one partition (`entity_type` = `RETENTION`, no `user_id` or `entity_id`; `new_values` = `dropped` and `held` partition names) (6.2.3)
- `AUDIT_REDACTED` - written by `fn_redact_audit_subject` after an erasure (`entity_type` = `GDPR`, `entity_id` = the account; `new_values` = `context`, `values`, `erasedRecords`, `names` row counts) (6.1.5)
- `DATA_DELETE` - reserved and unused; erasure is written as `ERASURE_COMPLETED`
- `APPROVAL`, `REJECTION` - reserved and unused; decisions are written as `REVIEW_DECISION`

**Indexes**:
- `pk_audit_logs` - Primary key on `(log_id, created_at)` (partitioned)
- `idx_audit_logs_user` - B-tree on `user_id`
- `idx_audit_logs_entity` - B-tree on `(entity_type, entity_id)`
- `idx_audit_logs_timestamp` - B-tree on `created_at DESC`
- `idx_audit_logs_action` - B-tree on `action_type`

**Partitioning**:
- Partitioned by `RANGE (created_at)`
- Monthly partitions for efficient retention management: `audit_logs_2026_01` … `audit_logs_2027_12` exist (V009, V016) plus `audit_logs_default`; `fn_create_audit_partition(p_month DATE)` creates the partition of a month and returns whether it was created; the `audit-partitions` retention policy calls it nightly for the current month and `app.retention.audit-partitions-ahead` (default 3) months ahead (6.2.1); the form without an argument creates next month's

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`

---

### 4.2 Entity: `consent_records`

**Description**: Append-only history of privacy notice acknowledgements and of the optional `ANALYTICS` consent (V040, 6.1.1). The newest row per user and type is the current state.

**Business Rules**:
- Rows are only appended: `trg_consent_records_guard` (`fn_consent_records_guard`) raises on `DELETE` and on any `UPDATE` other than setting `ip_address` and `user_agent` to NULL (kept for erasure); the one exception is the retention purge below
- Retention (`app.retention.consent-records`, default `P7Y`, 6.2.3): the `consent-records` policy calls `fn_purge_consent_records(p_before, p_held)` (`SECURITY DEFINER`, `EXECUTE` revoked from `PUBLIC`), which sets `app.consent_retention` for the transaction, deletes the rows `fn_consent_purge_candidates(p_before)` lists except those of held persons, and resets the flag. Candidates are every `ANALYTICS` row of a person whose latest `ANALYTICS` row is a withdrawal written before `p_before` (the whole chain goes, so no grant remains without its withdrawal), and every row of an account whose erasure completed before `p_before`; `DATA_PROCESSING` rows of living accounts stay as proof
- Registration writes a `DATA_PROCESSING` row for the notice version the person acknowledged, in the same transaction as the account; a later notice version asks for a new acknowledgement (another `DATA_PROCESSING` row)
- An acknowledgement of the version already acknowledged, or an `ANALYTICS` choice equal to the current state, appends nothing; changes of one person are serialised by a row lock on `users`
- A withdrawal is a row with `is_granted` false and `withdrawn_at`; `granted_at` is set on grants only
- Processing itself rests on the public task, Art. 6(1)(e) (PRIVACY_BY_DESIGN §4.2): `DATA_PROCESSING` records that the notice was read, not a consent that could be withdrawn
- Audited as `PRIVACY_NOTICE_ACKNOWLEDGED`, `CONSENT_GRANTED`, `CONSENT_WITHDRAWN` (entity type `GDPR`)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `consent_id` | `BIGSERIAL` | NO | Auto | PK | Unique consent record identifier |
| `user_id` | `BIGINT` | NO | - | FK→users (RESTRICT) | The person |
| `consent_type` | `VARCHAR(50)` | NO | - | CK | `DATA_PROCESSING` or `ANALYTICS` |
| `consent_version` | `VARCHAR(20)` | NO | - | - | Privacy notice version in force when the row was written (`app.privacy.notice-version`) |
| `is_granted` | `BOOLEAN` | NO | - | - | Granted (true) or withdrawn (false) |
| `granted_at` | `TIMESTAMPTZ` | YES | - | CK | When granted; set on grants |
| `withdrawn_at` | `TIMESTAMPTZ` | YES | - | CK | When withdrawn; set on withdrawals only |
| `ip_address` | `INET` | YES | - | - | Client address of the request; never shown in the overview |
| `user_agent` | `VARCHAR(500)` | YES | - | - | Client user agent of the request |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp; orders the history |

**Consent Types** (`consent_type`, `ck_consent_records_type`):
| Value | Description | Required |
|-------|-------------|----------|
| `DATA_PROCESSING` | Acknowledgement of a privacy notice version (registration, or the acknowledgement page after a new version) | Yes |
| `ANALYTICS` | Naming the person in rankings and comparisons of unit reports; without it the person is counted only in totals (Epic 5) | No |

The types `PUBLIC_VISIBILITY`, `EMAIL_NOTIFICATIONS` and `SMS_NOTIFICATIONS` were removed by V040: visibility is chosen per award (`awards.visibility`, 4.3.1) and e-mail per notification type (`notification_preferences`, 1.3.2).

**Indexes**:
- `pk_consent_records` - Primary key on `consent_id`
- `idx_consent_records_user` - B-tree on `user_id`
- `idx_consent_records_user_type` - Composite on `(user_id, consent_type)`
- `idx_consent_records_active` - Partial for active consents

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`

---

### 4.3 Entity: `legal_holds`

**Description**: Legal holds the GDPR officer places on accounts (V041, 6.1.3). An active hold (`lifted_at` null) blocks the erasure of the account (6.1.5); a lifted hold stays as history.

**Business Rules**:
- At most one active hold per account (`uk_legal_holds_active`); placing a second gives 409 `legal-hold-active`, placing one on a `DELETED` account 409 `account-erased`
- `reason` and `lift_reason` are 10 to 500 characters after trimming; a lift sets `lifted_by`, `lifted_at` and `lift_reason` together (`ck_legal_holds_lifted`) and cannot be undone
- Changes of one account's holds are serialised by a row lock on `users`
- Audited as `LEGAL_HOLD_PLACED`, `LEGAL_HOLD_LIFTED` (entity type `GDPR`, `user_id` the officer, `entity_id` the account, `reasonLength` without the text); `trg_legal_holds_audit` writes the row changes with `reason` and `lift_reason` left out of the snapshots
- The person's export (format 1.5 and later) lists `placed_at` and `lifted_at` only

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `hold_id` | `BIGSERIAL` | NO | Auto | PK | Unique hold identifier |
| `user_id` | `BIGINT` | NO | - | FK→users (RESTRICT) | The account under hold |
| `reason` | `VARCHAR(500)` | NO | - | - | Why the hold was placed |
| `placed_by` | `BIGINT` | NO | - | FK→users (RESTRICT) | The GDPR officer who placed it |
| `placed_at` | `TIMESTAMPTZ` | NO | `now()` | - | When it was placed |
| `lifted_by` | `BIGINT` | YES | - | FK→users (RESTRICT), CK | The GDPR officer who lifted it |
| `lifted_at` | `TIMESTAMPTZ` | YES | - | CK | When it was lifted; null while active |
| `lift_reason` | `VARCHAR(500)` | YES | - | CK | Why it was lifted |

**Indexes**:
- `legal_holds_pkey` - Primary key on `hold_id`
- `uk_legal_holds_active` - Unique partial on `user_id` where `lifted_at IS NULL`
- `idx_legal_holds_user` - Composite on `(user_id, placed_at DESC)`

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`, `placed_by`, `lifted_by`

### 4.4 Entity: `erasure_requests`

**Description**: Requests of people to erase their account after a grace period (V042, 6.1.4). A request stays `PENDING` until the person cancels it or the erasure job completes it (6.1.5).

**Business Rules**:
- At most one pending request per account (`uk_erasure_requests_pending`); a second request gives 409 `erasure-pending`
- `scheduled_for` = `requested_at` + `app.erasure.grace-period` (default 30 days); a `RETENTION` request is due at once (`requested_at` = `scheduled_for`)
- `RETENTION` requests (6.2.3) are filed by the `pending-accounts` policy (`PENDING` accounts created before `app.retention.pending-accounts`, default `P30D`, without an `EMAIL_VERIFICATION` token created since) and the `former-staff` policy (`RETIRED` or `MEMORIAL` accounts with `status_changed_at` before `app.retention.former-staff`, default `P7Y`), for accounts without a pending request and without an active legal hold. The erasure run sends no mail for them (no request, reminder, postponement or completion mail) and, under the row locks, cancels one whose account no longer meets the condition (audited `ERASURE_CANCELLED` with `origin` `retention`, `reason` `no-longer-applies`)
- A request needs the current password and is refused under an active legal hold (409 `legal-hold`) and for the only active `SYSTEM_ADMIN` (409 `last-administrator`)
- `cancelled_at` is set exactly when `CANCELLED`, `completed_at` exactly when `COMPLETED` (`ck_erasure_requests_dates`)
- The nightly job mails one reminder `app.erasure.warning-before` (default 7 days) before `scheduled_for` and sets `warning_sent_at`; a request made with less time left gets none
- Requests and cancellations of one account are serialised by a row lock on `users`
- At the first nightly run after `scheduled_for` the job locks the request (`FOR UPDATE SKIP LOCKED`, erasures serialized by a transaction advisory lock) and erases the account in one transaction, then sets `COMPLETED`; a failure leaves it `PENDING` for the next run (6.1.5)
- Audited as `ERASURE_REQUESTED` (`requestId`, `scheduledFor`), `ERASURE_CANCELLED` (`requestId`), `ERASURE_POSTPONED`, `ERASURE_COMPLETED`, entity type `GDPR`, `entity_id` the account; `trg_erasure_requests_audit` writes the row changes keyed by `request_id`
- The person's export (format 1.6) lists every request without `completed_at`

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `request_id` | `BIGSERIAL` | NO | Auto | PK | Unique request identifier |
| `user_id` | `BIGINT` | NO | - | FK→users (RESTRICT) | The account to erase |
| `status` | `VARCHAR(20)` | NO | `'PENDING'` | CK: `PENDING`, `CANCELLED`, `COMPLETED` | Request state |
| `origin` | `VARCHAR(20)` | NO | `'REQUEST'` | CK `ck_erasure_requests_origin`: `REQUEST`, `RETENTION` | Who filed it: the person, or the retention job (V045, 6.2.3) |
| `requested_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the person asked |
| `scheduled_for` | `TIMESTAMPTZ` | NO | - | - | When the account is erased |
| `warning_sent_at` | `TIMESTAMPTZ` | YES | - | - | When the reminder was mailed |
| `postponed_at` | `TIMESTAMPTZ` | YES | - | - | When the erasure was first postponed: an active legal hold, or the only system administrator (6.1.5) |
| `cancelled_at` | `TIMESTAMPTZ` | YES | - | CK | When the person cancelled |
| `completed_at` | `TIMESTAMPTZ` | YES | - | CK | When the account was erased (6.1.5) |

**Indexes**:
- `erasure_requests_pkey` - Primary key on `request_id`
- `uk_erasure_requests_pending` - Unique partial on `user_id` where `status = 'PENDING'`
- `idx_erasure_requests_due` - Partial on `scheduled_for` where `status = 'PENDING'`

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`

---

### 4.5 Entity: `retention_runs`

**Description**: Runs of the nightly retention job with the counts of every policy (V044, 6.2.1). Kept without a period: the rows hold counts and policy keys only.

**Business Rules**:
- The job runs at `app.retention.cron` (default `0 0 4 * * *`, `Europe/Kyiv`) under a session advisory lock (`retention-run`); a start while another run holds it is skipped with a log line and no row
- Before it starts, the run marks rows still `RUNNING` as `INTERRUPTED` with `finished_at`
- Policies run in their order (`notifications` 10, `one-time-tokens` 20, `authorizations` 30, `devices` 40, `pending-accounts` 50, `former-staff` 60, `consent-records` 70, `audit-partitions` 80, `audit-logs` 90), each in transactions of at most `app.retention.batch-size` (default 1000) rows; `results` is saved after each policy, so an interrupted run shows what it finished
- A policy that throws keeps its committed batches, records `failed` and the exception class only (never the message), and the run ends `PARTIAL`; otherwise `COMPLETED`
- `finished_at` is null exactly while `RUNNING` (`ck_retention_runs_finished`)
- Audited as `RETENTION_RUN_COMPLETED` (§4.1); a `PARTIAL` or `INTERRUPTED` run mails the active `GDPR_OFFICER` holders after the commit

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `run_id` | `BIGSERIAL` | NO | Auto | PK | Unique run identifier |
| `started_at` | `TIMESTAMPTZ` | NO | `now()` | - | When the run started |
| `finished_at` | `TIMESTAMPTZ` | YES | - | CK | When it ended or was found interrupted |
| `status` | `VARCHAR(20)` | NO | `'RUNNING'` | CK: `RUNNING`, `COMPLETED`, `PARTIAL`, `INTERRUPTED` | Run state |
| `results` | `JSONB` | NO | `'[]'` | - | Per policy `{policy, affected, held, failed, error}` |

**Indexes**:
- `pk_retention_runs` - Primary key on `run_id`
- `idx_retention_runs_started` - On `started_at DESC`

---

## 5. Notification Domain

### 5.1 Entity: `notifications`

**Description**: In-app notifications written from committed events (V038), one row per recipient, and the delivery log of the mails of the notification types (V039, `channel = 'EMAIL'`). The client renders the sentence from `type` and `payload` in the interface language; no text is stored.

**Business Rules**:
- Written by the `notification` module's listener on the event publication registry, after the business transaction commits and in a transaction of its own (ADR-006 addendum)
- `dedupe_key` makes a repeated delivery of one event a no-op (`INSERT … ON CONFLICT DO NOTHING`)
- No row for a recipient that no longer exists, is `DELETED` or has no address
- `payload` holds only what the sentence needs: never the reviewer's comment or corrected values
- The notification centre reads `IN_APP` rows of the caller only
- Delivery log (7.2.3): before a mail of a notification type is sent, its `EMAIL` row is claimed in one statement (`INSERT … ON CONFLICT (dedupe_key) DO UPDATE … WHERE`): a new row, or a `FAILED` one, or a `SENDING` one older than `app.events.retry-after` (10 minutes) becomes `SENDING` with `sent_at` = now; a `SENT` row or a younger `SENDING` one is left alone and no mail goes out, as for a recipient whose account no longer exists. After the send the row becomes `SENT` with `delivered_at`, or `FAILED` when the mail server refused it (the publication is then retried)
- `ck_notifications_delivery_status`: `IN_APP` rows carry no `delivery_status`, `EMAIL` rows one of `SENDING`, `SENT`, `FAILED`
- Security and privacy mails (sign-in, password, export notice, erasure) are not logged here
- Retention period: `app.retention.notifications` (default 365 days) from `sent_at`, written into `expires_at` when the row is created, so a changed period applies to new rows only; the `notifications` retention policy deletes rows whose `expires_at` has passed (6.2.1); the account's deletion removes its rows (`ON DELETE CASCADE`)

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `notification_id` | `BIGSERIAL` | NO | Auto | PK | Unique notification identifier |
| `user_id` | `BIGINT` | NO | - | FK→users | Recipient user |
| `type` | `VARCHAR(50)` | NO | - | CK | Notification type |
| `payload` | `JSONB` | NO | `'{}'` | - | Values of the sentence, by type (below) |
| `dedupe_key` | `VARCHAR(64)` | NO | - | UK | SHA-256 hex of type, channel, recipient, reference and event time |
| `is_read` | `BOOLEAN` | NO | `FALSE` | CK | Read status |
| `channel` | `VARCHAR(20)` | NO | `'IN_APP'` | CK | Delivery channel |
| `reference_type` | `VARCHAR(50)` | YES | - | - | `AWARD` for award types, null otherwise |
| `reference_id` | `BIGINT` | YES | - | - | The award, null otherwise |
| `sent_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | When the in-app row was written, or when the mail was last claimed for sending |
| `read_at` | `TIMESTAMPTZ` | YES | - | CK | When marked as read; set with `is_read` |
| `expires_at` | `TIMESTAMPTZ` | YES | - | - | `sent_at` + `app.retention.notifications` (default 365 days) |
| `delivery_status` | `VARCHAR(20)` | YES | - | CK | `EMAIL` rows: `SENDING`, `SENT`, `FAILED`; null for `IN_APP` (V039) |
| `delivered_at` | `TIMESTAMPTZ` | YES | - | - | `EMAIL` rows: when the mail server accepted the mail; null otherwise (V039) |

**Notification Types** (`type`, also `notification_preferences.event_type`) and **payload**:

| Value | Trigger Event | Payload |
|-------|---------------|---------|
| `AWARD_APPROVED`, `AWARD_REJECTED`, `AWARD_RETURNED`, `AWARD_ESCALATED` | `AwardDecided` (by outcome) | `title`, `titleUk`, `reviewer`, `level` |
| `AWARD_CORRECTED` | `AwardCorrected` | `title`, `titleUk`, `reviewer`, `fields` (names only) |
| `REVIEW_OVERDUE` | `OverdueNoticed` | `count`, `oldestDeadline` |
| `REVIEW_TAKEN_OVER` | `ReviewTakenOver` | `title`, `titleUk`, `reviewer` |
| `ROLE_ASSIGNED`, `ROLE_REVOKED` | `RoleAssigned`, `RoleRevoked` | `role`, `organization`, `organizationUk`, `validTo` |
| `DELEGATION_CREATED`, `DELEGATION_REVOKED` | `DelegationCreated`, `DelegationRevoked` (one row per recipient) | `role`, `organization`, `organizationUk`, `otherParty`, `validTo` |
| `AWARDS_REMINDER` | `UnitReminderRequested` (V053, 9.4.5) | `unitId`, `unit`, `unitUk`, `year`, `sender` |

**Notification Channels** (`channel`):
| Value | Description |
|-------|-------------|
| `IN_APP` | In-application notification (written since 7.2.1) |
| `EMAIL` | Delivery log of the mails of the notification types (written since 7.2.3) |
| `SMS` | Allowed by `ck_notifications_channel`, refused by `ck_notifications_delivery_status` since V039 |
| `PUSH` | Allowed by `ck_notifications_channel`, refused by `ck_notifications_delivery_status` since V039 |

**Indexes**:
- `pk_notifications` - Primary key on `notification_id`
- `uk_notifications_dedupe_key` - Unique on `dedupe_key`
- `idx_notifications_user_channel_sent` - Composite on `(user_id, channel, sent_at DESC)` (notification centre list)
- `idx_notifications_user` - B-tree on `user_id`
- `idx_notifications_user_unread` - Partial on `(user_id, sent_at DESC)` for unread notifications
- `idx_notifications_sent` - B-tree on `sent_at DESC`
- `idx_notifications_reference` - Composite on `(reference_type, reference_id)`
- `idx_notifications_expires` - Partial on `expires_at`

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`, `ON DELETE CASCADE`

---

### 5.2 Entity: `notification_preferences`

**Description**: A person's e-mail and in-app choice per notification type; the one store of notification
preferences (the consent type `EMAIL_NOTIFICATIONS` was removed by V040).

**Business Rules**:
- No rows are created at registration: a type without a row is on for both channels
- `PUT /api/v1/users/me/notification-preferences` upserts the listed types; unlisted types keep their state
- Every type keeps at least one channel (`both-off` is refused)
- The mail and in-app listeners read the row when they send, so a change applies to the next notification
- An effective change writes one `NOTIFICATION_PREFERENCES_CHANGED` audit row with the old and new channels of the
  changed types
- Security and privacy mails (sign-in, password, e-mail change, erasure, export) have no preference
- `sms_enabled` and `push_enabled` are not used and stay `FALSE`

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `preference_id` | `BIGSERIAL` | NO | Auto | PK | Unique preference identifier |
| `user_id` | `BIGINT` | NO | - | FK→users | User owning preference |
| `event_type` | `VARCHAR(50)` | NO | - | CK | Notification event type |
| `email_enabled` | `BOOLEAN` | NO | `TRUE` | - | Email channel enabled |
| `sms_enabled` | `BOOLEAN` | NO | `FALSE` | - | Not used |
| `in_app_enabled` | `BOOLEAN` | NO | `TRUE` | - | In-app channel enabled |
| `push_enabled` | `BOOLEAN` | NO | `FALSE` | - | Not used |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Record creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` | - | Last modification timestamp |

**Indexes**:
- `pk_notification_preferences` - Primary key on `preference_id`
- `uk_notification_preferences_user_event` - Unique on `(user_id, event_type)`
- `idx_notification_preferences_user` - B-tree on `user_id`

**Relationships**:
- BELONGS TO `users` (N:1) via `user_id`

---

### 5.3 Entity: `event_publication`

**Description**: Spring Modulith event publication registry (V036, schema of `spring-modulith-events-jdbc` 1.4).
One row per after-commit listener of a committed application event; the row is deleted when the listener
completes (ADR-006, Addendum 2026-10-09).

**Business Rules**:
- Written in the publishing transaction; a rollback leaves no row
- Deleted when the listener returns normally (`completion-mode: delete`), so `completion_date` stays `NULL`
- An incomplete row is retried by `PublicationRetry` from 10 minutes to 24 hours after `publication_date`; older
  rows are reported, not retried
- Events carrying a one-time link are transient and never written here

**Personal data**: `serialized_event` holds the recipient's email address and first name, and, depending on the
event, award titles, reviewer and actor names, a decision comment, or the IP address and browser of a data export.
Legal basis is that of the change that caused the mail.

**Retention**: deleted on completion; an incomplete row is kept at most 30 days for inspection, then deleted by
`PublicationRetry` (`app.events.keep-failed`).

| **Column** | **Data Type** | **Nullable** | **Default** | **Constraints** | **Description** |
|------------|---------------|--------------|-------------|-----------------|-----------------|
| `id` | `UUID` | NO | - | PK | Publication identifier, assigned by the registry |
| `listener_id` | `TEXT` | NO | - | - | Listener method signature (class, method, parameter type) |
| `event_type` | `TEXT` | NO | - | - | Fully qualified class name of the event |
| `serialized_event` | `TEXT` | NO | - | - | The event as JSON |
| `publication_date` | `TIMESTAMPTZ` | NO | - | - | Time the event was published inside the business transaction |
| `completion_date` | `TIMESTAMPTZ` | YES | `NULL` | - | Not used: completed rows are deleted |

**Indexes**:
- `pk_event_publication` - Primary key on `id`
- `event_publication_serialized_event_hash_idx` - Hash on `serialized_event` (registry lookups by event)
- `event_publication_by_completion_date_idx` - B-tree on `completion_date` (incomplete rows)

**Relationships**:
- None (no foreign keys; recipients are stored as addresses inside the event)

---

## 6. Entity Relationship Summary

### 6.1 Relationship Matrix

| **Entity** | **Relationships** |
|------------|-------------------|
| `users` | → organizations (N:1), ← user_roles (1:N), ← one_time_tokens (1:N), ← user_devices (1:N), ← awards (1:N), ← audit_logs (1:N), ← consent_records (1:N), ← legal_holds (1:N), ← erasure_requests (1:N), ← notifications (1:N), ← notification_preferences (1:N), ← ocr_alias_votes (1:N), ← ocr_field_reviews (1:N, reviewer) |
| `user_roles` | → users (N:1), → organizations (N:1) |
| `organizations` | → organizations (N:1, self), ← organizations (1:N), ← users (1:N), ← user_roles (1:N), ← awards (1:N), ← awards (1:N, as recipient) |
| `one_time_tokens` | → users (N:1) |
| `user_devices` | → users (N:1) |
| `awards` | → users (N:1), → award_categories (N:1), → organizations (N:1), → organizations (N:1, recipient unit, optional), ← documents (1:N), ← award_versions (1:N), ← award_requests (1:1) |
| `award_versions` | → awards (N:1), → users (N:1, actor) |
| `award_categories` | → award_categories (N:1, self), ← award_categories (1:N), ← awards (1:N) |
| `documents` | → awards (N:1), → award_requests (N:1), → users (N:1), ← ocr_field_reviews (1:N) |
| `award_requests` | → awards (1:1), → users (N:1, submitter), → users (N:1, reviewer), ← review_decisions (1:N), ← documents (1:N) |
| `review_decisions` | → award_requests (N:1), → users (N:1), → users (N:1, delegator, optional) |
| `role_delegations` | → users (N:1, delegator), → users (N:1, delegate), → organizations (N:1) |
| `dashboard_preferences` | → users (1:1) |
| `ocr_alias_votes` | → users (N:1) |
| `ocr_field_reviews` | → documents (N:1), → users (N:1, reviewer, optional) |
| `review_templates` | none (reference data) |
| `audit_logs` | → users (N:1) |
| `consent_records` | → users (N:1) |
| `legal_holds` | → users (N:1, held account and officers) |
| `erasure_requests` | → users (N:1) |
| `retention_runs` | none (run log) |
| `notifications` | → users (N:1) |
| `notification_preferences` | → users (N:1) |
| `event_publication` | none (event registry) |

### 6.2 Cardinality Summary

| **Relationship** | **Cardinality** | **Notes** |
|------------------|-----------------|-----------|
| User → Organization | N:1 | Required |
| User → Awards | 1:N | Employee's awards |
| Award → Versions | 1:N | One per saved state, deleted with the award |
| Award → Request | 1:1 | Unique request per award |
| Request → Decisions | 1:N | Multiple decisions per level |
| Award → Documents | 1:N | Supporting documents |
| Organization → Organization | N:1 (self) | Hierarchy |

---

## Appendix A: Data Type Quick Reference

| **Business Concept** | **PostgreSQL Type** | **Java Type** |
|---------------------|--------------------:|---------------|
| Primary Key | `BIGSERIAL` | `Long` |
| Foreign Key | `BIGINT` | `Long` |
| Short String | `VARCHAR(n)` | `String` |
| Long Text | `TEXT` | `String` |
| Email | `VARCHAR(255)` | `String` |
| Status/Enum | `VARCHAR(30)` | `Enum` |
| Boolean | `BOOLEAN` | `Boolean` |
| Date | `DATE` | `LocalDate` |
| Timestamp | `TIMESTAMPTZ` | `Instant` |
| Money | `NUMERIC(19,4)` | `BigDecimal` |
| JSON Data | `JSONB` | `JsonNode` |
| IP Address | `INET` | `String` |
| File Size | `BIGINT` | `Long` |
| Score (0-100) | `INTEGER` | `Integer` |
| Confidence (0-1) | `NUMERIC(5,4)` | `BigDecimal` |

---

## Appendix B: Validation Rules Summary

| **Entity** | **Field** | **Validation Rule** |
|------------|-----------|---------------------|
| `users` | `email_address` | Valid email format, max 255 chars |
| `users` | `first_name` | Required, max 100 chars |
| `users` | `last_name` | Required, max 100 chars |
| `users` | `password_hash` | BCrypt format |
| `awards` | `title`, `title_uk` | At least one of them, max 500 chars each |
| `awards` | `description`, `description_uk` | Max 4000 chars |
| `awards` | `awarding_organization` | Max 255 chars; required outside `DRAFT` |
| `awards` | `external_url` | `http` or `https` only, max 2048 chars |
| `awards` | `category_id` | Active category when chosen or submitted; a draft keeps a category deactivated after it was chosen |
| `awards` | `award_date` | Not after today in Europe/Kyiv and not more than 50 years back (exactly 50 accepted); required outside `DRAFT` |
| `awards` | `impact_score` | Range 0-100 |
| `documents` | `file_size` | Max 10,485,760 bytes (10MB) |
| `documents` | `file_type` | One of: PDF, JPG, JPEG, PNG, WEBP |
| `documents` | `document_type` | One of: CERTIFICATE, DIPLOMA, SUPPORTING_DOCUMENT, PHOTO (`ck_documents_document_type`, V025) |
| `documents` | `award_id`, `checksum_sha256` | Unique together (`uq_documents_award_checksum`, V025) |
| `documents` | `confidence_score` | Range 0.0000-1.0000 |
| `documents` | `processing_status` | One of: PENDING, PROCESSING, COMPLETED, MANUAL_REVIEW, FAILED, SKIPPED, VERIFIED (`ck_documents_status`, V056) |
| `consent_records` | `consent_version` | Semver format (e.g., "1.0.0") |

---

## Appendix C: Award Views and Functions

Defined in the repeatable migrations `R__create_views.sql` and `R__create_functions.sql`; not called by the application (the unit analytics of Epic 5 query `awards` directly through `UnitStatistics`). They follow the same rules as the application:

| Object | Rule |
|--------|------|
| `vw_active_awards`, `vw_pending_requests` | Organisation columns come from `awards.organization_id`, the department of the submission, not the owner's current department |
| `search_words(value)` | Search form of a text for the generated `awards.search_vector` and `search_text`: NFC, apostrophes removed, every run of characters other than letters and digits replaced by one space; `IMMUTABLE`, defined in V048 rather than the repeatable migration because the generated columns depend on it, and used by the application only through those columns |
| `fn_calculate_impact_score(category_id)` | Base score of the category level, equal to `RecognitionLevel` (SPECIALITY 10, DEPARTMENT 20, COLLEGE 30, FACULTY 40, UNIVERSITY 50, LOCAL 60, REGIONAL 70, NATIONAL 80, INTERNATIONAL 100) |
| `fn_can_user_approve_award(user_id, award_id)` | True when the request is `SUBMITTED`, `IN_REVIEW` or `ESCALATED` and the user holds the role of `current_level`, or a delegation of it in effect whose delegator still holds the role, in the award's organisation or one above it, can sign in (`ACTIVE`, `RETIRED`) and does not own the award; days are Kyiv calendar days |

`vw_award_statistics` was dropped in Feature 5.2 (its `DROP VIEW IF EXISTS` stays in `R__create_views.sql`, so existing databases lose it): it counted drafts and pending awards per single organisation, while the unit analytics count approved awards over a subtree, by the same rule (an award counts for `awards.organization_id`, whatever the owner's current department or account status).

---

*Document Version: 1.1*  
*Classification: Internal*  
*Phase: 9 - Data Architecture & Database Design*  
*Author: Stefan Kostyk*

