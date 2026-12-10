import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { LanguageService } from '../../../core/i18n/language.service';
import { EmptyStateComponent } from '../../../shared/empty-state/empty-state.component';
import { PageHeaderComponent } from '../../../shared/layout/page-header.component';
import { categoryName } from '../../awards/awards.service';
import {
  CategoryProposalGroup,
  CategoryProposalsService,
  SettlementResult,
} from './category-proposals.service';
import { SettleProposalDialogComponent } from './settle-proposal-dialog.component';

/**
 * Categories proposed by the people entering awards, waiting for an administrator to add them to the catalogue
 * or map them to an existing category (9.2.19).
 */
@Component({
  selector: 'app-category-proposals',
  imports: [EmptyStateComponent, MatButton, PageHeaderComponent, TranslocoPipe],
  templateUrl: './category-proposals.component.html',
  styleUrl: './category-proposals.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryProposalsComponent {
  private readonly service = inject(CategoryProposalsService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);

  readonly groups = signal<CategoryProposalGroup[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);

  constructor() {
    this.load();
  }

  /** Reads the waiting proposals again. */
  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.service.list().subscribe({
      next: (groups) => {
        this.groups.set(groups);
        this.loading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.loading.set(false);
      },
    });
  }

  /**
   * Opens the settlement of one proposal; a settled proposal leaves the list.
   *
   * @param group the proposal
   */
  settle(group: CategoryProposalGroup): void {
    this.dialog
      .open(SettleProposalDialogComponent, { data: group, width: '520px' })
      .afterClosed()
      .subscribe((result?: SettlementResult) => {
        if (!result) {
          return;
        }
        this.groups.update((groups) => groups.filter((item) => item !== group));
        this.snackBar.open(
          this.transloco.translate('admin.proposals.settled', {
            count: result.awards,
            category: categoryName(result.category, this.language.current()),
          }),
          undefined,
          { duration: 5000 },
        );
      });
  }
}
