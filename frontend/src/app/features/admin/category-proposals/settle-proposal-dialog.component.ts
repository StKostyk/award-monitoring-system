import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogClose,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle,
} from '@angular/material/dialog';
import { MatError, MatFormField, MatLabel } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatRadioButton, MatRadioGroup } from '@angular/material/radio';
import { TranslocoPipe } from '@jsverse/transloco';
import { map } from 'rxjs';

import { fieldProblems, problemType } from '../../../core/api/problem';
import { AwardsService, CategoryRef, flattenCategories } from '../../awards/awards.service';
import { CategoryTypeaheadComponent } from '../../awards/category-typeahead/category-typeahead.component';
import { PROPOSAL_NAME_LIMIT } from '../../awards/category-proposal-dialog/category-proposal-dialog.component';
import {
  CategoryProposalGroup,
  CategoryProposalsService,
  SettlementResult,
} from './category-proposals.service';

type SettleMode = 'ADD' | 'MAP';

const CYRILLIC = /\p{Script=Cyrillic}/u;

/**
 * Settles one proposed category: adds it under the root category of its level with an English and a Ukrainian
 * name, or maps it to an existing category. Closes with the outcome once the server accepted it.
 */
@Component({
  selector: 'app-settle-proposal-dialog',
  imports: [
    ReactiveFormsModule,
    CategoryTypeaheadComponent,
    MatButton,
    MatDialogActions,
    MatDialogClose,
    MatDialogContent,
    MatDialogTitle,
    MatError,
    MatFormField,
    MatInput,
    MatLabel,
    MatRadioButton,
    MatRadioGroup,
    TranslocoPipe,
  ],
  templateUrl: './settle-proposal-dialog.component.html',
  styleUrl: './settle-proposal-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SettleProposalDialogComponent {
  private readonly ref =
    inject<MatDialogRef<SettleProposalDialogComponent, SettlementResult>>(MatDialogRef);
  private readonly proposals = inject(CategoryProposalsService);
  private readonly awards = inject(AwardsService);

  readonly group = inject<CategoryProposalGroup>(MAT_DIALOG_DATA);
  readonly limit = PROPOSAL_NAME_LIMIT;
  readonly saving = signal(false);
  readonly problem = signal<string | null>(null);
  readonly categories = toSignal(
    this.awards
      .categories()
      .pipe(map((tree) => flattenCategories(tree).map((item): CategoryRef => item.category))),
    { initialValue: [] as CategoryRef[] },
  );
  readonly form = inject(FormBuilder).nonNullable.group({
    mode: ['ADD' as SettleMode],
    newName: [
      CYRILLIC.test(this.group.name) ? '' : this.group.name,
      [Validators.maxLength(PROPOSAL_NAME_LIMIT)],
    ],
    newNameUk: [
      CYRILLIC.test(this.group.name) ? this.group.name : '',
      [Validators.maxLength(PROPOSAL_NAME_LIMIT)],
    ],
  });
  readonly category = new FormControl<number | null>(null);
  readonly mode = toSignal(this.form.controls.mode.valueChanges, {
    initialValue: 'ADD' as SettleMode,
  });

  /** Sends the settlement; a refused name or category is shown in the dialog. */
  save(): void {
    if (this.saving()) {
      return;
    }
    const { mode, newName, newNameUk } = this.form.getRawValue();
    this.problem.set(null);
    if (mode === 'ADD' && !newName.trim()) {
      this.form.controls.newName.setErrors({ required: true });
      this.form.markAllAsTouched();
      return;
    }
    if (mode === 'MAP' && this.category.value === null) {
      this.category.markAsTouched();
      this.problem.set('admin.proposals.settle.categoryRequired');
      return;
    }
    this.saving.set(true);
    this.proposals
      .settle({
        name: this.group.name,
        level: this.group.level,
        categoryId: mode === 'MAP' ? this.category.value : null,
        newName: mode === 'ADD' ? newName.trim() : null,
        newNameUk: mode === 'ADD' ? newNameUk.trim() || null : null,
      })
      .subscribe({
        next: (result) => {
          this.awards.refreshCategories();
          this.ref.close(result);
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.problem.set(this.problemKey(error));
        },
      });
  }

  private problemKey(error: unknown): string {
    if (fieldProblems(error).some((field) => field.code === 'taken')) {
      return 'admin.proposals.settle.taken';
    }
    return problemType(error) === 'proposal-not-found'
      ? 'admin.proposals.settle.gone'
      : 'admin.proposals.settle.failed';
  }
}
