# Threat Model
## Award Monitoring & Tracking System - STRIDE Analysis

> **Phase 10 Deliverable**: Security Architecture & Privacy Design  
> **Document Version**: 1.0  
> **Last Updated**: December 2026  
> **Author**: Stefan Kostyk  
> **Methodology**: STRIDE Threat Modeling  
> **Classification**: Internal

---

## Executive Summary

This document presents a comprehensive threat model for the Award Monitoring & Tracking System using the STRIDE methodology. The analysis identifies potential threats across all system components, assesses their risk levels, and defines appropriate mitigations to ensure the security and integrity of the system.

### Threat Modeling Objectives

| **Objective** | **Description** | **Outcome** |
|---------------|-----------------|-------------|
| **Identify Assets** | Catalog all valuable system assets | Complete asset inventory |
| **Identify Threats** | Systematic threat identification using STRIDE | Comprehensive threat catalog |
| **Assess Risks** | Evaluate threat likelihood and impact | Risk-prioritized threat list |
| **Define Mitigations** | Document security controls | Control implementation plan |
| **Validate Security** | Ensure adequate protection | Security assurance |

---

## 1. System Assets Identification

### 1.1 Asset Categories

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           SYSTEM ASSETS                                     │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                        DATA ASSETS                                   │   │
│  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐│   │
│  │  │ User Data   │  │ Award Data  │  │ Documents   │  │ Audit Logs  ││   │
│  │  │ - PII       │  │ - Records   │  │ - Certs     │  │ - Actions   ││   │
│  │  │ - Creds     │  │ - Metadata  │  │ - Scans     │  │ - Access    ││   │
│  │  │ - Profiles  │  │ - History   │  │ - Proofs    │  │ - Changes   ││   │
│  │  └─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘│   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                       SYSTEM ASSETS                                  │   │
│  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐│   │
│  │  │ Auth Tokens │  │ API Keys    │  │ Encryption  │  │ Certificates││   │
│  │  │ - JWT       │  │ - Service   │  │ Keys        │  │ - TLS       ││   │
│  │  │ - Refresh   │  │ - External  │  │ - DEK       │  │ - mTLS      ││   │
│  │  │ - Session   │  │ - Admin     │  │ - KEK       │  │ - Signing   ││   │
│  │  └─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘│   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                    INFRASTRUCTURE ASSETS                             │   │
│  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐│   │
│  │  │ Servers     │  │ Databases   │  │ Storage     │  │ Networks    ││   │
│  │  │ - App       │  │ - PostgreSQL│  │ - S3/Blob   │  │ - VPC       ││   │
│  │  │ - Cache     │  │ - Redis     │  │ - Backups   │  │ - Subnets   ││   │
│  │  │ - Message   │  │ - Search    │  │ - Logs      │  │ - Firewall  ││   │
│  │  └─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘│   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 1.2 Asset Criticality Classification

| **Asset** | **Confidentiality** | **Integrity** | **Availability** | **Overall Criticality** |
|-----------|---------------------|---------------|------------------|------------------------|
| User Credentials | Critical | Critical | High | **Critical** |
| Personal Data (PII) | Critical | High | Medium | **Critical** |
| Award Records | Medium | Critical | High | **High** |
| Supporting Documents | High | High | Medium | **High** |
| Audit Logs | Medium | Critical | High | **High** |
| Authentication Tokens | Critical | Critical | High | **Critical** |
| Encryption Keys | Critical | Critical | Critical | **Critical** |
| System Configuration | High | Critical | High | **High** |
| API Endpoints | Low | High | Critical | **High** |
| Backup Data | Critical | High | Medium | **High** |

---

## 2. STRIDE Threat Analysis

### 2.1 STRIDE Methodology Overview

| **Category** | **Definition** | **Security Property Violated** | **Example Threat** |
|--------------|----------------|-------------------------------|-------------------|
| **S**poofing | Pretending to be someone/something else | Authentication | Stolen credentials |
| **T**ampering | Modifying data or code | Integrity | SQL injection |
| **R**epudiation | Denying actions performed | Non-repudiation | Missing audit logs |
| **I**nformation Disclosure | Exposing information | Confidentiality | Data breach |
| **D**enial of Service | Making system unavailable | Availability | DDoS attack |
| **E**levation of Privilege | Gaining unauthorized access | Authorization | Privilege escalation |

### 2.2 Component-Based Threat Analysis

