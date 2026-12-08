import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../environments/environment';
import { OrganizationRef } from '../../core/auth/user-profile';
import { LanguageService } from '../../core/i18n/language.service';
import {
  ApprovalLevel,
  AwardRecipient,
  AwardStatus,
  CategoryRef,
  Page,
  RequestStatus,
} from '../awards/awards.service';

/** A person as the review endpoints name them. */
export interface UserRef {
  id: number;
  name: string;
  email: string;
}

/** One open request in the reviewer queue. */
export interface ReviewItem {
  awardId: number;
  requestId: number;
  requestVersion: number;
  title: string | null;
  titleUk: string | null;
  recipient: AwardRecipient;
  owner: UserRef;
  organization: OrganizationRef | null;
  category: CategoryRef | null;
  level: ApprovalLevel;
  status: RequestStatus;
  reviewer: UserRef | null;
  submittedAt: string;
  deadline: string | null;
  overdue: boolean;
  overdueNoticedAt: string | null;
  documentCount: number;
  /** How the submitted fields compare with the recognised document; null without a recognised document. */
  documentCheck: DocumentCheck | null;
  /** The lowest field probability (confidence while the field model is off), 0 to 1; null when not read yet. */
  documentConfidence: number | null;
  /** A document is in the random audit sample: decided on its own, never in a batch. */
  auditSample: boolean;
  delegatedFrom: UserRef | null;
  /** Set by `item()`, null on queue pages and claim responses. */
  canTakeOver: boolean | null;
  /** Set by `item()`: false when the caller's role already covers the next level. */
  canEscalate: boolean | null;
}

/** An award sent back for rework that its owner has not submitted again. */
export interface ReturnedItem {
  awardId: number;
  requestId: number;
  title: string | null;
  titleUk: string | null;
  recipient: AwardRecipient;
  owner: UserRef;
  organization: OrganizationRef | null;
  category: CategoryRef | null;
  level: ApprovalLevel;
  returnedAt: string | null;
  returnedBy: UserRef | null;
  /** Whose delegated role the reviewer acted under, null under an own role. */
  returnedFor: UserRef | null;
  comment: string | null;
  daysWaiting: number;
}

/** A colleague the request can be handed over to. */
export interface ReviewerCandidate extends UserRef {
  delegated: boolean;
}

export type DecisionType = 'APPROVE' | 'REJECT' | 'RETURN' | 'ESCALATE';

/** What a reviewer decides at the current level of a request. */
export interface DecisionRequest {
  decision: DecisionType;
  requestVersion: number;
  comment?: string;
  verified?: boolean;
}

/** The award and its request after a decision; `level` is where the request now waits or was decided. */
export interface DecisionOutcome {
  awardId: number;
  status: AwardStatus;
  requestStatus: RequestStatus;
  level: ApprovalLevel;
  requestVersion: number;
}

/** One award of a batch decision. */
export interface BatchItem {
  awardId: number;
  requestVersion: number;
}

/** The same decision for several awards; each item is decided on its own. */
export interface BatchDecisionRequest {
  decision: DecisionType;
  comment?: string;
  verified?: boolean;
  items: BatchItem[];
}

/** What became of one item: `code` is the problem type slug of a failed item. */
export interface BatchItemResult {
  awardId: number;
  outcome: 'DONE' | 'FAILED';
  code?: string;
  detail?: string;
  status?: AwardStatus;
  level?: ApprovalLevel;
  documentCheck?: DocumentCheck;
}

/** A ready-made reviewer comment in the caller's language. */
export interface ReviewTemplate {
  id: number;
  decision: DecisionType;
  title: string;
  body: string;
}

/** Whose requests the queue shows: the caller's, nobody's or everybody's (null). */
export type ReviewAssignment = 'me' | 'unassigned';

/**
 * The bound on the share of checked awards that match their document and have a wrong field (`epsilon`), holding
 * with probability 1 - `delta`; with `guarantee` `CONDITIONAL` the bound is on the share of wrong awards among the
 * matching ones. `guaranteed` is false while no threshold passed or the field model is off.
 * `matching` gives the share of wrong documents among the matching calibration documents with its exact upper
 * bound at `confidence`; absent while the bound does not hold or no calibration document matches.
 */
export interface RiskBound {
  guaranteed: boolean;
  epsilon: number;
  delta: number;
  guarantee: 'JOINT' | 'CONDITIONAL';
  matching?: MatchingShare | null;
}

/** Wrong documents among the calibration documents at or above the threshold, with an exact upper bound. */
export interface MatchingShare {
  units: number;
  wrong: number;
  share: number;
  upper: number;
  confidence: number;
}

/** The comparison of an award's fields with its recognised document. */
export type DocumentCheck = 'MATCHES' | 'CHECK' | 'PENDING';

/** The fields the document check compares. */
export type CheckedField = 'titleUk' | 'awardingOrganization' | 'awardDate';

/** How one field compares with the best reading of it. */
export type FieldResult = 'MATCH' | 'LOW' | 'DIFFERS' | 'NOT_FOUND';

/** One compared field; `documentId` is the document of the reading, null when no document read the field. */
export interface DocumentCheckField {
  field: CheckedField;
  awardValue: string | null;
  readValue: string | null;
  confidence: number | null;
  /** Calibrated probability that the read value is right; null when not found or the field model is off. */
  probability: number | null;
  threshold: number;
  result: FieldResult;
  documentId: number | null;
  /** A reviewer marked the reading of this field as wrong. */
  flagged: boolean;
}

/** The live comparison of an award's fields with its recognised documents; a draft has no check and no fields. */
export interface DocumentCheckResult {
  awardId: number;
  check: DocumentCheck | null;
  confidence: number | null;
  /** The recipient's surname appears in a read document; null without text or for a unit award. */
  recipientNamed: boolean | null;
  fields: DocumentCheckField[];
}

