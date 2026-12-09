import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';

import {
  CategoryProposalData,
  CategoryProposalDialogComponent,
  PROPOSAL_NAME_LIMIT,
} from './category-proposal-dialog.component';

describe('CategoryProposalDialogComponent', () => {
  let fixture: ComponentFixture<CategoryProposalDialogComponent>;
  let component: CategoryProposalDialogComponent;
  const ref = { close: vi.fn() };

  async function open(data: CategoryProposalData): Promise<void> {
    ref.close.mockClear();
    await TestBed.configureTestingModule({
      imports: [
        CategoryProposalDialogComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: { uk: {} },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(CategoryProposalDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  it('ac1_starts_with_the_typed_name_and_offers_every_level_highest_first', async () => {
    await open({ name: 'Обласна премія', level: null, note: null });

    expect(component.form.controls.name.value).toBe('Обласна премія');
    expect(component.levels[0]).toBe('INTERNATIONAL');
    expect(component.levels.at(-1)).toBe('SPECIALITY');
  });

  it('ac1_needs_a_name_and_a_level_before_closing', async () => {
    await open({ name: '   ', level: null, note: null });

    component.save();

    expect(ref.close).not.toHaveBeenCalled();
    expect(component.form.controls.name.invalid).toBe(true);
    expect(component.form.controls.level.invalid).toBe(true);
  });

  it('ac1_closes_with_the_trimmed_proposal_and_no_empty_note', async () => {
    await open({ name: 'x'.repeat(PROPOSAL_NAME_LIMIT + 20), level: 'REGIONAL', note: null });
    expect(component.form.controls.name.value).toHaveLength(PROPOSAL_NAME_LIMIT);
    component.form.setValue({ name: '  Обласна премія ', level: 'REGIONAL', note: '  ' });

    component.save();

    expect(ref.close).toHaveBeenCalledWith({
      name: 'Обласна премія',
      level: 'REGIONAL',
      note: null,
    });
  });
});