#### 2.2.1 Web Application Layer

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    WEB APPLICATION THREATS                                  │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Component: Angular Frontend + API Gateway                                  │
│                                                                             │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │  SPOOFING                                                            │   │
│  │  ├── Session hijacking via XSS                                      │   │
│  │  ├── Cookie theft                                                   │   │
│  │  └── Phishing attacks                                               │   │
│  │                                                                      │   │
│  │  TAMPERING                                                           │   │
│  │  ├── DOM manipulation                                               │   │
│  │  ├── Request parameter tampering                                    │   │
│  │  └── Client-side validation bypass                                  │   │
│  │                                                                      │   │
│  │  INFORMATION DISCLOSURE                                              │   │
│  │  ├── Sensitive data in browser storage                              │   │
│  │  ├── API response data leakage                                      │   │
│  │  └── Error message information disclosure                           │   │
│  │                                                                      │   │
│  │  DENIAL OF SERVICE                                                   │   │
│  │  ├── Resource exhaustion attacks                                    │   │
│  │  ├── Application-layer DDoS                                         │   │
│  │  └── Rate limiting bypass                                           │   │
│  │                                                                      │   │
│  │  ELEVATION OF PRIVILEGE                                              │   │
│  │  ├── CSRF attacks                                                   │   │
│  │  ├── Clickjacking                                                   │   │
│  │  └── Client-side role manipulation                                  │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

#### 2.2.2 Authentication Service

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** |
|---------------------|---------------|------------------------|-------------------|------------|
| **Spoofing** | S-AUTH-01 | Credential stuffing | Automated login attempts | Account takeover |
| **Spoofing** | S-AUTH-02 | Brute force attack | Password guessing | Unauthorized access |
| **Spoofing** | S-AUTH-03 | Token forgery | JWT manipulation | Identity spoofing |
| **Tampering** | T-AUTH-01 | Token replay attack | Captured token reuse | Session hijacking |
| **Tampering** | T-AUTH-02 | MFA bypass | MFA implementation flaws | Authentication bypass |
| **Repudiation** | R-AUTH-01 | Login action denial | Missing audit trail | Accountability loss |
| **Info Disclosure** | I-AUTH-01 | Password hash exposure | Database breach | Credential compromise |
| **Info Disclosure** | I-AUTH-02 | Token leakage in logs | Insufficient log sanitization | Session hijacking |
| **DoS** | D-AUTH-01 | Auth service flooding | Mass authentication requests | Service unavailability |
| **Elevation** | E-AUTH-01 | Role claim manipulation | JWT payload tampering | Privilege escalation |

#### 2.2.3 Award Service

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** |
|---------------------|---------------|------------------------|-------------------|------------|
| **Spoofing** | S-AWARD-01 | Award submission spoofing | User impersonation | Fraudulent awards |
| **Tampering** | T-AWARD-01 | Award data manipulation | Direct database modification | Data integrity loss |
| **Tampering** | T-AWARD-02 | Approval workflow bypass | Logic manipulation | Unauthorized approvals |
| **Tampering** | T-AWARD-03 | Document tampering | File replacement | Evidence manipulation |
| **Repudiation** | R-AWARD-01 | Approval denial | Insufficient logging | Dispute resolution failure |
| **Info Disclosure** | I-AWARD-01 | Unauthorized award access | IDOR vulnerability | Privacy violation |
| **DoS** | D-AWARD-01 | Mass submission attack | Automated submissions | System overload |
| **Elevation** | E-AWARD-01 | Self-approval | Authorization bypass | Process integrity loss |

#### 2.2.4 Database Layer

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** |
|---------------------|---------------|------------------------|-------------------|------------|
| **Spoofing** | S-DB-01 | Database user spoofing | Credential theft | Unauthorized access |
| **Tampering** | T-DB-01 | SQL injection | Malformed input | Data manipulation |
| **Tampering** | T-DB-02 | Direct record modification | Privileged access abuse | Data integrity loss |
| **Repudiation** | R-DB-01 | Transaction denial | Disabled logging | Audit failure |
| **Info Disclosure** | I-DB-01 | Database dump exposure | Backup theft | Mass data breach |
| **Info Disclosure** | I-DB-02 | Query result leakage | Error messages | Schema exposure |
| **DoS** | D-DB-01 | Connection pool exhaustion | Mass connections | Service disruption |
| **DoS** | D-DB-02 | Resource-intensive queries | Query injection | Performance degradation |
| **Elevation** | E-DB-01 | Privilege escalation | SQL injection | Full database access |

#### 2.2.5 Document Upload (Feature 3.1)

