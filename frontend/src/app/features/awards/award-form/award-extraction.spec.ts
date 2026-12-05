import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { Observable, of, throwError } from 'rxjs';

import {
  AwardDocument,
  DocumentExtraction,
  DocumentProcessingStatus,
  DocumentsService,
} from '../award-documents/documents.service';
import { DESCRIPTION_LIMIT, ORGANIZATION_LIMIT, TITLE_LIMIT } from '../award-fields';
import {
  ExtractionOutcome,
  POLL_INTERVAL,
  POLL_LIMIT,
  appliesTo,
  awaitExtraction,
  awaitsReading,
  fieldsToFill,
} from './award-extraction';

const SAVED_AT = '2026-11-30T10:00:00Z';
const LATER = '2026-11-30T10:00:20Z';
const EARLIER = '2026-11-30T09:59:00Z';
const TODAY = '2026-11-30';

function extraction(
  status: DocumentProcessingStatus,
  fields: DocumentExtraction['fields'] = {},
): DocumentExtraction {
  return { documentId: 7, status, processedAt: LATER, confidence: 0.8, source: 'OCR', fields };
}

function document(status: DocumentProcessingStatus, processedAt: string | null): AwardDocument {
  return {
    id: 7,
    awardId: 1,
    fileName: 'gramota_2025.pdf',
    type: 'CERTIFICATE',
    mimeType: 'application/pdf',
    size: 1000,
    description: null,
    uploadedAt: SAVED_AT,
    uploadedBy: { id: 1, name: 'Test' },
    shownToColleagues: false,
    processing: { status, processedAt },
  };
}

function serviceAnswering(...answers: Observable<DocumentExtraction>[]): {
  service: DocumentsService;
  calls: () => number;
} {
  let calls = 0;
  const service = {
    extraction: () => answers[Math.min(calls++, answers.length - 1)],
  } as unknown as DocumentsService;
  return { service, calls: () => calls };
}

