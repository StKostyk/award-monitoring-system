import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { of, throwError } from 'rxjs';

import { LanguageService } from '../../../core/i18n/language.service';
import { AwardsService } from '../../awards/awards.service';
import { CategoryProposalGroup, CategoryProposalsService } from './category-proposals.service';
import { SettleProposalDialogComponent } from './settle-proposal-dialog.component';

const GROUP: CategoryProposalGroup = {
  name: 'Обласна премія',
  level: 'REGIONAL',
  awards: 2,
  notes: [],
};
const RESULT = {
  awards: 2,
  category: {
    id: 120,
    name: 'Regional prize',
    nameUk: 'Обласна премія',
    level: 'REGIONAL' as const,
  },
};

describe('SettleProposalDialogComponent', () => {
  let fixture: ComponentFixture<SettleProposalDialogComponent>;
  let component: SettleProposalDialogComponent;
  const ref = { close: vi.fn() };
  const proposals = { settle: vi.fn() };
  const awards = { categories: vi.fn(() => of([])), refreshCategories: vi.fn() };

  async function open(group: CategoryProposalGroup = GROUP): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [
        SettleProposalDialogComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: { uk: {} },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: group },
        { provide: CategoryProposalsService, useValue: proposals },
        { provide: AwardsService, useValue: awards },
        { provide: LanguageService, useValue: { current: () => 'uk' } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(SettleProposalDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  beforeEach(() => {
    ref.close.mockReset();
    proposals.settle.mockReset();
    awards.refreshCategories.mockReset();
  });

  it('ac2_a_ukrainian_proposal_fills_the_ukrainian_name_and_needs_an_english_one', async () => {
    await open();

    expect(component.form.controls.newNameUk.value).toBe('Обласна премія');
    component.save();

    expect(proposals.settle).not.toHaveBeenCalled();
    expect(component.form.controls.newName.hasError('required')).toBe(true);
  });

  it('ac2_adds_the_category_and_refreshes_the_catalogue', async () => {
    proposals.settle.mockReturnValue(of(RESULT));
    await open();
    component.form.controls.newName.setValue(' Regional prize ');

    component.save();

    expect(proposals.settle).toHaveBeenCalledWith({
      name: 'Обласна премія',
      level: 'REGIONAL',
      categoryId: null,
      newName: 'Regional prize',
      newNameUk: 'Обласна премія',
    });
    expect(awards.refreshCategories).toHaveBeenCalled();
    expect(ref.close).toHaveBeenCalledWith(RESULT);
  });

  it('ac2_maps_to_an_existing_category_once_one_is_chosen', async () => {
    proposals.settle.mockReturnValue(of(RESULT));
    await open({ ...GROUP, name: 'Regional prize' });
    expect(component.form.controls.newName.value).toBe('Regional prize');
    component.form.controls.mode.setValue('MAP');
    fixture.detectChanges();

    component.save();
    expect(component.problem()).toBe('admin.proposals.settle.categoryRequired');

    component.category.setValue(13);
    component.save();

    expect(proposals.settle).toHaveBeenCalledWith(
      expect.objectContaining({ categoryId: 13, newName: null, newNameUk: null }),
    );
  });

  it('ac2_a_taken_name_or_a_settled_proposal_is_shown_in_the_dialog', async () => {
    await open();
    component.form.controls.newName.setValue('Ministry Recognition');
    proposals.settle.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 422,
            error: {
              type: 'urn:awards:problem:validation-failed',
              errors: [{ field: 'newName', code: 'taken' }],
            },
          }),
      ),
    );
    component.save();
    expect(component.problem()).toBe('admin.proposals.settle.taken');

    proposals.settle.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 404,
            error: { type: 'urn:awards:problem:proposal-not-found' },
          }),
      ),
    );
    component.save();

    expect(component.problem()).toBe('admin.proposals.settle.gone');
    expect(ref.close).not.toHaveBeenCalled();
  });
});