Award evidence uploaded by employees (certificates, diplomas, photos) and kept in a private S3 bucket (MinIO on the Compose network, ADR-021). The roadmap's earlier reference to a "T-12" for virus scanning points here.

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** | **Control** |
|---------------------|---------------|------------------------|-------------------|------------|-------------|
| **Spoofing** | S-DOC-01 | Spoofed file type | Executable or HTML renamed `.pdf`, forged part `Content-Type` | Stored XSS, malware delivered to reviewers | Type from the leading bytes only (PDF, JPEG, PNG, WEBP); an extension of another supported type is refused (`content-mismatch`); stored `mime_type` from the content |
| **Tampering** | T-DOC-01 | Path traversal in the file name | `..\..\x.pdf`, control or bidi characters | Overwrite of other objects, misleading names | Object key `awards/<award>/<random UUID>` never uses the name; the name is reduced to its last segment without control and format characters, max 255 |
| **Tampering** | T-DOC-02 | Evidence replaced after submission | Upload or delete on a submitted award | Reviewer judges other evidence than was submitted | Upload and delete only on the owner's draft, under the award row lock that the submission also takes |
| **Repudiation** | R-DOC-01 | Denied access to personal documents | No record of who read a scan | GDPR accountability gap | `DOCUMENT_DOWNLOAD` audit row per download; trigger rows name the uploader and the deleting user |
| **Info Disclosure** | I-DOC-01 | Enumeration of document ids | Sequential `GET /documents/{id}` | Disclosure of other people's scans | Award read rule on every download; unreadable and unknown ids both answer 404 |
| **Info Disclosure** | I-DOC-02 | Storage exposure | Public bucket policy, a pre-signed URL leaked in logs or history, stolen disk or backup | Mass disclosure of scans | Private bucket without policy, the backend's MinIO account limited to the objects of that bucket (`minio-init`), no published MinIO port in production, no pre-signed URLs (downloads stream through the API), server-side encryption with a key from the environment |
| **Info Disclosure** | I-DOC-03 | Active content rendered in the app's origin | PDF with JavaScript, SVG, HTML opened inline | XSS with the user's session | Served as `attachment` with `nosniff`, `Content-Security-Policy: sandbox`, `Cache-Control: private, no-store`; SVG and HTML are not accepted |
| **DoS** | D-DOC-01 | Oversized or many uploads | 1 GB bodies, thousands of files, scripted uploads across many drafts | Disk and memory exhaustion, scanner saturation | 10 MB per file and 11 MB per request in nginx and Spring, 10 documents per award, one copy of a file per award, 50 MB of documents per user (`storage-quota`), 20 uploads a minute per user in Redis (429 with `Retry-After`), checked before the scan |
| **DoS** | D-DOC-02 | Orphaned objects | Failures between storage and database | Storage growth | Object written before the row and removed on rollback; removal after commit on deletion; daily sweep of objects older than 24 h without a row |
| **Elevation** | E-DOC-01 | Malicious content | Infected PDF or image | Malware on reviewers' machines | `clamd` (INSTREAM over the Compose network, signatures updated by `freshclam`) scans every file after the size check and before the type check and before anything is stored; a finding answers 422 `malware-detected` and writes `DOCUMENT_REJECTED` with the signature; no answer within 30 s or an error answers 503 `scanner-unavailable` (fail closed); `clamav` in the actuator health. Residual: signatures only, no detection of new or targeted payloads |

#### 2.2.5.1 OCR Engine (Feature 3.2, ADR-025)

Certificates that passed the upload checks above are read by Tesseract in the `ocr` container. The engine decodes untrusted images and PDFs with native libraries (Leptonica, poppler).

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** | **Control** |
|---------------------|---------------|------------------------|-------------------|------------|-------------|
| **Elevation** | E-OCR-01 | Exploit in a native decoder | Crafted PNG, JPEG, WEBP or PDF that ClamAV does not know | Code execution in the engine | Separate container: uid 1000, read-only root, `/tmp` tmpfs with `noexec`, all capabilities dropped, `no-new-privileges`; no storage or database credentials; only on `ocr-net` (`internal: true`), so a compromised engine reaches `app` alone and nothing outside the host |
| **DoS** | D-OCR-01 | Decompression bomb or oversized PDF | 15 000 × 15 000 PNG of a few KB, a PDF with huge or hundreds of pages | Memory exhaustion, a stuck engine | Size checked before reading (10 MB); image dimensions read from the header before any decoding, over 40 megapixels answers 422; PDF pages measured with `pdfinfo` at 300 DPI, only the first two rendered; 25 s per job, then the processes are killed with their descendants (504); 1 CPU and 768 MB for the container |
| **DoS** | D-OCR-02 | Queue flooding | Many uploads at once | Long waits, backend threads blocked | One job runs and 8 wait; the next request gets 503 `busy` at once; uploads are already limited to 20 a minute per user (D-DOC-01) |
| **Info Disclosure** | I-OCR-01 | Certificate text leaking from the engine | Logs, files left on disk, an outbound connection | Disclosure of personal data | The engine logs the status and duration of a job only; each job's directory on the tmpfs is deleted afterwards; no route out of `ocr-net`; no published port |
| **Spoofing** | S-OCR-01 | Forged engine answers | Another container posing as `ocr` | Wrong suggestions in the form, a wrong document check | Only `app` and `ocr` are on `ocr-net`; in the form the results are suggestions the owner confirms (3.2.4); for the reviewer they are a document check that supports, never replaces, the decision (3.3.3) |

#### 2.2.5.2 Document Check and Recognition Models (Features 3.3 and 3.4, ADR-026)

