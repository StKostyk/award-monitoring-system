import { ParamMap } from '@angular/router';

import { currentKyivYear } from '../../shared/date-format';
import { AnalyticsPeriod } from './analytics.service';

export const FIRST_YEAR = 1950;

/**
 * The period of the address bar, or null for a year outside 1950..lastYear, reversed years or only one of the two
 * compared years.
 */
export function readPeriod(params: ParamMap, lastYear = currentKyivYear()): AnalyticsPeriod | null {
  const from = year(params, 'from', lastYear);
  const to = year(params, 'to', lastYear);
  if (from === undefined || to === undefined || (from !== null && to !== null && from > to)) {
    return null;
  }
  const compareFrom = year(params, 'compareFrom', lastYear);
  const compareTo = year(params, 'compareTo', lastYear);
  if (compareFrom === null && compareTo === null) {
    return { from, to };
  }
  if (compareFrom == null || compareTo == null || compareFrom > compareTo) {
    return null;
  }
  return { from, to, compareFrom, compareTo };
}

/** The address-bar query of a period; the compared years only when both are set. */
export function periodQuery(period: AnalyticsPeriod): Record<string, number | null> {
  const compared = period.compareFrom != null && period.compareTo != null;
  return {
    from: period.from,
    to: period.to,
    compareFrom: compared ? (period.compareFrom ?? null) : null,
    compareTo: compared ? (period.compareTo ?? null) : null,
  };
}

function year(params: ParamMap, name: string, lastYear: number): number | null | undefined {
  if (!params.has(name)) {
    return null;
  }
  const raw = params.get(name) ?? '';
  const value = Number(raw);
  return raw.trim() !== '' && Number.isInteger(value) && value >= FIRST_YEAR && value <= lastYear
    ? value
    : undefined;
}
