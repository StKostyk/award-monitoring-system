import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ControlValueAccessor, FormControl, NgControl, ReactiveFormsModule } from '@angular/forms';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatAutocompleteModule, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import {
  MatError,
  MatFormField,
  MatFormFieldAppearance,
  MatHint,
  MatLabel,
  SubscriptSizing,
} from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { TranslocoPipe } from '@jsverse/transloco';
import { map } from 'rxjs';

import { LanguageService } from '../../core/i18n/language.service';
import {
  matchingRows,
  nameSegments,
  NameSegment,
  PickableUnit,
  UnitRow,
  unitTree,
} from './unit-tree';

/**
 * A unit field that shows the units as an indented tree and filters it by what is typed, marking the matches and
 * keeping the parents of each match; it holds the chosen unit id and works with reactive and template forms.
 */
@Component({
  selector: 'app-unit-picker',
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatError,
    MatFormField,
    MatHint,
    MatInput,
    MatLabel,
    TranslocoPipe,
  ],
  templateUrl: './unit-picker.component.html',
  styleUrl: './unit-picker.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UnitPickerComponent implements ControlValueAccessor {
  /** The units that can be picked; a unit whose parent is in the list is shown under it. */
  readonly units = input<readonly PickableUnit[]>([]);
  /** The translation key of the field label. */
  readonly label = input.required<string>();
  /** The translation key of the option that clears the choice; no such option when null. */
  readonly noneLabel = input<string | null>(null);
  /** The translation key of the error shown under the field once it was touched. */
  readonly error = input<string | null>(null);
  /** The translation key of the hint shown under the field. */
  readonly hint = input<string | null>(null);
  /** The test id of the input; each option is named «unit-option-» and its id. */
  readonly testId = input('unit-picker');
  /** The look of the field. */
  readonly appearance = input<MatFormFieldAppearance>('outline');
  /** How the space under the field is sized. */
  readonly subscriptSizing = input<SubscriptSizing>('fixed');

  private readonly language = inject(LanguageService);
  private readonly ngControl = inject(NgControl, { self: true, optional: true });
  private readonly trigger = viewChild(MatAutocompleteTrigger);
  private readonly value = signal<number | null>(null);
  private onChange: (id: number | null) => void = () => undefined;
  private onTouched: () => void = () => undefined;
  private focused = false;
  private edited = false;

  readonly query = new FormControl<UnitRow | string | null>('');
  readonly errors: ErrorStateMatcher = {
    isErrorState: () =>
      this.error() !== null && !!this.ngControl?.invalid && !!this.ngControl?.touched,
  };
  readonly text = toSignal(
    this.query.valueChanges.pipe(map((value) => (typeof value === 'string' ? value : ''))),
    { initialValue: '' },
  );
  readonly rows = computed(() => unitTree(this.units(), this.language.current()));
  readonly shown = computed(() => matchingRows(this.rows(), this.text()));

  constructor() {
    if (this.ngControl) {
      this.ngControl.valueAccessor = this;
    }
    effect(() => {
      const row = this.row(this.value());
      untracked(() => {
        if (!this.focused) {
          this.query.setValue(row ?? '');
        }
      });
    });
  }

  /** The name of a unit as shown in the field. */
  readonly display = (value: UnitRow | string | null): string =>
    typeof value === 'object' && value ? value.label : (value ?? '');

  /**
   * The pieces of a shown name, the parts matching the query marked.
   *
   * @param row the line of the tree
   * @returns the pieces of its name
   */
  segments(row: UnitRow): NameSegment[] {
    return nameSegments(row.label, this.text());
  }

  writeValue(id: number | null): void {
    this.value.set(id ?? null);
    if (!this.focused) {
      this.query.setValue(this.row(id ?? null) ?? '');
    }
  }

  registerOnChange(onChange: (id: number | null) => void): void {
    this.onChange = onChange;
  }

  registerOnTouched(onTouched: () => void): void {
    this.onTouched = onTouched;
  }

  setDisabledState(disabled: boolean): void {
    if (disabled) {
      this.query.disable({ emitEvent: false });
    } else {
      this.query.enable({ emitEvent: false });
    }
  }

  /**
   * Takes the chosen option as the value.
   *
   * @param row the chosen line, or null for no unit
   */
  picked(row: UnitRow | null): void {
    this.edited = false;
    this.choose(row?.id ?? null);
    this.query.setValue(row ?? '');
  }

  /** Marks the field as being typed in. */
  entered(): void {
    this.focused = true;
  }

  /** Marks the text as typed by the person, so that clearing it clears the unit. */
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

  private settle(): void {
    if (this.edited && !this.text().trim() && this.value() !== null) {
      this.choose(null);
    }
    this.edited = false;
    this.onTouched();
    this.query.setValue(this.row(this.value()) ?? '');
  }

  private choose(id: number | null): void {
    if (id !== this.value()) {
      this.value.set(id);
      this.onChange(id);
    }
    this.onTouched();
  }

  private row(id: number | null): UnitRow | null {
    return id === null
      ? null
      : (this.rows().find((row) => row.selectable && row.id === id) ?? null);
  }
}