Since 3.3 the reading also supports the reviewer: the queue shows a document check per award, matching awards can be approved in one batch (3.3.5), reviewer marks label the field model and choose its threshold (3.4.5), and owners' issuer corrections become aliases (3.2.5, 3.4.7).

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** | **Control** |
|---------------------|---------------|------------------------|-------------------|------------|-------------|
| **Tampering** | T-OCR-01 | Alias poisoning | An owner submits a false awarding organisation for a recognised issuer, repeatedly or from several drafts | Later readings suggest the false name to other owners | One vote per owner and recognised text, the latest wins; another owner's value applies only once two owners voted for it and only when it names a known issuer; titles, dates and names are never voted on; the suggestion is still confirmed by its owner |
| **Tampering** | T-OCR-02 | Label poisoning | A reviewer marks correct fields as wrong, or approves with `verified: true` without looking | A threshold too strict (fewer `MATCHES`) or too lax (more wrong `MATCHES`) | Marks only from a reviewer who may decide the open request (403, 409 otherwise); unflagged marks only on a final verified approval; the threshold needs 200 documents of marks in 365 days before it leaves the shipped counts, and every change is audited (`OCR_THRESHOLD_COMPUTED`) and shown with its tested values (`GET /ocr/thresholds`). Residual: a reviewer who marks carelessly at scale is not detected automatically |
| **Repudiation / Elevation** | E-OCR-02 | Bulk approval on a wrong `MATCHES` | Awards that read as matching but carry a wrong field | Approval of an award a reviewer did not really check | `MATCHES` needs all three fields equal and the lowest calibrated probability at the threshold chosen with a bound of 2 % wrong at 90 % confidence (Learn-then-Test); the reviewer selects the items and each decision is audited per item (`REVIEW_BATCH`); a check that changed after the page loaded is named in the result |
| **Tampering** | T-OCR-03 | Tampered model file | A changed `field-model.json`, `duplicate-model.json` or `kind-model.json` | Confident wrong probabilities | The files ship inside the images from reviewed pull requests; no endpoint or upload changes them; a file with an unknown version, family, feature layout or parameter length is refused at start and the check falls back to the reading confidence (`fieldModel` DEGRADED, `kindModel: off`); the fingerprint of the field model is stored with every check (`document_check_model`) |
| **Info Disclosure** | I-OCR-02 | Reading shown beyond the award's readers | Extraction or check endpoints called for a foreign award | Disclosure of certificate text | Both follow the award read rule (404 for an unreadable award); the reading is left out of the audit trail and returned in full only in the owner's export |

#### 2.2.6 Review Workflow and Public Achievements (Epic 4)

Reviewers decide on submitted awards; owners may publish approved awards to colleagues or to anyone without an account.

| **Threat Category** | **Threat ID** | **Threat Description** | **Attack Vector** | **Impact** | **Control** |
|---------------------|---------------|------------------------|-------------------|------------|-------------|
| **Tampering** | T-WF-01 | Two reviewers decide on the same request | Parallel claims and decisions, a stale page | Contradicting decisions, a lost update | Row lock and optimistic `requestVersion`; the second caller answers 409 `request-claimed` or `request-stale`; a decided request answers 409 `request-closed` |
| **Elevation** | E-WF-01 | Deciding outside one's scope or level | Guessed award ids, a lower-level role deciding higher, lending a role without the right | Unauthorised approval | One reviewer rule from role and delegation scopes (own or lower level), owner and submitter excluded; a request outside the scope answers 404, not 403; a delegation is stamped on the decision (`delegator_id`) |
| **DoS** | D-WF-01 | Oversized batch | `POST /reviews/decisions` with thousands of items | Long transactions, lock contention | 1–50 distinct items per call, each in its own transaction, failures reported per item |
| **Info Disclosure** | I-PUB-01 | Scraping of the public achievements | Scripted `GET /api/v1/public/achievements` without an account | Bulk collection of names and awards | Only awards the owner published and approved unit awards; projection without e-mail, documents, reviewers and comments; 120 requests a minute per address; `Cache-Control: no-store`; the `person` filter lists only the PUBLIC personal awards of an `ACTIVE` account and answers an unknown or inactive id with an empty page, so ids reveal nothing beyond the public set |
| **DoS** | D-PUB-01 | Exhausting the public endpoint | High request rate from many addresses, or Redis down | Load on the database | The per-address limit lives in Redis and fails open while Redis is down (an error is logged); residual risk accepted for the demo |
| **Info Disclosure** | I-WF-01 | Reviewer comments and decisions exposed | Reading a decision of an award that is not one's own | Disclosure of internal remarks | Comments only to the owner and to reviewers whose scope covers the award; withdrawn choices of visibility take effect at the next request |
| **Repudiation** | R-WF-01 | Denied review action | A reviewer disputes a claim, decision or correction | Accountability gap | Audit rows `REVIEW_CLAIMED`, `REVIEW_RELEASED`, `REVIEW_TAKEN_OVER`, `REVIEW_HANDED_OVER`, `REVIEW_DECISION`, `REVIEW_BATCH`, `AWARD_CORRECTED`, `AWARD_VISIBILITY_CHANGED`, with the delegator under a delegation |

