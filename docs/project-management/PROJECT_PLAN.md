# Project Plan & Estimation
## Award Monitoring & Tracking System

> **Phase 11 Deliverable**: Project Management & Agile Framework  
> **Document Version**: 1.0  
> **Last Updated**: December 2025  
> **Author**: Stefan Kostyk  
> **Development Model**: Solo Developer with Enterprise Practices

---

## Executive Summary

This document outlines the project planning approach, estimation methodology, and sprint schedule for the Award Monitoring & Tracking System. The plan is designed for a solo developer working part-time while maintaining enterprise-grade quality standards.

---

## 1. Project Timeline

### 1.1 High-Level Schedule

| **Phase** | **Duration** | **Sprints** | **Target Completion** |
|-----------|--------------|-------------|----------------------|
| Pre-Development | 8 weeks | - | ✅ Complete (v0.11.0) |
| Phase 1: Foundation | 8 weeks | 1-4 | Month 2 |
| Phase 2: Core Features | 8 weeks | 5-8 | Month 4 |
| Phase 3: Advanced Features | 8 weeks | 9-12 | Month 6 |
| Phase 4: Production | 8 weeks | 13-16 | Month 8 |
| **Total Development** | **32 weeks** | **16 sprints** | **~8 months** |

### 1.2 Sprint Calendar (Sample)

```
Sprint 1:  Week 1-2   │ Sprint 9:  Week 17-18
Sprint 2:  Week 3-4   │ Sprint 10: Week 19-20
Sprint 3:  Week 5-6   │ Sprint 11: Week 21-22
Sprint 4:  Week 7-8   │ Sprint 12: Week 23-24
────────────────────────────────────────────────
Sprint 5:  Week 9-10  │ Sprint 13: Week 25-26
Sprint 6:  Week 11-12 │ Sprint 14: Week 27-28
Sprint 7:  Week 13-14 │ Sprint 15: Week 29-30
Sprint 8:  Week 15-16 │ Sprint 16: Week 31-32
```

---

## 2. Estimation Methodology

### 2.1 Story Point Scale (Fibonacci)

| **Points** | **Complexity** | **Typical Effort** | **Example** |
|------------|----------------|-------------------|-------------|
| 1 | Trivial | 1-2 hours | Config change, minor fix |
| 2 | Simple | 2-4 hours | Simple CRUD endpoint |
| 3 | Small | 4-8 hours | Form with validation |
| 5 | Medium | 1-2 days | Complete feature slice |
| 8 | Large | 2-4 days | Complex integration |
| 13 | X-Large | 4-6 days | Major feature |
| 21 | Epic | 1-2 weeks | Should be split |

### 2.2 Three-Point Estimation

For high-risk items, use:

```
Expected = (Optimistic + 4×Realistic + Pessimistic) / 6
```

| **Story** | **Optimistic** | **Realistic** | **Pessimistic** | **Expected** |
|-----------|----------------|---------------|-----------------|--------------|
| US-006 (AI Parsing) | 13 | 21 | 34 | 21.5 |
| US-010 (Exec Dashboard) | 13 | 21 | 34 | 21.5 |

### 2.3 Velocity Planning

| **Sprint** | **Planned** | **Actual** | **Notes** |
|------------|-------------|------------|-----------|
| Sprint 1 | 15 | - | Initial baseline |
| Sprint 2 | 15 | - | Calibrating |
| Sprint 3 | 15 | - | Calibrating |
| Sprint 4+ | TBD | - | Based on average |

**Target Velocity**: 15-20 story points per 2-week sprint

---

## 3. Sprint Planning

### 3.1 Sprint 1: Environment & Foundation

**Goal**: Development environment operational with basic project structure

| **Item** | **Type** | **Points** |
|----------|----------|------------|
| Spring Boot project setup | Task | 2 |
| PostgreSQL Docker setup | Task | 2 |
| Redis configuration | Task | 2 |
| Angular project initialization | Task | 3 |
| CI/CD pipeline (GitHub Actions) | Task | 3 |
| SonarQube integration | Task | 2 |
| **Total** | | **14** |

**Definition of Done**:
- [ ] All services start successfully via `docker-compose up`
- [ ] CI pipeline runs on push to `develop`
- [ ] Code quality gate configured in SonarQube

### 3.2 Sprint 2: Authentication Core

**Goal**: OAuth2 authentication operational with JWT tokens

| **Item** | **Type** | **Points** |
|----------|----------|------------|
| US-001: User Registration (partial) | Story | 3 |
| OAuth2 Authorization Server | Task | 5 |
| JWT token service | Task | 3 |
| Login/logout endpoints | Task | 2 |
| **Total** | | **13** |

