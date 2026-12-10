import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';

import { AppLanguage } from '../../../core/i18n/language.service';
import { languageStub, translations } from '../analytics.testing';
import {
  CompareChoice,
  CompareSelectComponent,
  YearSpan,
  spanText,
} from './compare-select.component';

describe('CompareSelectComponent', () => {
  let fixture: ComponentFixture<CompareSelectComponent>;
  let emitted: CompareChoice[];

  function render(
    period: YearSpan,
    compared: YearSpan,
    chosen = false,
    language: AppLanguage = 'en',
  ): HTMLElement {
    TestBed.configureTestingModule({
      imports: [CompareSelectComponent, translations(language)],
      providers: [
        languageStub(language).provider,
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    fixture = TestBed.createComponent(CompareSelectComponent);
    fixture.componentRef.setInput('period', period);
    fixture.componentRef.setInput('compared', compared);
    fixture.componentRef.setInput('chosen', chosen);
    emitted = [];
    fixture.componentInstance.compare.subscribe((choice) => emitted.push(choice));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  function open(host: HTMLElement, testId: string): string[] {
    host.querySelector<HTMLElement>(`[data-testid=${testId}] .mat-mdc-select-trigger`)!.click();
    fixture.detectChanges();
    return options().map((option) => option.textContent!.trim());
  }

  function options(): HTMLElement[] {
    return [...document.querySelectorAll<HTMLElement>('.cdk-overlay-container mat-option')];
  }

  function pick(label: string): void {
    options()
      .find((option) => option.textContent!.trim() === label)!
      .click();
    fixture.detectChanges();
  }

  it('ac9_2_25_offers_the_previous_period_and_every_year_outside_the_period', () => {
    const host = render({ from: 2022, to: 2026 }, { from: 2017, to: 2021 });

    const labels = open(host, 'compare-from');

    expect(labels[0]).toBe('Previous period (2017–2021)');
    expect(labels).not.toContain('2024');
    expect(labels).toContain('2021');
    expect(host.querySelector('[data-testid=compare-to]')).toBeNull();
    expect(host.querySelector('[data-testid=compare-per-year]')).toBeNull();
  });

  it('ac9_2_25_a_chosen_year_is_compared_alone_and_the_default_returns_to_the_previous_period', () => {
    const host = render({ from: 2022, to: 2026 }, { from: 2017, to: 2021 });

    open(host, 'compare-from');
    pick('2019');

    expect(emitted).toEqual([{ compareFrom: 2019, compareTo: 2019 }]);
    fixture.componentRef.setInput('compared', { from: 2019, to: 2019 });
    fixture.componentRef.setInput('chosen', true);
    fixture.detectChanges();
    open(host, 'compare-from');
    pick('Previous period (2017–2021)');
    expect(emitted.at(-1)).toEqual({ compareFrom: null, compareTo: null });
  });

  it('ac9_2_25_a_chosen_span_ends_on_the_same_side_of_the_period', () => {
    const host = render({ from: 2024, to: 2025 }, { from: 2019, to: 2019 }, true);

    const lastYears = open(host, 'compare-to');

    expect(lastYears).toContain('2023');
    expect(lastYears).not.toContain('2018');
    expect(lastYears).not.toContain('2026');
    pick('2021');
    expect(emitted).toEqual([{ compareFrom: 2019, compareTo: 2021 }]);
  });

  it('ac9_2_25_moving_the_first_year_keeps_a_last_year_that_still_fits', () => {
    const host = render({ from: 2024, to: 2025 }, { from: 2019, to: 2021 }, true);

    open(host, 'compare-from');
    pick('2018');
    open(host, 'compare-from');
    pick('2026');

    expect(emitted).toEqual([
      { compareFrom: 2018, compareTo: 2021 },
      { compareFrom: 2026, compareTo: 2026 },
    ]);
  });

  it('ac9_2_25_periods_of_different_lengths_say_that_changes_compare_awards_per_year', () => {
    const host = render({ from: 2022, to: 2026 }, { from: 2019, to: 2019 }, true, 'uk');

    expect(host.querySelector('[data-testid=compare-per-year]')?.textContent?.trim()).toBe(
      'Періоди різної довжини: зміни порівнюють кількість нагород за рік.',
    );
    expect(spanText({ from: 2019, to: 2019 })).toBe('2019');
  });
});