---

## 3. Detailed Threat Scenarios

### 3.1 Critical Threat Scenarios

#### Scenario 1: Account Takeover Attack

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    THREAT SCENARIO: ACCOUNT TAKEOVER                        │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Attack Chain:                                                              │
│                                                                             │
│  ┌──────────┐    ┌──────────┐    ┌──────────┐    ┌──────────┐             │
│  │ Phishing │───▶│ Credential│───▶│ Session  │───▶│ Account  │             │
│  │ Email    │    │ Harvest   │    │ Hijack   │    │ Takeover │             │
│  └──────────┘    └──────────┘    └──────────┘    └──────────┘             │
│                                                                             │
│  Threat Details:                                                            │
│  - STRIDE Category: Spoofing                                               │
│  - Threat ID: S-AUTH-04                                                    │
│  - Likelihood: Medium                                                       │
│  - Impact: Critical                                                         │
│  - Risk Score: 8/10                                                        │
│                                                                             │
│  Attack Steps:                                                              │
│  1. Attacker sends phishing email mimicking system notification            │
│  2. User clicks link and enters credentials on fake login page             │
│  3. Attacker uses stolen credentials to authenticate                       │
│  4. Attacker accesses user's account and data                              │
│  5. Attacker may escalate to other accounts or systems                     │
│                                                                             │
│  Mitigations:                                                               │
│  ├── MFA mandatory for all users                                           │
│  ├── Email domain verification (SPF, DKIM, DMARC)                          │
│  ├── User security awareness training                                       │
│  ├── Login anomaly detection                                               │
│  ├── Session fingerprinting                                                │
│  └── Password breach monitoring (HaveIBeenPwned)                           │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

#### Scenario 2: Award Data Manipulation

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                  THREAT SCENARIO: AWARD DATA MANIPULATION                   │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Attack Chain:                                                              │
│                                                                             │
│  ┌──────────┐    ┌──────────┐    ┌──────────┐    ┌──────────┐             │
│  │ SQL      │───▶│ Auth     │───▶│ Data     │───▶│ Integrity│             │
│  │ Injection│    │ Bypass   │    │ Modify   │    │ Loss     │             │
│  └──────────┘    └──────────┘    └──────────┘    └──────────┘             │
│                                                                             │
│  Threat Details:                                                            │
│  - STRIDE Category: Tampering                                              │
│  - Threat ID: T-AWARD-01                                                   │
│  - Likelihood: Low (with proper controls)                                  │
│  - Impact: Critical                                                         │
│  - Risk Score: 7/10                                                        │
│                                                                             │
│  Attack Steps:                                                              │
│  1. Attacker identifies input field vulnerable to SQL injection            │
│  2. Attacker crafts malicious SQL payload                                  │
│  3. Application executes unintended SQL commands                           │
│  4. Attacker modifies award records (status, dates, recipients)            │
│  5. Fraudulent awards appear as legitimate                                 │
│                                                                             │
│  Mitigations:                                                               │
│  ├── Parameterized queries (JPA/Hibernate)                                 │
│  ├── Input validation and sanitization                                     │
│  ├── Database user with minimal privileges                                 │
│  ├── Web Application Firewall with SQL injection rules                     │
│  ├── Database activity monitoring                                          │
│  └── Award change audit trail with digital signatures                      │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

#### Scenario 3: Data Breach via API

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    THREAT SCENARIO: API DATA BREACH                         │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Attack Chain:                                                              │
│                                                                             │
│  ┌──────────┐    ┌──────────┐    ┌──────────┐    ┌──────────┐             │
│  │ API      │───▶│ IDOR     │───▶│ Data     │───▶│ Mass     │             │
│  │ Enum     │    │ Exploit  │    │ Access   │    │ Exfil    │             │
│  └──────────┘    └──────────┘    └──────────┘    └──────────┘             │
│                                                                             │
│  Threat Details:                                                            │
│  - STRIDE Category: Information Disclosure                                 │
│  - Threat ID: I-API-01                                                     │
│  - Likelihood: Medium                                                       │
│  - Impact: Critical                                                         │
│  - Risk Score: 8/10                                                        │
│                                                                             │
│  Attack Steps:                                                              │
│  1. Attacker enumerates API endpoints through documentation/discovery      │
│  2. Attacker identifies IDOR vulnerability in /api/users/{id}             │
│  3. Attacker iterates through user IDs to access other profiles           │
│  4. Attacker extracts sensitive personal information                       │
│  5. Mass data exfiltration leads to GDPR breach                           │
│                                                                             │
│  Mitigations:                                                               │
│  ├── UUID instead of sequential IDs                                        │
│  ├── Object-level authorization checks                                     │
│  ├── Rate limiting per user/IP                                             │
│  ├── API response filtering based on permissions                           │
│  ├── Data access audit logging                                             │
│  └── Anomaly detection for unusual data access patterns                    │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 4. Risk Assessment Matrix