### 3.3 Sprint 3-4: Auth Completion & Entities

**Goal**: Complete authentication, RBAC, and domain entities

| **Item** | **Type** | **Points** |
|----------|----------|------------|
| US-001: User Registration (complete) | Story | 3 |
| US-002: Role Assignment | Story | 5 |
| MFA implementation | Task | 3 |
| User domain entities | Task | 5 |
| Award domain entities | Task | 5 |
| Initial DB migrations | Task | 3 |
| **Total** | | **24** (across 2 sprints) |

---

## 4. Risk-Adjusted Schedule

### 4.1 Buffer Allocation

| **Risk Category** | **Buffer** | **Application** |
|-------------------|------------|-----------------|
| Technical Complexity | +20% | AI/OCR features |
| Integration Risk | +15% | External services |
| Learning Curve | +10% | New technologies |
| **Overall Buffer** | **+15%** | All estimates |

### 4.2 Contingency Planning

| **Scenario** | **Impact** | **Mitigation** |
|--------------|------------|----------------|
| AI parsing too complex | -21 points | Defer to Phase 4, manual entry first |
| Performance issues | +2 sprints | Simplify analytics, optimize later |
| Scope creep | Variable | Strict backlog grooming |

---

## 5. Release Planning

### 5.1 Release Strategy

| **Version** | **Sprint** | **Scope** | **Type** |
|-------------|------------|-----------|----------|
| v0.12.0 | Pre-dev | Development environment ready | Pre-release |
| v1.0.0-alpha | 4 | Authentication + entities | Alpha |
| v1.0.0-beta | 8 | Core award management | Beta |
| v1.0.0-rc | 12 | Feature complete | Release Candidate |
| v1.0.0 | 16 | Production ready | Stable |

### 5.2 Version Numbering

```
MAJOR.MINOR.PATCH[-PRERELEASE]

Examples:
- 1.0.0-alpha.1  → First alpha
- 1.0.0-beta.3   → Third beta
- 1.0.0-rc.1     → Release candidate
- 1.0.0          → Stable release
- 1.1.0          → Minor feature release
- 1.1.1          → Patch/bugfix
```

---

## 6. Progress Tracking

### 6.1 Metrics to Track

| **Metric** | **Target** | **Measurement** |
|------------|------------|-----------------|
| Velocity | 15-20 pts/sprint | Completed story points |
| Sprint Goal Success | >80% | Goals achieved per sprint |
| Bug Escape Rate | <5% | Bugs found post-sprint |
| Code Coverage | >85% | SonarQube reports |
| Technical Debt | <5% | SonarQube debt ratio |

### 6.2 Burndown Tracking

Track daily in sprint:
```
Day 1  │████████████████████│ 15 pts remaining
Day 3  │███████████████     │ 12 pts remaining
Day 5  │███████████         │  9 pts remaining
Day 7  │███████             │  6 pts remaining
Day 10 │███                 │  3 pts remaining
Day 14 │                    │  0 pts remaining ✓
```

### 6.3 Cumulative Flow

Track weekly across sprints to identify bottlenecks:
- Backlog size trend
- WIP accumulation
- Done rate

---

## 7. Communication Plan

### 7.1 Status Updates

| **Audience** | **Frequency** | **Format** | **Content** |
|--------------|---------------|------------|-------------|
| Self-review | Daily | Journal | Tasks, blockers |
| Sprint summary | Bi-weekly | Markdown | Completed, demo, retro |
| Portfolio | Monthly | README update | Progress, screenshots |
| Stakeholders | Monthly | Email/doc | High-level status |

### 7.2 Documentation Updates

| **Document** | **Update Trigger** |
|--------------|-------------------|
| CHANGELOG.md | Every sprint completion |
| README.md | Every milestone |
| API docs | Every API change |
| User guide | Every UI feature |

---

## 8. Quality Integration

### 8.1 Sprint Quality Activities

| **Activity** | **When** | **Duration** |
|--------------|----------|--------------|
| Code review (self) | Daily | 15 min |
| Unit testing | With development | Continuous |
| Integration testing | End of feature | 1-2 hours |
| Security check | End of sprint | 30 min |
| Documentation | With development | Continuous |

### 8.2 Milestone Quality Gates

Before each milestone:
- [ ] All sprint goals met
- [ ] Code coverage >85%
- [ ] No critical bugs
- [ ] Documentation current
- [ ] Demo ready

---

## Addendum 2026-10: Re-baseline After Epic 2

