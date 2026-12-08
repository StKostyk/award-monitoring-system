# Data Governance Framework: Award Monitoring & Tracking System

**Project**: Award Monitoring & Tracking System for Ukrainian Universities  
**Context**: Solo Developer Portfolio Project (Free/Open Source)  
**Framework Version**: 1.0  
**Effective Date**: August 2025  
**Data Protection Officer**: Stefan Kostyk (Solo Developer)  
**Regulatory Scope**: GDPR, Ukrainian Data Protection Laws

---

## Executive Summary

This Data Governance Framework establishes comprehensive policies and procedures for data management within the Award Monitoring & Tracking System. The framework ensures GDPR compliance, implements privacy-by-design principles, and provides clear guidelines for data classification, handling, retention, and access control.

**Key Framework Components**:
- **Data Classification**: 4-tier classification system aligned with university security requirements
- **Retention Policies**: GDPR-compliant automated data lifecycle management
- **Access Controls**: Role-based access with principle of least privilege
- **Privacy Controls**: Built-in consent management and data subject rights

---

## 1. Data Classification

### **1.1 Classification Levels**

| **Classification** | **Definition** | **Examples** | **Access Level** | **Retention** |
|-------------------|----------------|--------------|------------------|---------------|
| **Public** | Information approved for public disclosure | Published awards, public profiles, achievement records | Anyone, no sign-in required | Permanent |
| **Internal** | Information for internal university use | Department structures, workflow states, system configurations | Authenticated users | 7 years |
| **Confidential** | Sensitive information requiring protection | Personal contact details, consent records, audit logs | Authorized roles only | User-controlled/3-7 years |
| **Restricted** | Highly sensitive requiring special handling | Scanned certificates, assessment documents, appeals | Specific permissions | User-defined (1-10 years) |

As built (Feature 4.3): an award is **Public** only when its owner chose «Показувати публічно» for the approved award
(`awards.visibility = PUBLIC`) or it is an approved unit award; it is then readable without an account through
`GET /api/v1/public/achievements`. «Показувати колегам» makes it **Internal** (signed-in users); every other award
stays with its owner and the reviewers whose scope covers it. The public projection carries the name, department,
titles, descriptions, category, awarding organisation, date, link and verification mark, never the e-mail address,
documents, reviewers or comments.

### **1.2 Data Category Mapping**

```yaml
# Data Classification Schema
award_data:
  classification: Public
  categories:
    - award_title: Public
    - recipient_name: Public  
    - institution: Public
    - award_date: Public
    - award_type: Public
    - verification_status: Public

user_data:
  classification: Internal/Confidential
  categories:
    - basic_profile: Internal
    - contact_information: Confidential
    - consent_records: Confidential
    - activity_logs: Confidential

document_data:
  classification: Restricted
  categories:
    - scanned_certificates: Restricted
    - supporting_documents: Restricted
    - assessment_notes: Restricted
    - appeal_documents: Restricted

system_data:
  classification: Internal/Confidential
  categories:
    - application_logs: Internal
    - security_logs: Confidential
    - backup_data: Confidential
    - configuration_data: Internal
```

### **1.3 Data Handling Procedures**

| **Classification** | **Storage Requirements** | **Transmission** | **Processing** | **Disposal** |
|-------------------|-------------------------|------------------|----------------|--------------|
| **Public** | Standard encryption at rest | HTTPS/TLS 1.3 | No restrictions | Safe deletion after retntion |
| **Internal** | AES-256 encryption | HTTPS + authentication | Authorized users only | Secure wiping |
| **Confidential** | AES-256 + access logging | Encrypted + audit trail | Role-based access | Certified destruction |
| **Restricted** | AES-256 + key management | End-to-end encryption | Explicit permission | Cryptographic erasure |

---

## 2. Retention Policies

### **2.1 Data Retention Matrix**