### 4.1 Threat Risk Scoring

| **Threat ID** | **Category** | **Likelihood** | **Impact** | **Risk Score** | **Priority** |
|---------------|--------------|----------------|------------|----------------|--------------|
| S-AUTH-01 | Spoofing | High | Critical | 9 | **P1** |
| I-DB-01 | Info Disclosure | Low | Critical | 7 | **P1** |
| T-DB-01 | Tampering | Medium | Critical | 8 | **P1** |
| E-AUTH-01 | Elevation | Medium | Critical | 8 | **P1** |
| S-AUTH-04 | Spoofing | Medium | Critical | 8 | **P1** |
| T-AWARD-01 | Tampering | Low | Critical | 7 | **P2** |
| I-API-01 | Info Disclosure | Medium | High | 7 | **P2** |
| D-AUTH-01 | DoS | High | Medium | 6 | **P2** |
| T-AUTH-02 | Tampering | Low | High | 5 | **P3** |
| R-AUTH-01 | Repudiation | Low | Medium | 4 | **P3** |

### 4.2 Risk Heat Map

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          RISK HEAT MAP                                      │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  IMPACT                                                                     │
│     ▲                                                                       │
│     │                                                                       │
│  Critical │  Medium     │  High       │  CRITICAL   │                      │
│           │  T-AUTH-02  │  I-DB-01    │  S-AUTH-01  │                      │
│           │             │  T-AWARD-01 │  T-DB-01    │                      │
│           │             │             │  E-AUTH-01  │                      │
│     ──────┼─────────────┼─────────────┼─────────────┤                      │
│  High     │  Low        │  Medium     │  High       │                      │
│           │  R-AWARD-01 │  I-API-01   │             │                      │
│           │             │             │             │                      │
│     ──────┼─────────────┼─────────────┼─────────────┤                      │
│  Medium   │  Low        │  Medium     │  Medium     │                      │
│           │  R-AUTH-01  │  D-DB-02    │  D-AUTH-01  │                      │
│           │             │             │             │                      │
│     ──────┼─────────────┼─────────────┼─────────────┤                      │
│  Low      │  Minimal    │  Low        │  Low        │                      │
│           │             │             │             │                      │
│           └─────────────┴─────────────┴─────────────┴────▶ LIKELIHOOD      │
│                Low          Medium         High                             │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 5. Mitigation Controls

### 5.1 Control Categories

| **Control Type** | **Description** | **Examples** |
|------------------|-----------------|--------------|
| **Preventive** | Stop threats before they occur | Input validation, MFA, encryption |
| **Detective** | Identify threats when they occur | Logging, monitoring, IDS |
| **Corrective** | Respond to and fix threats | Incident response, patching |
| **Deterrent** | Discourage threat actors | Security warnings, legal notices |
| **Compensating** | Alternative controls when primary unavailable | Manual reviews, redundancy |

### 5.2 Mitigation Matrix

| **Threat ID** | **Primary Mitigation** | **Secondary Mitigation** | **Detection** | **Response** |
|---------------|------------------------|--------------------------|---------------|--------------|
| S-AUTH-01 | Rate limiting, Account lockout | CAPTCHA, IP blocking | Failed login monitoring | Account freeze |
| S-AUTH-02 | Strong password policy | MFA, Password breach check | Brute force detection | IP ban |
| S-AUTH-04 | MFA, Security training | Email authentication | Login anomaly detection | Session invalidation |
| T-DB-01 | Parameterized queries | WAF, Input validation | SQL injection detection | Query blocking |
| T-AWARD-01 | Audit logging, Checksums | Approval workflow | Change monitoring | Data restoration |
| I-DB-01 | Encryption at rest | Access controls | Data access logging | Breach notification |
| I-API-01 | Object authorization | UUID identifiers | Access pattern analysis | Rate limiting |
| D-AUTH-01 | Rate limiting | Auto-scaling | Traffic monitoring | Traffic filtering |
| E-AUTH-01 | Token signature verification | Role validation | Privilege monitoring | Token revocation |

### 5.3 Control Implementation Details

#### 5.3.1 Spoofing Mitigations