/** The document check the queue filters by; `NONE` lists requests without one. */
export type DocumentCheckFilter = DocumentCheck | 'NONE';

export const DOCUMENT_CHECK_FILTERS: readonly DocumentCheckFilter[] = [
  'CHECK',
  'PENDING',
  'MATCHES',
  'NONE',
];

/** The queue order: `check` puts requests to check first; null keeps the deadline order. */
export type ReviewOrder = 'check';

export interface ReviewFilters {
  assigned: ReviewAssignment | null;
  level: ApprovalLevel | null;
  organizationId: number | null;
  /** True for requests whose missed deadline the next level was told about; null shows all. */
  noticed: true | null;
  check: DocumentCheckFilter | null;
  order: ReviewOrder | null;
}

/** The working days each faculty level has for a request of the faculty. */
export interface ReviewPeriod {
  organizationId: number;
  workingDays: number | null;
  effectiveWorkingDays: number;
  defaultWorkingDays: number;
  updatable: boolean;
}

export const NO_REVIEW_FILTERS: ReviewFilters = {
  assigned: null,
  level: null,
  organizationId: null,
  noticed: null,
  check: null,
  order: null,
};

/** The reviewer queue and who works on a request. */
@Injectable({ providedIn: 'root' })
export class ReviewsService {
  private readonly http = inject(HttpClient);
  private readonly language = inject(LanguageService);
  private readonly base = `${environment.apiUrl}/awards`;

  list(filters: ReviewFilters, page = 0, size = 20): Observable<Page<ReviewItem>> {
    let params = new HttpParams().set('page', page).set('size', size);
    for (const [name, value] of Object.entries(filters)) {
      if (value !== null) {
        params = params.set(name, String(value));
      }
    }
    return this.http.get<Page<ReviewItem>>(`${environment.apiUrl}/reviews`, { params });
  }

  /** Awards sent back for rework in the caller's scope, the longest waiting first. */
  returned(page = 0, size = 20): Observable<Page<ReturnedItem>> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<Page<ReturnedItem>>(`${environment.apiUrl}/reviews/returned`, { params });
  }

  /** The open request of an award; 404 when the caller may not review it. */
  item(awardId: number): Observable<ReviewItem> {
    return this.http.get<ReviewItem>(this.reviewer(awardId));
  }

  /** Claims the request, or takes it over from its reviewer. */
  claim(awardId: number, requestVersion: number, takeOver = false): Observable<ReviewItem> {
    return this.http.put<ReviewItem>(this.reviewer(awardId), { requestVersion, takeOver });
  }

  handOver(awardId: number, requestVersion: number, reviewerId: number): Observable<ReviewItem> {
    return this.http.put<ReviewItem>(this.reviewer(awardId), { requestVersion, reviewerId });
  }

  release(awardId: number, requestVersion: number): Observable<void> {
    return this.http.delete<void>(this.reviewer(awardId), { params: { requestVersion } });
  }

  /** Approves, rejects, returns or escalates the request, claiming it first when nobody holds it. */
  decide(awardId: number, request: DecisionRequest): Observable<DecisionOutcome> {
    return this.http.post<DecisionOutcome>(`${this.base}/${awardId}/decisions`, request);
  }

  /** Applies one decision to up to 50 awards; answers one result per item in the order sent. */
  decideBatch(request: BatchDecisionRequest): Observable<BatchItemResult[]> {
    return this.http.post<BatchItemResult[]>(`${environment.apiUrl}/reviews/decisions`, request);
  }

  /** The error bound of approving awards that match their documents together (story 3.4.5). */
  riskBound(): Observable<RiskBound> {
    return this.http.get<RiskBound>(`${environment.apiUrl}/ocr/thresholds/bound`);
  }

  /** The comment templates of a decision, in the language the interface shows. */
  templates(decision: DecisionType): Observable<ReviewTemplate[]> {
    return this.http.get<ReviewTemplate[]>(`${environment.apiUrl}/reviews/templates`, {
      params: { decision },
      headers: { 'Accept-Language': this.language.current() },
    });
  }

  /** How the award's fields compare with its recognised documents. */
  documentCheck(awardId: number): Observable<DocumentCheckResult> {
    return this.http.get<DocumentCheckResult>(`${this.base}/${awardId}/document-check`);
  }

  /**
   * Replaces the fields of a document whose reading the caller marks as wrong; an empty list clears them.
   *
   * @param documentId the document
   * @param fields every field of that document marked as wrong
   * @returns the marked fields of the document
   */
  flagFields(documentId: number, fields: CheckedField[]): Observable<{ fields: CheckedField[] }> {
    return this.http.put<{ fields: CheckedField[] }>(
      `${environment.apiUrl}/documents/${documentId}/field-flags`,
      { fields },
    );
  }

  candidates(awardId: number): Observable<ReviewerCandidate[]> {
    return this.http.get<ReviewerCandidate[]>(`${this.base}/${awardId}/reviewers`);
  }

  /** The review period of a faculty. */
  reviewPeriod(facultyId: number): Observable<ReviewPeriod> {
    return this.http.get<ReviewPeriod>(this.period(facultyId));
  }

  /** Sets the review period of a faculty; null restores the default. */
  setReviewPeriod(facultyId: number, workingDays: number | null): Observable<ReviewPeriod> {
    return this.http.put<ReviewPeriod>(this.period(facultyId), { workingDays });
  }

  private period(facultyId: number): string {
    return `${environment.apiUrl}/organizations/${facultyId}/review-period`;
  }

  private reviewer(awardId: number): string {
    return `${this.base}/${awardId}/reviewer`;
  }
}