| **Data Category** | **Legal Basis** | **Retention Period** | **Auto-Delete** | **User Control** |
|-------------------|-----------------|---------------------|-----------------|------------------|
| **Award Records** | Public Task | Permanent (public record) | No | Read-only after employment |
| **Employee Profiles** | Public Task | 7 years after the account became `RETIRED` or `MEMORIAL` (`app.retention.former-staff`, 6.2.3); then erased as in 6.1.5, approved awards kept `PRIVATE` | Yes | Profile visibility control |
| **Contact Information** | Consent | User-controlled | No | Full user control |
| **Scanned Documents** | Public Task | With the award; deleted with the award or the account (6.1.5) | Yes | Delete with the award |
| **Consent Records** | Legal Obligation | 7 years from the withdrawal of the `ANALYTICS` consent (the whole chain), or from the erasure of the account (`app.retention.consent-records`, 6.2.3); acknowledgements of a living account stay | Yes | View-only for users |
| **Unverified Registrations** | Public Task | 30 days after registration or the last verification link (`app.retention.pending-accounts`, 6.2.3); then erased as in 6.1.5 | Yes | Verify or re-register |
| **Notifications** | Public Task | 365 days from sending (`app.retention.notifications`) | Yes | No user control |
| **One-time Tokens** | Public Task | 30 days after use or expiry (`app.retention.one-time-tokens`) | Yes | No user control |
| **Authorizations** | Public Task | 1 day after the last expiry (`app.retention.authorizations`) | Yes | Sign out |
| **Known Devices** | Public Task | 2 years after last use (`app.retention.devices`) | Yes | "This was not me" removes all |
| **System Logs** | Public Task | Application log files 30 days / 1 GB (logback); container logs per the Epic 9 runbook; the database keeps none | Yes | No user control |
| **Audit Trails** | Legal Obligation | 7 years after the end of the month, by whole monthly partitions (`app.retention.audit-logs`, 6.2.3) | Yes | No user control |

The periods of one-time tokens, authorizations, devices and unverified registrations are assumptions of Feature 6.2 (no regulation names them); each is a property and can be changed without a release.

### **2.2 Automated Retention Implementation**

The nightly retention job (Feature 6.2, story 6.2.1) applies every retention policy:

- **Schedule.** `app.retention.cron`, default `0 0 4 * * *` in `Europe/Kyiv`, after the 02:30 erasure run. A session advisory lock keeps one run at a time; a start while another run works is skipped with a log line.
- **Run record.** Each run is a `retention_runs` row (DATA_DICTIONARY §4.5). A row left `RUNNING` by a stop is marked `INTERRUPTED` by the next run; `results` is saved after each policy.
- **Policies.** Beans implementing `common.retention.RetentionPolicy` (`key`, `order`, `action`, `period`, `apply`), run in their order:

| Order | Key | Module | Action | Period (property) |
|-------|-----|--------|--------|-------------------|
| 10 | `notifications` | notification | delete rows whose `expires_at` has passed | `app.retention.notifications` P365D, written into `expires_at` at sending |
| 20 | `one-time-tokens` | auth | delete rows used or expired before the period | `app.retention.one-time-tokens` P30D |
| 30 | `authorizations` | auth | delete rows whose every expiry is null or before the period | `app.retention.authorizations` P1D |
| 40 | `devices` | auth | delete rows last used before the period | `app.retention.devices` P730D |
| 50 | `pending-accounts` | gdpr | file a `RETENTION` erasure request, due at once, for `PENDING` accounts created before the period and without a verification link since | `app.retention.pending-accounts` P30D |
| 60 | `former-staff` | gdpr | file a `RETENTION` erasure request for `RETIRED` and `MEMORIAL` accounts whose status changed before the period | `app.retention.former-staff` P7Y |
| 70 | `consent-records` | gdpr | delete withdrawn `ANALYTICS` chains and the records of accounts erased before the period (`fn_purge_consent_records`) | `app.retention.consent-records` P7Y |
| 80 | `audit-partitions` | audit | create the monthly partitions from the current month ahead | `app.retention.audit-partitions-ahead` 3 |
| 90 | `audit-logs` | audit | detach and drop monthly partitions that ended before the period (`fn_drop_expired_audit_partitions`) | `app.retention.audit-logs` P7Y |

- **Batches.** A policy changes at most `app.retention.batch-size` (default 1000) rows per transaction and repeats until a batch is short, so a large backlog never locks a table for long and a failure keeps the committed batches.
- **Failures.** A policy that throws is recorded with `failed` and the exception class only (no message, which could name a person); the other policies still run and the run ends `PARTIAL`.
- **Legal holds.** The set of people under an active hold is read once at the start and given to every policy. The technical rows above go regardless of a hold, since they prove nothing a hold protects; accounts, consent records and audit partitions stay for held people and are counted as `held`.
- **Accounts.** The two account policies only file requests; the 02:30 erasure run carries them out the next night through the one erasure path of §2.3, with its holds, last-administrator check, rollback and audit redaction, but without any mail. Under the row locks it cancels a request whose account was verified, renewed or returned to service meanwhile.
- **Report.** The run row, the audit row `RETENTION_RUN_COMPLETED` (status and counts, no actor), the metrics `award_retention_runs_total{outcome}` and `award_retention_rows_total{policy}`, and, only for a `PARTIAL` or `INTERRUPTED` run, one mail to the active data protection officers naming the run, the failed policies and the compliance page.