```java
// Multi-Factor Authentication Implementation
@Service
public class MfaService {
    
    public MfaChallenge initiateMfaChallenge(User user, AuthenticationContext context) {
        // Risk-based MFA determination
        RiskLevel risk = riskAssessmentService.assessLoginRisk(user, context);
        
        if (risk == RiskLevel.HIGH) {
            // Require hardware key for high-risk logins
            return createHardwareKeyChallenge(user);
        } else if (risk == RiskLevel.MEDIUM) {
            // TOTP for medium risk
            return createTotpChallenge(user);
        } else {
            // Email/SMS for low risk
            return createEmailChallenge(user);
        }
    }
    
    public boolean verifyMfa(String userId, String challengeId, String response) {
        MfaChallenge challenge = challengeRepository.findById(challengeId)
            .orElseThrow(() -> new InvalidChallengeException("Challenge not found"));
        
        if (challenge.isExpired()) {
            auditService.logFailedMfa(userId, "Challenge expired");
            throw new ExpiredChallengeException("MFA challenge has expired");
        }
        
        boolean verified = switch (challenge.getType()) {
            case TOTP -> totpValidator.validate(challenge.getSecret(), response);
            case EMAIL, SMS -> challenge.getCode().equals(response);
            case HARDWARE_KEY -> fido2Service.verifyAssertion(challenge, response);
        };
        
        if (!verified) {
            auditService.logFailedMfa(userId, "Invalid response");
        }
        
        return verified;
    }
}
```

#### 5.3.2 Tampering Mitigations

```java
// Data Integrity Verification
@Service
public class DataIntegrityService {
    
    @Transactional
    public Award saveAward(Award award) {
        // Calculate checksum before save
        String checksum = calculateChecksum(award);
        award.setIntegrityChecksum(checksum);
        
        // Save with optimistic locking
        Award saved = awardRepository.save(award);
        
        // Log change with checksum
        auditService.logDataChange(
            AuditAction.AWARD_MODIFIED,
            award.getId(),
            checksum,
            SecurityContextHolder.getContext().getAuthentication()
        );
        
        return saved;
    }
    
    public boolean verifyIntegrity(Award award) {
        String currentChecksum = calculateChecksum(award);
        return currentChecksum.equals(award.getIntegrityChecksum());
    }
    
    private String calculateChecksum(Award award) {
        String dataToHash = award.getTitle() + award.getDate() + 
                          award.getUserId() + award.getStatus();
        return DigestUtils.sha256Hex(dataToHash);
    }
}
```

#### 5.3.3 Information Disclosure Mitigations

```java
// Field-Level Encryption for PII
@Entity
@Table(name = "users")
public class User {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "email_address")
    @Convert(converter = EncryptedStringConverter.class)
    private String emailAddress;  // Encrypted at rest
    
    @Column(name = "phone_number")
    @Convert(converter = EncryptedStringConverter.class)
    private String phoneNumber;  // Encrypted at rest
    
    // Public fields - no encryption needed
    @Column(name = "display_name")
    private String displayName;
}

@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {
    
    @Autowired
    private EncryptionService encryptionService;
    
    @Override
    public String convertToDatabaseColumn(String attribute) {
        if (attribute == null) return null;
        return encryptionService.encrypt(attribute);
    }
    
    @Override
    public String convertToEntityAttribute(String dbData) {
        if (dbData == null) return null;
        return encryptionService.decrypt(dbData);
    }
}
```

#### 5.3.4 DoS Mitigations

```java
// Rate Limiting Configuration
@Configuration
public class RateLimitingConfig {
    
    @Bean
    public RateLimiter authenticationRateLimiter() {
        return RateLimiter.builder()
            .limitForPeriod(5)  // 5 requests
            .limitRefreshPeriod(Duration.ofMinutes(1))  // per minute
            .timeoutDuration(Duration.ofSeconds(1))
            .build();
    }
    
    @Bean
    public RateLimiter apiRateLimiter() {
        return RateLimiter.builder()
            .limitForPeriod(100)  // 100 requests
            .limitRefreshPeriod(Duration.ofMinutes(1))  // per minute
            .timeoutDuration(Duration.ofSeconds(5))
            .build();
    }
}

@Aspect
@Component
public class RateLimitingAspect {
    
    @Around("@annotation(RateLimited)")
    public Object rateLimit(ProceedingJoinPoint joinPoint) throws Throwable {
        String key = extractRateLimitKey(joinPoint);
        
        if (!rateLimiter.acquirePermission(key)) {
            auditService.logRateLimitExceeded(key);
            throw new TooManyRequestsException("Rate limit exceeded");
        }
        
        return joinPoint.proceed();
    }
}
```

#### 5.3.5 Elevation of Privilege Mitigations

```java
// Method-Level Authorization
@Service
public class AwardApprovalService {
    
    @PreAuthorize("hasRole('DEAN') or hasRole('RECTOR')")
    public void approveAward(Long awardId) {
        Award award = awardRepository.findById(awardId)
            .orElseThrow(() -> new NotFoundException("Award not found"));
        
        User currentUser = getCurrentUser();
        
        // Prevent self-approval
        if (award.getSubmitterId().equals(currentUser.getId())) {
            auditService.logSecurityViolation(
                "Self-approval attempt", 
                currentUser.getId(), 
                awardId
            );
            throw new SecurityException("Cannot approve own award submission");
        }
        
        // Verify authority level matches award category
        if (!hasAuthorityForCategory(currentUser, award.getCategory())) {
            throw new AccessDeniedException("Insufficient authority for this category");
        }
        
        // Process approval
        award.setStatus(AwardStatus.APPROVED);
        award.setApprovedBy(currentUser.getId());
        award.setApprovedAt(Instant.now());
        
        awardRepository.save(award);
        auditService.logApproval(award, currentUser);
    }
}
```

