import { HttpStatusCode } from '@angular/common/http';
import {
  EMPTY,
  Observable,
  catchError,
  exhaustMap,
  filter,
  map,
  of,
  race,
  take,
  throwError,
  timer,
} from 'rxjs';

import { problemStatus } from '../../../core/api/problem';
import {
  AwardDocument,
  DocumentExtraction,
  DocumentProcessingStatus,
  DocumentsService,
  ExtractedField,
  ExtractedFields,
} from '../award-documents/documents.service';
import { DESCRIPTION_LIMIT, ORGANIZATION_LIMIT, TITLE_LIMIT } from '../award-fields';

/** Time between two polls of an extraction, in milliseconds. */
export const POLL_INTERVAL = 3_000;
/** How long the form waits for an extraction before it gives up, in milliseconds. */
export const POLL_LIMIT = 90_000;

/** The form fields an extraction may fill. */
export type ExtractedFieldName = keyof ExtractedFields;

/** The fillable fields in form order. */
export const EXTRACTED_FIELD_NAMES: ExtractedFieldName[] = [
  'titleUk',
  'awardingOrganization',
  'awardDate',
  'descriptionUk',
];

const LIMITS: Record<Exclude<ExtractedFieldName, 'awardDate'>, number> = {
  titleUk: TITLE_LIMIT,
  awardingOrganization: ORGANIZATION_LIMIT,
  descriptionUk: DESCRIPTION_LIMIT,
};

/** How the waiting for one extraction ended. */
export type ExtractionOutcome =
  | { kind: 'found'; fields: ExtractedFields; processedAt: string | null }
  | { kind: 'failed' }
  | { kind: 'gone' };

const FINAL: ReadonlySet<DocumentProcessingStatus> = new Set([
  'COMPLETED',
  'MANUAL_REVIEW',
  'FAILED',
  'SKIPPED',
  'VERIFIED',
]);
const FOUND: ReadonlySet<DocumentProcessingStatus> = new Set([
  'COMPLETED',
  'MANUAL_REVIEW',
  'VERIFIED',
]);
/** Answers after which polling stops without a result: the document is gone or no longer readable. */
const ENDING: ReadonlySet<number> = new Set([
  HttpStatusCode.Unauthorized,
  HttpStatusCode.Forbidden,
  HttpStatusCode.NotFound,
]);
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const WAITING: ReadonlySet<DocumentProcessingStatus> = new Set(['PENDING', 'PROCESSING']);
const SETTLED: ReadonlySet<DocumentProcessingStatus> = new Set([
  'COMPLETED',
  'MANUAL_REVIEW',
  'FAILED',
]);

/**
 * Polls the extraction of a document until it ends, gives up or the document is gone.
 *
 * @param service the documents API
 * @param id the document
 * @param interval the time between polls
 * @param limit how long to wait at most
 * @returns one outcome, then completes
 */
export function awaitExtraction(
  service: DocumentsService,
  id: number,
  interval = POLL_INTERVAL,
  limit = POLL_LIMIT,
): Observable<ExtractionOutcome> {
  const polls = timer(0, interval).pipe(
    exhaustMap(() =>
      service
        .extraction(id)
        .pipe(
          catchError((error: unknown) =>
            ENDING.has(problemStatus(error)) ? throwError(() => error) : EMPTY,
          ),
        ),
    ),
    filter((extraction) => FINAL.has(extraction.status)),
    take(1),
    map(outcomeOf),
    catchError(() => of<ExtractionOutcome>({ kind: 'gone' })),
  );
  return race(polls, timer(limit).pipe(map((): ExtractionOutcome => ({ kind: 'failed' }))));
}

/**
 * Whether the form waits for the reading of a document: one still being read, or one read after the
 * draft was last saved, whose result the form has not applied yet.
 *
 * @param document the document
 * @param savedAt when the draft was last saved
 * @returns whether to poll its extraction
 */
export function awaitsReading(document: AwardDocument, savedAt: string): boolean {
  const processing = document.processing;
  if (!processing) {
    return false;
  }
  if (WAITING.has(processing.status)) {
    return true;
  }
  return (
    SETTLED.has(processing.status) &&
    processing.processedAt !== null &&
    Date.parse(processing.processedAt) > Date.parse(savedAt)
  );
}

/**
 * Whether an extraction that ended may still fill the draft: only when the draft was not saved since.
 *
 * @param processedAt when the reading ended
 * @param savedAt when the draft was last saved
 * @returns whether to apply its fields
 */
export function appliesTo(processedAt: string | null, savedAt: string): boolean {
  return processedAt === null || Date.parse(processedAt) > Date.parse(savedAt);
}

/**
 * The recognised fields that go into the form: those whose field is empty, the Ukrainian title also when it
 * still holds the title the upload step took from the file name; a value the field would refuse is left out.
 *
 * @param fields the recognised fields
 * @param values the current form values
 * @param fileTitles the titles taken from the file names of the draft's documents
 * @param today today on the Kyiv calendar, the latest award date
 * @returns the fields to fill with their recognition
 */
export function fieldsToFill(
  fields: ExtractedFields,
  values: Partial<Record<ExtractedFieldName, string | null>>,
  fileTitles: readonly string[],
  today: string,
): [ExtractedFieldName, ExtractedField][] {
  return EXTRACTED_FIELD_NAMES.flatMap((name): [ExtractedFieldName, ExtractedField][] => {
    const field = fields[name];
    const current = (values[name] ?? '').trim();
    const free = current === '' || (name === 'titleUk' && fileTitles.includes(current));
    return field && free && fits(name, field.value, today) ? [[name, field]] : [];
  });
}

function fits(name: ExtractedFieldName, value: string, today: string): boolean {
  if (value.trim() === '') {
    return false;
  }
  if (name === 'awardDate') {
    return DATE.test(value) && !Number.isNaN(Date.parse(value)) && value <= today;
  }
  return value.length <= LIMITS[name];
}

function outcomeOf(extraction: DocumentExtraction): ExtractionOutcome {
  const found = FOUND.has(extraction.status) && Object.keys(extraction.fields).length > 0;
  return found
    ? { kind: 'found', fields: extraction.fields, processedAt: extraction.processedAt }
    : { kind: 'failed' };
}
