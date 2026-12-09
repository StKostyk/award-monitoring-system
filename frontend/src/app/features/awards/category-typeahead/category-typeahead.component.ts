import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  untracked,
  viewChild,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatAutocompleteModule, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatError, MatFormField, MatLabel, SubscriptSizing } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { TranslocoPipe } from '@jsverse/transloco';
import { map, startWith, switchMap } from 'rxjs';

import { LanguageService } from '../../../core/i18n/language.service';
import { CategoryRef, categoryName } from '../awards.service';

/**
 * The categories whose name in either language holds every word of the query, ignoring case and accents.
 *
 * @param categories the categories to search
 * @param query the words typed
 * @param language the language of the shown names
 * @returns the matching categories in their given order; all of them for a blank query
 */
export function matchingCategories(
  categories: readonly CategoryRef[],
  query: string,
  language: string,
): CategoryRef[] {
  const words = folded(query).split(/\s+/).filter(Boolean);
  if (!words.length) {
    return [...categories];
  }
  return categories.filter((category) => {
    const text = folded(
      `${categoryName(category, language)} ${category.name} ${category.nameUk ?? ''}`,
    );
    return words.every((word) => text.includes(word));
  });
}

function folded(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

/**
 * A category field that filters the categories by what is typed, shows the level beside each match and lists
 * the suggested categories first; the chosen category id is written to the given control.
 */
@Component({
  selector: 'app-category-typeahead',
  imports: [
    NgTemplateOutlet,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatError,
    MatFormField,
    MatInput,
    MatLabel,
    TranslocoPipe,
  ],
  templateUrl: './category-typeahead.component.html',
  styleUrl: './category-typeahead.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryTypeaheadComponent {
  /** The control that holds the chosen category id. */
  readonly control = input.required<FormControl<number | null>>();
  /** The categories that can be chosen. */
  readonly categories = input<readonly CategoryRef[]>([]);
  /** The categories suggested for the award, offered first. */
  readonly suggestions = input<readonly CategoryRef[]>([]);
  /** The translation key of the field label. */
  readonly label = input.required<string>();
  /** The translation key of the option that clears the choice; no such option when null. */
  readonly noneLabel = input<string | null>(null);
  /** The translation key of the error shown under the field. */
  readonly error = input<string | null>(null);
  /** The test id of the input; each option is named «category-option-» and its id. */
  readonly testId = input('award-category');
  /** How the space under the field is sized. */
  readonly subscriptSizing = input<SubscriptSizing>('fixed');

  private readonly language = inject(LanguageService);
  private readonly trigger = viewChild(MatAutocompleteTrigger);
  private focused = false;
  private edited = false;
  private shownId: number | null = null;

  readonly query = new FormControl<CategoryRef | string | null>('');
  readonly errors: ErrorStateMatcher = {
    isErrorState: () => this.error() !== null && this.control().touched,
  };

  private readonly selectedId = toSignal(
    toObservable(this.control).pipe(
      switchMap((control) => control.valueChanges.pipe(startWith(control.value))),
    ),
    { initialValue: null },
  );
  readonly text = toSignal(
    this.query.valueChanges.pipe(map((value) => (typeof value === 'string' ? value : ''))),
    { initialValue: '' },
  );
  private readonly known = computed(() => {
    const seen = new Map<number, CategoryRef>();
    for (const category of [...this.suggestions(), ...this.categories()]) {
      if (!seen.has(category.id)) {
        seen.set(category.id, category);
      }
    }
    return seen;
  });
  readonly suggested = computed(() =>
    matchingCategories(this.suggestions(), this.text(), this.language.current()),
  );
  readonly others = computed(() => {
    const suggested = new Set(this.suggestions().map((category) => category.id));
    return matchingCategories(
      this.categories().filter((category) => !suggested.has(category.id)),
      this.text(),
      this.language.current(),
    );
  });

  constructor() {
    effect(() => {
      const id = this.selectedId();
      const category = id === null ? null : (this.known().get(id) ?? null);
      this.language.current();
      untracked(() => this.show(id, category));
    });
  }

  /** The name of a category as shown in the field. */
  readonly display = (value: CategoryRef | string | null): string =>
    typeof value === 'object' && value ? this.name(value) : (value ?? '');

  /**
   * The shown name of a category.
   *
   * @param category the category
   * @returns its name in the current language
   */
  name(category: CategoryRef): string {
    return categoryName(category, this.language.current());
  }

  /**
   * Writes the chosen option to the control.
   *
   * @param category the chosen category, or null for no category
   */
  picked(category: CategoryRef | null): void {
    const control = this.control();
    this.edited = false;
    control.setValue(category?.id ?? null);
    control.markAsDirty();
    control.markAsTouched();
  }

  /** Closes the list, so that a focus moved here by the form does not cover the buttons below. */
  closeList(): void {
    this.trigger()?.closePanel();
  }

  /** Marks the field as being typed in, so that arriving categories do not replace the text. */
  entered(): void {
    this.focused = true;
  }

  /** Marks the text as typed by the person, so that clearing it clears the category. */
  typed(): void {
    this.edited = true;
  }

  /** Leaving the field settles the text once the list is closed: a press on an option is still on its way. */
  left(): void {
    this.focused = false;
    if (!this.trigger()?.panelOpen) {
      this.settle();
    }
  }

  /** The list closed: the text settles unless the person is still in the field. */
  closed(): void {
    if (!this.focused) {
      this.settle();
    }
  }

  /** A text cleared by the person clears the category; any other text shows the chosen name again. */
  private settle(): void {
    const control = this.control();
    const value = this.query.value;
    if (typeof value !== 'string') {
      return;
    }
    if (this.edited && !value.trim() && control.value !== null) {
      control.setValue(null);
      control.markAsDirty();
    }
    this.edited = false;
    control.markAsTouched();
    const id = control.value;
    this.query.setValue(id === null ? '' : (this.known().get(id) ?? ''));
  }

  private show(id: number | null, category: CategoryRef | null): void {
    if (this.focused && id === this.shownId) {
      return;
    }
    this.shownId = id;
    this.query.setValue(category ?? '');
  }
}