---

## 6. Threat Monitoring & Detection

### 6.1 Security Monitoring Rules

| **Rule ID** | **Threat Detected** | **Detection Logic** | **Alert Severity** |
|-------------|---------------------|---------------------|-------------------|
| SEC-001 | Brute force attack | >10 failed logins in 5 min from same IP | High |
| SEC-002 | Credential stuffing | >100 unique user login attempts from same IP | Critical |
| SEC-003 | Privilege escalation | Role change without proper approval | Critical |
| SEC-004 | Data exfiltration | >1000 records accessed in 1 hour by single user | High |
| SEC-005 | SQL injection attempt | SQL keywords in input parameters | Medium |
| SEC-006 | Token replay | Same token used from different IPs | High |
| SEC-007 | Unusual access pattern | Access outside normal hours/location | Medium |
| SEC-008 | Mass deletion attempt | >10 delete operations in 1 minute | Critical |

### 6.2 Detection Implementation

```yaml
# Elasticsearch Security Rules
security_rules:
  - name: "Brute Force Detection"
    type: "threshold"
    index: "audit-logs-*"
    query: "action:LOGIN_FAILED"
    group_by: "source_ip"
    threshold: 10
    time_window: "5m"
    severity: "high"
    actions:
      - type: "alert"
        channel: "security-team"
      - type: "block_ip"
        duration: "1h"
        
  - name: "Data Exfiltration Detection"
    type: "threshold"
    index: "audit-logs-*"
    query: "action:DATA_ACCESS AND entity_type:users"
    group_by: "user_id"
    threshold: 1000
    time_window: "1h"
    severity: "high"
    actions:
      - type: "alert"
        channel: "security-team"
      - type: "suspend_session"
```

---

## 7. Residual Risk Assessment

### 7.1 Post-Mitigation Risk Levels

| **Threat ID** | **Initial Risk** | **Mitigations Applied** | **Residual Risk** | **Acceptable** |
|---------------|------------------|-------------------------|-------------------|----------------|
| S-AUTH-01 | High (9) | MFA, Rate limiting, Account lockout | Low (3) | ✅ Yes |
| T-DB-01 | High (8) | Parameterized queries, WAF | Very Low (2) | ✅ Yes |
| I-DB-01 | High (7) | Encryption, Access controls | Low (3) | ✅ Yes |
| E-AUTH-01 | High (8) | Token signing, Role validation | Low (3) | ✅ Yes |
| I-API-01 | Medium (7) | Authorization, UUIDs | Low (4) | ✅ Yes |

### 7.2 Risk Acceptance Criteria

| **Risk Level** | **Score Range** | **Acceptance Authority** | **Review Frequency** |
|----------------|-----------------|-------------------------|---------------------|
| Very Low | 1-2 | Security Team | Annual |
| Low | 3-4 | Security Manager | Quarterly |
| Medium | 5-6 | CISO / Project Sponsor | Monthly |
| High | 7-8 | Executive Management | Immediate escalation |
| Critical | 9-10 | Not Acceptable | Must be mitigated |

---

## 8. Threat Model Maintenance

### 8.1 Review Schedule

| **Trigger** | **Review Type** | **Scope** | **Responsible** |
|-------------|-----------------|-----------|-----------------|
| New feature release | Incremental | Affected components | Development Team |
| Security incident | Targeted | Incident-related components | Security Team |
| Annual schedule | Full | Complete system | Security Team |
| Major architecture change | Full | Complete system | Architecture Board |
| New threat intelligence | Targeted | Relevant threats | Security Team |

### 8.2 Threat Model Update Process

1. **Identify Change** - Document system changes or new intelligence
2. **Update Assets** - Revise asset inventory if needed
3. **Analyze Threats** - Apply STRIDE to new/changed components
4. **Assess Risks** - Score new threats
5. **Define Mitigations** - Identify controls for new threats
6. **Update Documentation** - Revise this threat model
7. **Validate Controls** - Test mitigation effectiveness
8. **Communicate Changes** - Notify stakeholders

---

## Related Documents

- **Phase 10**: [Security Architecture](./SECURITY_ARCHITECTURE.md)
- **Phase 10**: [Authentication & Authorization](./AUTHENTICATION_AUTHORIZATION.md)
- **Phase 10**: [Privacy by Design](./PRIVACY_BY_DESIGN.md)
- **Phase 6**: [Security Framework](../compliance/SECURITY_FRAMEWORK.md)

---

*Document Version: 1.0*  
*Classification: Internal*  
*Phase: 10 - Security Architecture & Privacy Design*  
*Author: Stefan Kostyk*