### **2.3 Data Deletion Procedures**

Erasure of an account (Art. 17) as built in Feature 6.1 (stories 6.1.4 and 6.1.5):

1. **Request.** The person confirms with their password in the privacy centre; an `erasure_requests` row is
   `PENDING` with `scheduled_for` 30 days later (`APP_ERASURE_GRACE_PERIOD`). Refused while a legal hold is
   active or for the only system administrator. The account stays usable and the request can be cancelled.
2. **Warning.** The nightly job (02:30 Kyiv) mails a reminder seven days before the date
   (`APP_ERASURE_WARNING_BEFORE`).
3. **Execution.** At the first nightly run after the date, each due request is locked (`FOR UPDATE SKIP LOCKED`)
   and erased in one transaction. A legal hold placed meanwhile postpones it (`postponed_at`, one mail, audit
   `ERASURE_POSTPONED`); so does being the only system administrator by then (audit only). Otherwise every
   module's erasure contributor runs in order (ADR-022):
   - sign-in material: one-time tokens, devices, OAuth authorizations; sessions and access tokens end;
   - current and future roles and open delegations end, audited with the reason `erasure`, without messages;
   - documents of the person's awards are deleted (stored objects after the commit);
   - the person's notifications, preferences and undelivered events are deleted; their names in related
     notifications of others become the pseudonym;
   - approved awards stay as `PRIVATE` records under the pseudonym; every other award goes with its request,
     decisions and versions; review claims return to the queue; decisions on others' awards stay;
   - consent records stay without IP address and user agent;
   - the account row stays with `account_status` `DELETED`, the pseudonym `Erased #<id>`, the address
     `erased-<id>@erased.invalid` and an unknown password, so the address can register again.
4. **Audit.** `ERASURE_COMPLETED` records the counts; `fn_redact_audit_subject` then redacts the person's values
   in the trail and records `AUDIT_REDACTED` (ADR-024). Rows, actions and times stay.
5. **Confirmation.** After the commit, a mail goes to the address captured before the scrub. A failure anywhere
   rolls the erasure back; the request stays pending and the next run retries
   (`award_erasure_runs_total{outcome}`).

`legal_holds` and `erasure_requests` rows stay as the record of the obligation and the request.

---

## 3. Access Controls

### **3.1 Role-Based Access Control (RBAC)**

| **Role** | **Data Access** | **Permissions** | **Classification Limits** |
|----------|-----------------|-----------------|---------------------------|
| **Authenticated User** | Own data + public | View/edit own profile, submit awards | Public + own Internal/Confidential |
| **Faculty Admin** | Faculty data | Approve faculty awards, manage users | Public + Internal + Confidential |
| **System Admin** | All system data | Full system management | All classifications |
| **GDPR Officer** | Compliance data | Data subject rights, audit access | All for compliance purposes |

### **3.2 Access Control Implementation**

```java
// Spring Security Configuration
@Configuration
@EnableMethodSecurity
public class DataGovernanceSecurityConfig {
    
    @PreAuthorize("hasRole('SYSTEM_ADMIN') or (hasRole('USER') and #userId == authentication.principal.id)")
    public UserProfile getUserProfile(Long userId) {
        return userService.getProfile(userId);
    }
    
    @PreAuthorize("@dataClassificationService.canAccess(authentication, #documentId)")
    public Document getDocument(Long documentId) {
        return documentService.getDocument(documentId);
    }
    
    @PostAuthorize("@dataClassificationService.filterSensitiveData(returnObject, authentication)")
    public List<Award> getAwards(AwardSearchCriteria criteria) {
        return awardService.searchAwards(criteria);
    }
}

@Service
public class DataClassificationService {
    
    public boolean canAccess(Authentication auth, Long documentId) {
        Document doc = documentRepository.findById(documentId);
        DataClassification classification = doc.getClassification();
        
        return switch (classification) {
            case PUBLIC -> true;
            case INTERNAL -> auth.isAuthenticated();
            case CONFIDENTIAL -> hasConfidentialAccess(auth, doc);
            case RESTRICTED -> hasRestrictedAccess(auth, doc);
        };
    }
    
    private boolean hasConfidentialAccess(Authentication auth, Document doc) {
        // Check if user is owner, department admin, or has specific permission
        return isDocumentOwner(auth, doc) || 
               hasRole(auth, "DEPARTMENT_ADMIN") ||
               hasSpecificPermission(auth, doc);
    }
}
```