The plan above is the December 2025 baseline. Development since September 2026 runs differently:

- **Cadence**: 1-week calendar sprints instead of 2-week sprints; Sprint 3 ran 2026-09-28 – 2026-10-04.
- **Actual velocity**: Sprint 1 14 points (setup), Sprint 2 46 points, Sprint 3 60 points; 120 points delivered.
- **Delivered scope**: Epic 1 (authentication on the embedded Spring Authorization Server, RBAC with organisation
  scopes and delegation, profile, GDPR data export) and Epic 2 (award drafts, validation, categories, version
  history, status tracking). MFA (1.3.5) is in the icebox; notification preferences (1.3.2) move to Epic 7;
  award correction (2.4.1) and GDPR deletion (2.4.2) move to Epics 4 and 6.
- **Epic order**: 1 → 2 → 3 (upload; OCR later) → 4 → 7 → 6 → 5 → 8, each epic a vertical slice (API and UI),
  then Epic 9, production hardening before a pilot (backend-for-frontend with an HttpOnly cookie, refresh
  tokens hashed at rest, rate limits for a campus NAT, shared sessions in Redis; design review of 2026-10-04).
- **Deferred infrastructure**: Kafka, Elasticsearch, API gateway, Kubernetes and the cloud platform (ADR addenda
  of 2026-10); the defense runs on one EU server with Docker Compose (ADR-021, 2026-10-02), rented shortly before the defense.
  Production runs one Compose deployment per university, on university servers where available, and the backend
  stays a modular monolith until a module meets the extraction criteria (ADR-022, proposed 2026-10-05).

Current status: [BACKLOG.md](BACKLOG.md) and the epic trackers in [docs/epics](../epics/).

## Addendum 2026-10: After Epic 3

- **Velocity**: Sprint 3 closed with 91 points (Epic 2 and the first Epic 3 stories); Sprint 4 (2026-10-05 –
  2026-10-11) has 18 points so far; 166 points delivered.
- **Delivered scope**: Epic 3 as upload only. Feature 3.0 prepared the defense deployment (production Compose file,
  university brand and dark mode, blocking lint and browser tests in CI); Feature 3.1 keeps award evidence in
  encrypted object storage with malware scanning and per-user limits.
- **Deferred**: OCR and confidence scoring (Features 3.2, 3.3, US-006, US-007, 29 points) are re-planned after
  Epic 8; the BRD parsing metric stays unproven until then.
- **Next**: Epic 4 (review workflow).

## Addendum 2026-10-09: After Epic 4

- **Velocity**: Epic 4 delivered 64 points within sprint 4 (2026-10-05 – 2026-10-11): feature 4.1 (reviewer queue, decisions,
  withdrawal, batch review), feature 4.2 (per-faculty review period, overdue notice, reviewer corrections) and feature 4.3
  (achievements pages), with a fix story after each validation. With the 166 points before it, about 230 points are delivered.
- **Delivered scope**: standard workflow only; a missed deadline marks the request and notifies the next level and never
  moves or decides it (ADR-023). Expedited, appeal and exception workflows are deferred.
- **Next**: manual runs of the Epic 4 scenarios, then Epic 7 (notifications) and Epic 6.

## Addendum 2026-10-15: After Epic 7

- **Velocity**: Epic 7 delivered 36 points between 2026-10-09 and 2026-10-15 (end of sprint 4 and sprint 5): 32 planned
  and four one-point fix stories from the validations; about 266 points are delivered.
- **Delivered scope**: feature 7.1 moved the after-commit e-mails onto the Spring Modulith event publication registry
  and turned the module boundaries of ADR-022 into a test; feature 7.2 added in-app notifications with a notification
  centre, per-type e-mail and in-app preferences, a delivery log in the personal data export and HTML e-mails in the
  university brand. Both features were walked through their manual scenarios.
- **Not built**: Kafka (ADR-006 addendum: only for a consumer outside the application), SMS, browser push, real-time
  delivery and digests; purging expired notifications belongs to the retention job of Epic 6.
- **Next**: Epic 6 (compliance and security: erasure, retention), then Epic 5 (analytics and reporting).

## Addendum 2026-10-18: After Epic 6

- **Velocity**: Epic 6 delivered 46 points between 2026-10-15 and 2026-10-18 (sprint 5), ahead of the plan for sprints 6
  and 7: 26 estimated on the roadmap, 46 after splitting the retention job and adding three small stories from the
  reviews and manual runs. About 312 points are delivered.
