import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../../environments/environment';
import { CategoryRef, RecognitionLevel } from '../../awards/awards.service';

/** Awards waiting with one proposed category: one name, case ignored, at one level. */
export interface CategoryProposalGroup {
  name: string;
  level: RecognitionLevel;
  awards: number;
  notes: string[];
}

/** What a proposal becomes: an existing category when `categoryId` is given, otherwise a new one. */
export interface ProposalSettlement {
  name: string;
  level: RecognitionLevel;
  categoryId: number | null;
  newName: string | null;
  newNameUk: string | null;
}

/** The category the awards now have and how many moved. */
export interface SettlementResult {
  category: CategoryRef;
  awards: number;
}

/** Proposed categories waiting for an administrator (`system:configure`). */
@Injectable({ providedIn: 'root' })
export class CategoryProposalsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/category-proposals`;

  /** The waiting proposals, oldest first. */
  list(): Observable<CategoryProposalGroup[]> {
    return this.http.get<CategoryProposalGroup[]>(this.base);
  }

  /** Adds or maps a proposal; its awards follow. */
  settle(settlement: ProposalSettlement): Observable<SettlementResult> {
    return this.http.post<SettlementResult>(`${this.base}/settlement`, settlement);
  }
}
