import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogClose,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle,
} from '@angular/material/dialog';
import { MatError, MatFormField, MatHint, MatLabel } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatOption, MatSelect } from '@angular/material/select';
import { TranslocoPipe } from '@jsverse/transloco';

import { CategoryProposal, RECOGNITION_LEVELS, RecognitionLevel } from '../awards.service';

/** The longest proposed name, as the server accepts it. */
export const PROPOSAL_NAME_LIMIT = 100;
/** The longest note to the administrator. */
export const PROPOSAL_NOTE_LIMIT = 500;

/** What the dialog starts with: the text typed in the category field, or an earlier proposal. */
export interface CategoryProposalData {
  name: string;
  level: RecognitionLevel | null;
  note: string | null;
}

/**
 * Asks for a category that is not in the catalogue: its name, the closest level, at which the award is counted
 * until an administrator adds it or chooses an existing one, and an optional note. Closes with the proposal.
 */
@Component({
  selector: 'app-category-proposal-dialog',
  imports: [
    ReactiveFormsModule,
    MatButton,
    MatDialogActions,
    MatDialogClose,
    MatDialogContent,
    MatDialogTitle,
    MatError,
    MatFormField,
    MatHint,
    MatInput,
    MatLabel,
    MatOption,
    MatSelect,
    TranslocoPipe,
  ],
  templateUrl: './category-proposal-dialog.component.html',
  styleUrl: './category-proposal-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryProposalDialogComponent {
  private readonly ref =
    inject<MatDialogRef<CategoryProposalDialogComponent, CategoryProposal>>(MatDialogRef);
  private readonly data = inject<CategoryProposalData>(MAT_DIALOG_DATA);

  readonly levels = [...RECOGNITION_LEVELS].reverse();
  readonly limits = { name: PROPOSAL_NAME_LIMIT, note: PROPOSAL_NOTE_LIMIT };
  readonly form = inject(FormBuilder).nonNullable.group({
    name: [
      this.data.name.slice(0, PROPOSAL_NAME_LIMIT),
      [Validators.required, Validators.maxLength(PROPOSAL_NAME_LIMIT), Validators.pattern(/\S/)],
    ],
    level: [this.data.level as RecognitionLevel | null, Validators.required],
    note: [this.data.note ?? '', Validators.maxLength(PROPOSAL_NOTE_LIMIT)],
  });

  /** Closes with the proposal once the name and the level are given. */
  save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { name, level, note } = this.form.getRawValue();
    this.ref.close({
      name: name.trim(),
      level: level as RecognitionLevel,
      note: note.trim() || null,
    });
  }
}