- **Delivered scope**: feature 6.1 added the versioned privacy notice and consent records, the privacy centre in the
  profile, legal holds, and erasure of an account after a 30-day grace period across modules (approved awards stay under
  a pseudonym, audit rows are redacted under ADR-024); feature 6.2 added the nightly retention job with configurable
  policies (also for unverified and former accounts, consent records and audit partitions) and the compliance page for
  the GDPR officer. Both features were walked through their manual scenarios.
- **Not built**: CSV and PDF variants of the data export, breach notification, backups (before the deployment of Epic 9),
  SMS and OCR consents, a screen that sets an account to retired or memorial; the legal review of GDPR compliance
  stays outside the software.
- **Next**: Epic 5 (analytics and reporting).

## Addendum 2026-10-26: After Epic 5

- **Velocity**: Epic 5 delivered 67 points between 2026-10-19 and 2026-10-26 (sprints 6 and 7): 55 estimated on the
  roadmap, 67 after raising three analytics stories from 5 to 8 and adding three fix stories from the validations and
  manual runs. About 379 points are delivered.
- **Delivered scope**: feature 5.1 added the personal dashboard with a consented department rank and a shareable
  summary; 5.2 the faculty and department analytics with CSV, Excel and PDF export; 5.3 the executive university
  dashboard with a compliance summary, trends with a projection and a presentation-ready board report; 5.4 the
  full-text award search on PostgreSQL (ADR-007 addendum), which settles the search engine decision. All four
  features were walked through their manual scenarios.
- **Not built**: a custom report builder, a recommendations engine and statistical significance tests (a rule-based
  list of strengths and gaps and period-over-period deltas instead), raw data access, cross-university analytics, and
  a separate search engine (Elasticsearch stays out unless a trigger of ADR-007 arises).
- **Next**: Epic 8, then Epic 9 (production hardening and the demo deployment).

---

## Addendum 2026-10-29: After Epic 8

- **Velocity**: Epic 8 delivered 35 points between 2026-10-26 and 2026-10-29 (sprint 7): 23 of the kickoff plan (roadmap
  estimate 21; story 8.2.2, 5 points, moved to the icebox) plus 12 for seven fix stories from the validations and
  manual runs. About 414 points are delivered.
- **Delivered scope**: feature 8.1 made the production build an installable web app with an offline application
  shell (ADR-013 addendum), an award draft that survives a lost connection and is created once on reconnect (V049),
  touch layouts at 360 px and camera capture; 8.2 added page language and titles, a skip link, focus management after
  navigation, reduced motion and an automated WCAG 2.1 AA sweep of every route in the end-to-end suite. Both features
  were walked through their manual scenarios.
- **Not built**: described form errors, tables and announced changes for screen readers (8.2.2, icebox), an
  offline-first client (offline is a fallback for the award form), and the Lighthouse mobile performance target of the
  signed-in pages, which moves to Epic 9.
- **Next**: Epic 9 (production hardening and the demo deployment).

## Addendum 2026-12-05: After the OCR Features of Epic 3

- **Velocity**: Features 3.2, 3.3 and 3.4 delivered 106 points between 2026-11-30 and 2026-12-05 (27, 21 and 58,
  fix stories included), against 23 and 25 planned for 3.2 and 3.3; 3.4 was added after 3.3 to replace the
  per-field thresholds with models.
- **Delivered scope**: Tesseract reads certificates and diplomas in an isolated container and the form suggests
  title, issuer and date (3.2); deskew and contrast, the document check in the review queue with reviewer marks and
  bulk approval of matching awards (3.3); reading features, a labelled set, a calibrated field model, a threshold
  with an error guarantee, a three-class duplicate model and the kind word from the image (3.4). Every feature was
  walked through its manual scenario.
- **Measured instead of assumed**: the BRD parsing metric is answered by the benchmark and the model report: field
  share 76 % on the synthetic bench (target 70 %), the field model at AUC 0.946 on the real set of 206 documents
  of 8 persons (`docs/ml/MODEL_REPORT.md`).
- **Not built**: reading of handwriting, an audit row for the reading itself, the threshold and marks tied to a
  model version (open design question of 3.4), a second engine behind the `OcrEngine` port.

---

## Summary

| **Attribute** | **Value** |
|---------------|-----------|
| Total Story Points | 154 |
| Planned Sprints | 16 |
| Sprint Duration | 2 weeks |
| Target Velocity | 15-20 points |
| Estimated Duration | 32 weeks (~8 months) |
| Buffer | +15% |

---

**Document Version**: 1.0  
**Created**: December 2025  
**Next Review**: End of Sprint 1

