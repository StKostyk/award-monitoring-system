import { HttpStatusCode } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MatCheckbox, MatCheckboxChange } from '@angular/material/checkbox';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { catchError, map, of, switchMap } from 'rxjs';

import { knownProblem, problemStatus, problemType } from '../../../core/api/problem';
import { KyivDatePipe } from '../../../shared/kyiv-date.pipe';
import {
  CheckedField,
  DocumentCheckField,
  DocumentCheckResult,
  ReviewsService,
} from '../reviews.service';
import { reviewerOf } from '../review-problems';

/** Problems of a mark with a message of their own under `reviews.queue.documentCheck.problems`. */
const MARK_PROBLEMS: readonly string[] = [
  'request-closed',
  'request-claimed',
  'validation-failed',
  'network',
];

/** Mark problems after which the pane is read again. */
const RELOADING: readonly string[] = ['denied', 'request-closed', 'request-claimed'];

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * The document check of a request in the queue pane: per field the award value, the read value, the reading's
 * confidence and the result, the recipient line, and the reviewer's mark «Розпізнано неправильно» on a field a
 * document read. Shows nothing for an award without a recognised document.
 */
@Component({
  selector: 'app-document-check-panel',
  imports: [KyivDatePipe, MatCheckbox, TranslocoPipe],
  templateUrl: './document-check-panel.component.html',
  styleUrl: './document-check-panel.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentCheckPanelComponent {
  private readonly reviews = inject(ReviewsService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  readonly awardId = input.required<number>();
  /** The caller may decide the request, and so mark the readings. */
  readonly canMark = input(false);
  /** Emits when a mark found the request closed or the caller without access, so the pane is read again. */
  readonly stale = output<void>();

  private readonly loaded = toSignal(
    toObservable(this.awardId).pipe(
      switchMap((awardId) =>
        this.reviews.documentCheck(awardId).pipe(
          map((check): DocumentCheckResult | null => check),
          catchError(() => of(null)),
        ),
      ),
    ),
    { initialValue: null },
  );
  /** The shown check; marks update its fields in place. */
  readonly check = linkedSignal(() => {
    const check = this.loaded();
    return check?.awardId === this.awardId() ? check : null;
  });
  readonly shown = computed(() => {
    const check = this.check();
    return check !== null && (check.check !== null || check.fields.length > 0);
  });
  readonly saving = signal<number | null>(null);

  percent(confidence: number | null): number | null {
    return confidence === null ? null : Math.round(confidence * 100);
  }

  isDate(value: string | null): boolean {
    return value !== null && ISO_DATE.test(value);
  }

  markable(field: DocumentCheckField): boolean {
    return this.canMark() && field.documentId !== null;
  }

  /**
   * Marks or unmarks the reading of a field; sends every marked field of that document.
   *
   * @param field the field row
   * @param change the toggled checkbox; put back when the mark is refused
   */
  mark(field: DocumentCheckField, change: MatCheckboxChange): void {
    const check = this.check();
    const documentId = field.documentId;
    const on = change.checked;
    if (check === null || documentId === null || this.saving() !== null) {
      change.source.checked = field.flagged;
      return;
    }
    const fields: CheckedField[] = check.fields
      .filter((each) => each.documentId === documentId)
      .filter((each) => (each.field === field.field ? on : each.flagged))
      .map((each) => each.field);
    this.saving.set(documentId);
    this.reviews.flagFields(documentId, fields).subscribe({
      next: (answer) => {
        this.saving.set(null);
        this.check.update((current) =>
          current === null
            ? null
            : {
                ...current,
                fields: current.fields.map((each) =>
                  each.documentId === documentId
                    ? { ...each, flagged: answer.fields.includes(each.field) }
                    : each,
                ),
              },
        );
      },
      error: (error: unknown) => {
        this.saving.set(null);
        change.source.checked = field.flagged;
        const key =
          problemStatus(error) === HttpStatusCode.Forbidden
            ? 'denied'
            : knownProblem(problemType(error), MARK_PROBLEMS);
        this.snackBar.open(markProblem(this.transloco, key, error), undefined, { duration: 5000 });
        if (RELOADING.includes(key)) {
          this.stale.emit();
        }
      },
    });
  }
}

/**
 * The message of a failed mark; a `request-claimed` answer names the reviewer who holds the request.
 *
 * @param transloco the translation service
 * @param key the problem key under `reviews.queue.documentCheck.problems`
 * @param error the failure
 * @returns the translated message
 */
function markProblem(transloco: TranslocoService, key: string, error: unknown): string {
  const prefix = 'reviews.queue.documentCheck.problems';
  if (key !== 'request-claimed') {
    return transloco.translate(`${prefix}.${key}`);
  }
  const holder = reviewerOf(error);
  return holder
    ? transloco.translate(`${prefix}.request-claimed`, { name: holder.name })
    : transloco.translate(`${prefix}.request-claimed-unnamed`);
}
