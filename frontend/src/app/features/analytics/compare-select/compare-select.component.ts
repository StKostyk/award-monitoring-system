import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatOption, MatSelect } from '@angular/material/select';
import { TranslocoPipe } from '@jsverse/transloco';

import { currentKyivYear } from '../../../shared/date-format';
import { FIRST_YEAR } from '../analytics-period';

/** Calendar years from one to another, both included. */
export interface YearSpan {
  from: number;
  to: number;
}

/** The compared years to put in the address; both null for the previous period of the same length. */
export interface CompareChoice {
  compareFrom: number | null;
  compareTo: number | null;
}

/**
 * The years the period is compared with: the previous period of the same length, a single year or a span of
 * years before or after the period, never overlapping it.
 */
@Component({
  selector: 'app-compare-select',
  imports: [MatFormField, MatLabel, MatOption, MatSelect, TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './compare-select.component.html',
  styleUrl: './compare-select.component.scss',
})
export class CompareSelectComponent {
  /** The years on screen, as the server resolved them. */
  readonly period = input.required<YearSpan>();
  /** The compared years the server used. */
  readonly compared = input.required<YearSpan>();
  /** True when the compared years were chosen rather than the default. */
  readonly chosen = input(false);
  readonly compare = output<CompareChoice>();

  private readonly allYears = yearsDescending(currentKyivYear());

  /** Every year outside the period. */
  protected readonly years = computed(() => {
    const { from, to } = this.period();
    return this.allYears.filter((year) => year < from || year > to);
  });
  /** The years that can end the chosen span: on the same side of the period, not before its first year. */
  protected readonly lastYears = computed(() => {
    const first = this.compared().from;
    const before = first < this.period().from;
    return this.years().filter((year) => year >= first && (!before || year < this.period().from));
  });
  protected readonly defaultYears = computed(() => {
    const { from, to } = this.period();
    return spanText({ from: 2 * from - to - 1, to: from - 1 });
  });
  protected readonly perYear = computed(() => length(this.compared()) !== length(this.period()));

  protected pickFirst(year: number | null): void {
    if (year === null) {
      this.compare.emit({ compareFrom: null, compareTo: null });
      return;
    }
    const last = this.compared().to;
    const keepLast =
      this.chosen() && last >= year && (year > this.period().to || last < this.period().from);
    this.compare.emit({ compareFrom: year, compareTo: keepLast ? last : year });
  }

  protected pickLast(year: number): void {
    this.compare.emit({ compareFrom: this.compared().from, compareTo: year });
  }
}

/** The years of a span as the page prints them: one year, or the first and last joined by a dash. */
export function spanText(span: YearSpan): string {
  return span.from === span.to ? String(span.from) : `${span.from}–${span.to}`;
}

function length(span: YearSpan): number {
  return span.to - span.from + 1;
}

function yearsDescending(last: number): number[] {
  return Array.from({ length: last - FIRST_YEAR + 1 }, (_, index) => last - index);
}
