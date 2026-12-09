import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { of, throwError } from 'rxjs';

import { LanguageService } from '../../../core/i18n/language.service';
import { CategoryProposalsComponent } from './category-proposals.component';
import { CategoryProposalGroup, CategoryProposalsService } from './category-proposals.service';
import { SettleProposalDialogComponent } from './settle-proposal-dialog.component';

const REGIONAL: CategoryProposalGroup = {
  name: 'Обласна премія',
  level: 'REGIONAL',
  awards: 2,
  notes: ['Вручає обласна рада'],
};
const LOCAL: CategoryProposalGroup = {
  name: 'Міська відзнака',
  level: 'LOCAL',
  awards: 1,
  notes: [],
};

describe('CategoryProposalsComponent', () => {
  let fixture: ComponentFixture<CategoryProposalsComponent>;
  const service = { list: vi.fn(), settle: vi.fn() };
  const dialog = { open: vi.fn() };
  const snackBar = { open: vi.fn() };

  async function open(): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [
        CategoryProposalsComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: { uk: {} },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [
        { provide: CategoryProposalsService, useValue: service },
        { provide: MatDialog, useValue: dialog },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: LanguageService, useValue: { current: () => 'uk' } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(CategoryProposalsComponent);
    fixture.detectChanges();
  }

  function rows(): HTMLElement[] {
    return Array.from(fixture.nativeElement.querySelectorAll('[data-testid="proposal"]'));
  }

  beforeEach(() => {
    service.list.mockReset();
    dialog.open.mockReset();
    snackBar.open.mockReset();
  });

  it('ac2_lists_each_waiting_proposal_with_its_level_count_and_notes', async () => {
    service.list.mockReturnValue(of([REGIONAL, LOCAL]));
    await open();

    expect(rows()).toHaveLength(2);
    expect(rows()[0].textContent).toContain('Обласна премія');
    expect(rows()[0].textContent).toContain('categories.levels.REGIONAL');
    expect(rows()[0].textContent).toContain('Вручає обласна рада');
  });

  it('ac2_a_settled_proposal_leaves_the_list_and_names_its_category', async () => {
    service.list.mockReturnValue(of([REGIONAL, LOCAL]));
    dialog.open.mockReturnValue({
      afterClosed: () =>
        of({
          awards: 2,
          category: {
            id: 120,
            name: 'Regional prize',
            nameUk: 'Обласна премія',
            level: 'REGIONAL',
          },
        }),
    });
    await open();

    rows()[0].querySelector<HTMLElement>('[data-testid="proposal-settle"]')?.click();
    fixture.detectChanges();

    expect(dialog.open).toHaveBeenCalledWith(
      SettleProposalDialogComponent,
      expect.objectContaining({ data: REGIONAL }),
    );
    expect(rows()).toHaveLength(1);
    expect(snackBar.open).toHaveBeenCalledWith('admin.proposals.settled', undefined, {
      duration: 5000,
    });
  });

  it('ac2_shows_an_empty_page_and_a_retry_after_a_failure', async () => {
    service.list.mockReturnValue(throwError(() => new Error('offline')));
    await open();
    expect(fixture.nativeElement.querySelector('[data-testid="proposals-retry"]')).not.toBeNull();

    service.list.mockReturnValue(of([]));
    fixture.nativeElement.querySelector('[data-testid="proposals-retry"]').click();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('admin.proposals.empty');
  });
});