describe('award extraction', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('ac4_1_polls_every_three_seconds_until_the_reading_ends', () => {
    const title = { value: 'Грамота', confidence: 0.9, needsReview: false };
    const { service, calls } = serviceAnswering(
      of(extraction('PROCESSING')),
      of(extraction('PROCESSING')),
      of(extraction('COMPLETED', { titleUk: title })),
    );
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));

    vi.advanceTimersByTime(POLL_INTERVAL);
    expect(outcomes).toEqual([]);
    vi.advanceTimersByTime(POLL_INTERVAL);

    expect(calls()).toBe(3);
    expect(outcomes).toEqual([{ kind: 'found', fields: { titleUk: title }, processedAt: LATER }]);
    vi.advanceTimersByTime(POLL_INTERVAL * 5);
    expect(calls()).toBe(3);
  });

  it('ac4_1_takes_manual_review_as_a_result', () => {
    const date = { value: '2025-05-01', confidence: 0.5, needsReview: true };
    const { service } = serviceAnswering(of(extraction('MANUAL_REVIEW', { awardDate: date })));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(0);
    expect(outcomes[0]).toEqual({ kind: 'found', fields: { awardDate: date }, processedAt: LATER });
  });

  it.each(['FAILED', 'SKIPPED'] as const)('ac4_3_ends_as_failed_on_%s', (status) => {
    const { service } = serviceAnswering(of(extraction(status)));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(0);
    expect(outcomes).toEqual([{ kind: 'failed' }]);
  });

  it('ac4_3_ends_as_failed_when_nothing_was_found', () => {
    const { service } = serviceAnswering(of(extraction('COMPLETED')));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(0);
    expect(outcomes).toEqual([{ kind: 'failed' }]);
  });

  it('ac4_3_gives_up_after_ninety_seconds_and_stops_polling', () => {
    const { service, calls } = serviceAnswering(of(extraction('PROCESSING')));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));

    vi.advanceTimersByTime(POLL_LIMIT - 1);
    expect(outcomes).toEqual([]);
    vi.advanceTimersByTime(1);
    expect(outcomes).toEqual([{ kind: 'failed' }]);
    const polled = calls();
    vi.advanceTimersByTime(POLL_INTERVAL * 3);
    expect(calls()).toBe(polled);
  });

  it.each([HttpStatusCode.NotFound, HttpStatusCode.Forbidden, HttpStatusCode.Unauthorized])(
    'stops_without_a_failure_on_%s',
    (status) => {
      const { service, calls } = serviceAnswering(
        throwError(() => new HttpErrorResponse({ status })),
      );
      const outcomes: ExtractionOutcome[] = [];
      awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
      vi.advanceTimersByTime(POLL_INTERVAL * 2);
      expect(outcomes).toEqual([{ kind: 'gone' }]);
      expect(calls()).toBe(1);
    },
  );

  it('takes_a_verified_reading_as_a_result', () => {
    const title = { value: 'Грамота', confidence: 0.9, needsReview: false };
    const { service } = serviceAnswering(of(extraction('VERIFIED', { titleUk: title })));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(0);
    expect(outcomes[0]?.kind).toBe('found');
  });

  it('leaves_out_values_the_fields_would_refuse', () => {
    const field = (value: string) => ({ value, confidence: 0.9, needsReview: false });
    const empty = { titleUk: '', awardingOrganization: '', awardDate: '', descriptionUk: '' };
    const refused = fieldsToFill(
      {
        titleUk: field('Г'.repeat(TITLE_LIMIT + 1)),
        awardingOrganization: field('О'.repeat(ORGANIZATION_LIMIT + 1)),
        awardDate: field('2026-12-01'),
        descriptionUk: field('О'.repeat(DESCRIPTION_LIMIT + 1)),
      },
      empty,
      [],
      TODAY,
    );
    expect(refused).toEqual([]);
    expect(fieldsToFill({ awardDate: field('2025-02-30x') }, empty, [], TODAY)).toEqual([]);
    expect(fieldsToFill({ awardDate: field(TODAY) }, empty, [], TODAY)).toHaveLength(1);
  });

  it('stops_without_a_failure_when_the_document_is_gone', () => {
    const gone = new HttpErrorResponse({ status: HttpStatusCode.NotFound });
    const { service } = serviceAnswering(throwError(() => gone));
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(0);
    expect(outcomes).toEqual([{ kind: 'gone' }]);
  });

  it('keeps_polling_after_a_passing_network_failure', () => {
    const title = { value: 'Грамота', confidence: 0.9, needsReview: false };
    const { service } = serviceAnswering(
      throwError(() => new HttpErrorResponse({ status: 0 })),
      of(extraction('COMPLETED', { titleUk: title })),
    );
    const outcomes: ExtractionOutcome[] = [];
    awaitExtraction(service, 7).subscribe((outcome) => outcomes.push(outcome));
    vi.advanceTimersByTime(POLL_INTERVAL);
    expect(outcomes[0]?.kind).toBe('found');
  });

  it('ac4_4_waits_for_documents_being_read_or_read_since_the_last_save', () => {
    expect(awaitsReading(document('PENDING', null), SAVED_AT)).toBe(true);
    expect(awaitsReading(document('PROCESSING', null), SAVED_AT)).toBe(true);
    expect(awaitsReading(document('COMPLETED', LATER), SAVED_AT)).toBe(true);
    expect(awaitsReading(document('FAILED', LATER), SAVED_AT)).toBe(true);
    expect(awaitsReading(document('COMPLETED', EARLIER), SAVED_AT)).toBe(false);
    expect(awaitsReading(document('SKIPPED', LATER), SAVED_AT)).toBe(false);
    expect(awaitsReading({ ...document('PENDING', null), processing: undefined }, SAVED_AT)).toBe(
      false,
    );
  });

  it('ac4_4_applies_a_result_only_to_a_draft_not_saved_since', () => {
    expect(appliesTo(LATER, SAVED_AT)).toBe(true);
    expect(appliesTo(EARLIER, SAVED_AT)).toBe(false);
  });

  it('ac4_1_fills_only_empty_fields', () => {
    const field = (value: string) => ({ value, confidence: 0.9, needsReview: false });
    const fill = fieldsToFill(
      {
        titleUk: field('Грамота'),
        awardingOrganization: field('ЧНУ'),
        awardDate: field('2025-05-01'),
        descriptionUk: field('За сумлінну працю'),
      },
      { titleUk: '', awardingOrganization: 'Міністерство', awardDate: '  ', descriptionUk: null },
      [],
      TODAY,
    );
    expect(fill.map(([name]) => name)).toEqual(['titleUk', 'awardDate', 'descriptionUk']);
  });

  it('ac4_1_replaces_the_title_taken_from_the_file_name', () => {
    const title = { value: 'Почесна грамота', confidence: 0.9, needsReview: false };
    expect(
      fieldsToFill({ titleUk: title }, { titleUk: 'gramota 2025' }, ['gramota 2025'], TODAY),
    ).toEqual([['titleUk', title]]);
    expect(
      fieldsToFill({ titleUk: title }, { titleUk: 'Моя назва' }, ['gramota 2025'], TODAY),
    ).toEqual([]);
  });
});
