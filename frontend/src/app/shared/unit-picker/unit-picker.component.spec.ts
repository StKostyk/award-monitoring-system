import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { By } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';

import { LanguageService } from '../../core/i18n/language.service';
import { UnitPickerComponent } from './unit-picker.component';
import { PickableUnit } from './unit-tree';

const PHYSICS: PickableUnit = { id: 1, name: 'Faculty of Physics', nameUk: 'Фізичний факультет' };
const OPTICS: PickableUnit = {
  id: 11,
  name: 'Department of Optics',
  nameUk: 'Кафедра оптики',
  parent: PHYSICS,
};
const ACOUSTICS: PickableUnit = {
  id: 12,
  name: 'Department of Acoustics',
  nameUk: 'Кафедра акустики',
  parent: PHYSICS,
};

@Component({
  imports: [UnitPickerComponent, ReactiveFormsModule],
  template: `<app-unit-picker
    [formControl]="control"
    [units]="units()"
    label="reviews.filters.unit"
    [noneLabel]="noneLabel()"
    error="admin.people.validation.required"
    testId="picker"
  />`,
})
class HostComponent {
  readonly control = new FormControl<number | null>(null, Validators.required);
  readonly units = signal<PickableUnit[]>([PHYSICS, OPTICS, ACOUSTICS]);
  readonly noneLabel = signal<string | null>('reviews.filters.all');
}

@Component({
  imports: [UnitPickerComponent, FormsModule],
  template: `<app-unit-picker
    [ngModel]="value()"
    (ngModelChange)="changed($event)"
    [units]="units"
    label="reviews.filters.unit"
    noneLabel="reviews.filters.all"
    testId="picker"
  />`,
})
class ModelHostComponent {
  readonly value = signal<number | null>(11);
  readonly units = [PHYSICS, OPTICS, ACOUSTICS];
  readonly changes: (number | null)[] = [];

  changed(id: number | null): void {
    this.changes.push(id);
  }
}

describe('UnitPickerComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        HostComponent,
        ModelHostComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: { uk: {} },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [{ provide: LanguageService, useValue: { current: () => 'uk' } }],
    }).compileComponents();
  });

  function input(fixture: ComponentFixture<unknown>): HTMLInputElement {
    return fixture.nativeElement.querySelector('[data-testid="picker"]');
  }

  async function open(fixture: ComponentFixture<unknown>, text = ''): Promise<void> {
    const field = input(fixture);
    field.focus();
    field.dispatchEvent(new Event('focusin'));
    field.value = text;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function options(): HTMLElement[] {
    return Array.from(document.querySelectorAll<HTMLElement>('mat-option'));
  }

  function optionText(): string[] {
    return options().map((option) => option.textContent?.replace(/\s+/g, ' ').trim() ?? '');
  }

  it('ac1_lists_the_units_as_a_tree_after_the_clear_option', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();

    await open(fixture);

    expect(optionText()).toEqual([
      'reviews.filters.all',
      'Фізичний факультет',
      'Кафедра акустики',
      'Кафедра оптики',
    ]);
    expect(options()[2].style.getPropertyValue('--unit-depth')).toBe('1');
  });

  it('ac1_filters_by_typing_marks_the_match_and_keeps_the_parent', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();

    await open(fixture, 'опт');

    expect(optionText()).toEqual(['Фізичний факультет', 'Кафедра оптики']);
    expect(options()[1].querySelector('.unit-picker__match')?.textContent).toBe('опт');
  });

  it('says so when nothing matches', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();

    await open(fixture, 'хімія');

    expect(document.querySelector('[data-testid="unit-option-empty"]')).not.toBeNull();
  });

  it('ac1_writes_the_picked_unit_to_the_control_and_shows_its_name', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    await open(fixture, 'акуст');

    document.querySelector<HTMLElement>('[data-testid="unit-option-12"]')?.click();
    fixture.detectChanges();

    expect(fixture.componentInstance.control.value).toBe(12);
    expect(input(fixture).value).toBe('Кафедра акустики');
  });

  it('shows the name of a value set from outside, once the units arrive', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.units.set([]);
    fixture.componentInstance.control.setValue(11);
    fixture.detectChanges();
    expect(input(fixture).value).toBe('');

    fixture.componentInstance.units.set([PHYSICS, OPTICS]);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(input(fixture).value).toBe('Кафедра оптики');
  });

  it('clears the unit when the text is erased and the field left', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.control.setValue(11);
    fixture.detectChanges();
    await open(fixture, '');

    fixture.debugElement
      .query(By.directive(MatAutocompleteTrigger))
      .injector.get(MatAutocompleteTrigger)
      .closePanel();
    input(fixture).dispatchEvent(new Event('blur'));
    fixture.detectChanges();

    expect(fixture.componentInstance.control.value).toBeNull();
  });

  it('puts the chosen name back when other text is left in the field', async () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.control.setValue(11);
    fixture.detectChanges();
    await open(fixture, 'xyz');

    input(fixture).blur();
    input(fixture).dispatchEvent(new Event('blur'));
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.componentInstance.control.value).toBe(11);
  });

  it('ac4_shows_the_error_of_an_invalid_touched_control', () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.noneLabel.set(null);
    fixture.componentInstance.control.markAsTouched();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('mat-error')?.textContent).toContain(
      'admin.people.validation.required',
    );
  });

  it('ac2_works_with_ngModel_for_list_filters', async () => {
    const fixture = TestBed.createComponent(ModelHostComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    expect(input(fixture).value).toBe('Кафедра оптики');

    await open(fixture);
    document.querySelector<HTMLElement>('[data-testid="unit-option-none"]')?.click();
    fixture.detectChanges();

    expect(fixture.componentInstance.changes).toEqual([null]);
  });

  it('ac1_uses_the_outline_appearance_of_the_other_filter_fields_by_default', () => {
    const fixture = TestBed.createComponent(ModelHostComponent);
    fixture.detectChanges();

    const field: HTMLElement = fixture.nativeElement.querySelector('mat-form-field');
    expect(field.classList).toContain('mat-form-field-appearance-outline');
    expect(field.classList).not.toContain('mat-form-field-appearance-fill');
  });

  it('disables the input with its control', () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.control.disable();
    fixture.detectChanges();

    expect(input(fixture).disabled).toBe(true);
  });
});