---

## 4. Privacy Impact Assessment Framework

### **4.1 Data Collection Justification**

| **Data Type** | **Collection Purpose** | **Legal Basis** | **Necessity Assessment** |
|---------------|------------------------|-----------------|--------------------------|
| **Employee Names** | Award recognition and transparency | Public Task | Necessary - core functionality |
| **Faculty Information** | Award categorization and approval workflow | Public Task | Necessary - business process |
| **Contact Details** | System notifications and communication | Consent | Optional - user preference |
| **Scanned Certificates** | Award verification and authenticity | Public Task | Optional - enhanced verification |
| **Activity Logs** | Security monitoring and audit compliance | Public Task | Necessary - security/compliance |

### **4.2 Processing Lawfulness Matrix**

```yaml
# GDPR Article 6 Lawful Basis Assessment
lawful_basis_assessment:
  public_task:   # Art. 6(1)(e); Art. 11 of the Law of Ukraine "On Personal Data Protection"
    purposes:
      - Award recording, review and verification
      - Academic achievement recognition and accounting
      - Institutional reporting
    necessity_test:
      task: Recognition and accounting of staff achievements by a higher education institution
      necessity: High - core mission alignment
      impact_on_rights: Low - visibility is a per-award opt-in, rankings name a person only with consent
      safeguards: Right to object (Art. 21(1)), anonymization on erasure, consent for naming in analytics
      
  consent:
    purposes:
      - Marketing communications
      - Enhanced document processing
      - Analytics and usage tracking
    requirements:
      - Freely given
      - Specific and informed
      - Withdrawable
      - Granular consent options
      
  legal_obligation:
    purposes:
      - Audit trail maintenance
      - Breach notification
      - Regulatory reporting
    sources:
      - GDPR compliance requirements
      - Ukrainian data protection laws
      - University audit policies
```

### **4.3 Data Subject Rights Implementation**

| **Right (GDPR Article)** | **Implementation** | **Response Time** | **Automation Level** |
|--------------------------|-------------------|-------------------|----------------------|
| **Information (13-14)** | Privacy policy, consent forms | Immediate | Fully automated |
| **Access (15)** | Self-service data export | 1 month | Fully automated |
| **Rectification (16)** | Profile editing interface | Immediate | Fully automated |
| **Erasure (17)** | Account deletion workflow | 1 month | Semi-automated |
| **Restrict Processing (18)** | Account suspension options | 1-3 days | Semi-automated |
| **Data Portability (20)** | JSON/CSV export functionality | 1 month | Fully automated |
| **Object (21)** | Opt-out mechanisms | Immediate | Fully automated |

**Implementation notes (Feature 1.3, September 2026)**:
- Rectification (Art. 16): the `/profile` page corrects first and last name at once; the sign-in address changes after confirmation from the new mailbox. Every change is audited by the application (`PROFILE_UPDATED` with the old and new values of the changed fields only, `EMAIL_CHANGE_REQUESTED`, `EMAIL_CHANGED`), with IP and correlation id, in addition to the trigger row.
- Audit minimisation: since V022 the audit trigger leaves `password_hash` out of the snapshots of `users` rows, so the seven-year trail keeps no credential material from then on. Rows written before V022 keep the hashes they captured; audit rows are immutable, and whether to purge those values is decided at the end of Epic 1 (thesis sync).

### **4.4 Cross-Border Transfer Mechanisms**

```yaml
# International Data Transfer Framework
transfer_mechanisms:
  ukraine_to_eu:
    mechanism: Adequacy Decision (if available) or Standard Contractual Clauses
    assessment: Ukraine working toward GDPR adequacy
    safeguards: Encryption in transit, access logging
    
  cloud_providers:
    aws_eu:
      mechanism: Standard Contractual Clauses
      data_localization: EU regions only
      processor_certification: SOC 2, ISO 27001
      
    azure_eu:
      mechanism: Standard Contractual Clauses  
      data_localization: EU regions only
      processor_certification: SOC 2, ISO 27001
      
  data_minimization:
    principles:
      - Collect only necessary data
      - Process in jurisdiction of origin when possible
      - Implement data residency controls
      - Regular data mapping and flow analysis
```

