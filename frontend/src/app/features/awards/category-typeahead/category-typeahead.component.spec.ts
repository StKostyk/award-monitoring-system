import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { By } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';

import { LanguageService } from '../../../core/i18n/language.service';
import { CategoryRef, CategorySuggestion } from '../awards.service';
import { CategoryTypeaheadComponent, matchingCategories } from './category-typeahead.component';

const NATIONAL: CategoryRef = {
  id: 13,
  name: 'Ministry award',
  nameUk: 'Відзнака міністерства',
  level: 'NATIONAL',
};
const FACULTY: CategoryRef = {
  id: 7,
  name: 'Dean letter of thanks',
  nameUk: 'Подяка декана',
  level: 'FACULTY',
};
const UNIVERSITY: CategoryRef = {
  id: 3,
  name: 'Rector letter of thanks',
  nameUk: 'Подяка ректора',
  level: 'UNIVERSITY',
};
const SUGGESTED: CategorySuggestion = { ...NATIONAL, score: 3, reasons: ['HISTORY'] };

@Component({
  imports: [CategoryTypeaheadComponent],
  template: `<app-category-typeahead
    [control]="control"
    [categories]="categories()"
    [suggestions]="suggestions()"
    label="awards.fields.category"
    [noneLabel]="noneLabel()"
    [error]="error()"
    [proposable]="proposable()"
    (propose)="proposed.push($event)"
  />`,
})
class HostComponent {
  readonly control = new FormControl<number | null>(null);
  readonly categories = signal<CategoryRef[]>([NATIONAL, FACULTY, UNIVERSITY]);
  readonly suggestions = signal<CategorySuggestion[]>([]);
  readonly noneLabel = signal<string | null>('awards.form.noCategory');
  readonly error = signal<string | null>(null);
  readonly proposable = signal(false);
  readonly proposed: string[] = [];
}

describe('CategoryTypeaheadComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        HostComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: { uk: {} },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [{ provide: LanguageService, useValue: { current: () => 'uk' } }],
    }).compileComponents();
    fixture = TestBed.createComponent(HostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  function input(): HTMLInputElement {
    return fixture.nativeElement.querySelector('[data-testid="award-category"]');
  }

  function typeQuery(text: string): void {
    const field = input();
    field.focus();
    field.value = text;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function leave(): void {
    input().dispatchEvent(new Event('blur'));
    fixture.debugElement
      .query(By.directive(MatAutocompleteTrigger))
      .injector.get(MatAutocompleteTrigger)
      .closePanel();
  }

  function optionIds(): string[] {
    return Array.from(
      document.querySelectorAll<HTMLElement>('[data-testid^="category-option-"]'),
    ).map((option) => option.dataset['testid'] ?? '');
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function openPanel(): Promise<void> {
    input().focus();
    input().dispatchEvent(new Event('focusin'));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('ac1_the_list_ends_with_the_new_category_option_only_where_it_is_offered', async () => {
    await openPanel();
    expect(optionIds()).not.toContain('category-option-propose');
    leave();

    host.proposable.set(true);
    fixture.detectChanges();
    await openPanel();
    typeQuery('нема такої');
    await fixture.whenStable();

    expect(optionIds()).toEqual(['category-option-propose']);
    expect(
      document.querySelector('[data-testid="category-option-propose"]')?.textContent,
    ).toContain('categories.propose.option');
  });

  it('ac1_choosing_the_new_category_option_hands_over_the_typed_text_and_keeps_the_category', async () => {
    host.proposable.set(true);
    host.control.setValue(FACULTY.id);
    fixture.detectChanges();
    await openPanel();
    typeQuery('  Обласна премія ');
    await fixture.whenStable();

    document.querySelector<HTMLElement>('[data-testid="category-option-propose"]')?.click();
    await settle();

    expect(host.proposed).toEqual(['Обласна премія']);
    expect(host.control.value).toBe(FACULTY.id);
    expect(input().value).toBe('Подяка декана');
  });

  it('ac4_typing_filters_the_categories_by_name_in_either_language', async () => {
    await openPanel();
    typeQuery('подяка');
    await fixture.whenStable();

    expect(optionIds()).toEqual(['category-option-7', 'category-option-3']);

    typeQuery('ministry');
    await fixture.whenStable();

    expect(optionIds()).toEqual(['category-option-13']);
  });

  it('ac4_each_match_shows_its_level_beside_the_name', async () => {
    await openPanel();
    typeQuery('декана');
    await fixture.whenStable();

    const option = document.querySelector('[data-testid="category-option-7"]');
    expect(option?.textContent).toContain('Подяка декана');
    expect(option?.textContent).toContain('categories.levels.FACULTY');
  });

  it('ac4_suggested_categories_come_first_and_are_not_repeated_below', async () => {
    host.suggestions.set([SUGGESTED]);
    fixture.detectChanges();
    await openPanel();

    expect(optionIds()).toEqual([
      'category-option-none',
      'category-option-13',
      'category-option-7',
      'category-option-3',
    ]);
    expect(document.querySelector('[data-testid="category-suggested"]')?.textContent).toContain(
      'categories.suggestions',
    );
  });

  it('ac4_choosing_a_match_sets_the_category_id', async () => {
    const field =
      await TestbedHarnessEnvironment.loader(fixture).getHarness(MatAutocompleteHarness);
    await field.focus();
    await field.selectOption({ text: /Подяка ректора/ });
    await settle();

    expect(host.control.value).toBe(3);
    expect(host.control.dirty).toBe(true);
    expect(input().value).toBe('Подяка ректора');
  });

  it('ac4_a_category_set_from_outside_shows_its_name', async () => {
    host.control.setValue(13);
    await settle();

    expect(input().value).toBe('Відзнака міністерства');

    host.control.setValue(null);
    await settle();

    expect(input().value).toBe('');
  });

  it('ac4_leaving_the_field_with_a_partial_query_restores_the_chosen_name', async () => {
    host.control.setValue(7);
    await settle();
    typeQuery('подя');
    leave();
    await settle();

    expect(host.control.value).toBe(7);
    expect(input().value).toBe('Подяка декана');
  });

  it('ac4_clearing_the_text_clears_the_category', async () => {
    host.control.setValue(7);
    await settle();
    typeQuery('');
    leave();
    await settle();

    expect(host.control.value).toBeNull();
  });

  it('ac4_leaving_the_field_while_the_list_is_open_keeps_the_text_for_the_pressed_option', async () => {
    await openPanel();
    typeQuery('подяка');
    input().dispatchEvent(new Event('blur'));
    await settle();

    expect(input().value).toBe('подяка');
    expect(optionIds()).toEqual(['category-option-7', 'category-option-3']);
  });

  it('ac4_an_unknown_category_is_kept_when_the_field_is_only_passed_through', async () => {
    host.control.setValue(99);
    await settle();
    input().focus();
    leave();
    await settle();

    expect(host.control.value).toBe(99);
  });

  it('ac4_an_error_is_shown_under_the_field', () => {
    host.control.setErrors({ required: true });
    host.control.markAsTouched();
    host.error.set('awards.errors.required');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('mat-error')?.textContent).toContain(
      'awards.errors.required',
    );
  });

  it('ac4_matching_ignores_case_accents_and_word_order', () => {
    const names = (query: string): number[] =>
      matchingCategories([NATIONAL, FACULTY, UNIVERSITY], query, 'uk').map(
        (category) => category.id,
      );

    expect(names('ДЕКАНА подяка')).toEqual([7]);
    expect(names('  ')).toEqual([13, 7, 3]);
    expect(names('rector thanks')).toEqual([3]);
  });
});