---

## 5. Governance Implementation

### **5.1 Data Governance Roles & Responsibilities**

| **Role** | **Responsibilities** | **Authority** | **Reporting** |
|----------|---------------------|---------------|---------------|
| **Data Protection Officer** | GDPR compliance, privacy policies, breach response | Policy approval, audit authority | Rector, Legal Team |
| **Data Owner** | Data accuracy, access approval, retention decisions | Business rules, user access | Department Head |
| **Data Steward** | Daily data management, quality assurance | Operational procedures | Data Owner |
| **System Administrator** | Technical implementation, security controls | System configuration | IT Manager |

### **5.2 Compliance Monitoring & Reporting**

```java
// Compliance Monitoring Service
@Service
public class ComplianceMonitoringService {
    
    @Scheduled(cron = "0 0 1 * * ?") // Daily compliance check
    public void generateComplianceReport() {
        ComplianceReport report = ComplianceReport.builder()
            .reportDate(LocalDate.now())
            .dataClassificationAudit(auditDataClassification())
            .retentionComplianceCheck(checkRetentionCompliance())
            .accessControlAudit(auditAccessControls())
            .consentValidityCheck(validateConsents())
            .privacyRightsStatus(checkPrivacyRightsRequests())
            .build();
            
        if (report.hasViolations()) {
            alertComplianceOfficer(report);
        }
        
        complianceReportRepository.save(report);
    }
    
    private DataClassificationAudit auditDataClassification() {
        // Verify all data has proper classification
        List<UnclassifiedData> unclassified = dataRepository.findUnclassifiedData();
        
        return DataClassificationAudit.builder()
            .totalRecords(dataRepository.count())
            .classifiedRecords(dataRepository.countClassified())
            .unclassifiedRecords(unclassified.size())
            .compliancePercentage(calculateCompliancePercentage())
            .build();
    }
}
```

### **5.3 Data Governance Metrics**

| **Metric** | **Target** | **Measurement** | **Frequency** |
|------------|------------|-----------------|---------------|
| **Data Classification Coverage** | 100% | Classified records / Total records | Daily |
| **Retention Policy Compliance** | 95% | Compliant deletions / Required deletions | Weekly |
| **Access Control Violations** | 0 | Unauthorized access attempts | Real-time |
| **Privacy Rights Response Time** | <30 days | Average response time to requests | Monthly |
| **Consent Validity Rate** | 90% | Valid consents / Total consents | Monthly |

---

## 6. Implementation Timeline

### **6.1 Data Governance Implementation Phases**

| **Phase** | **Duration** | **Deliverables** | **Success Criteria** |
|-----------|--------------|------------------|----------------------|
| **Phase 1: Foundation** | Month 1 | Data classification, basic policies | 100% data classified |
| **Phase 2: Automation** | Month 2 | Retention automation, access controls | Automated retention processing |
| **Phase 3: Monitoring** | Month 3 | Compliance monitoring, reporting | Daily compliance reports |
| **Phase 4: Optimization** | Month 4 | Performance tuning, user training | >95% compliance metrics |

### **6.2 Training & Awareness**

```markdown
# Data Governance Training Plan

## Role-Based Training
- **All Users**: Data classification basics, privacy rights
- **Administrators**: Access control management, retention policies  
- **Compliance Officer**: GDPR requirements, audit procedures
- **Developers**: Privacy by design, secure coding practices

## Training Materials
- Interactive e-learning modules
- Quick reference guides
- Video tutorials
- Compliance checklists

## Assessment & Certification
- Knowledge assessments for each role
- Annual recertification requirements
- Compliance competency tracking
```

---

## 7. Review & Updates

### **7.1 Framework Maintenance**

- **Quarterly Review**: Policy updates, regulatory changes
- **Annual Assessment**: Complete framework evaluation
- **Incident-Driven Updates**: Response to breaches or violations
- **Regulatory Updates**: Adaptation to new legal requirements

### **7.2 Version Control**

| **Version** | **Date** | **Changes** | **Approver** |
|-------------|----------|-------------|--------------|
| 1.0 | August 2025 | Initial framework | Stefan Kostyk |
| 1.1 | TBD | Regulatory updates | TBD |

---

*Document Version: 1.0*  
*Classification: Internal*  
*Next Review: November 2025*  
*Data Protection Officer: Stefan Kostyk (Solo Developer)* 