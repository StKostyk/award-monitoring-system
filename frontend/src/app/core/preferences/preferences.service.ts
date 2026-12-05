import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { environment } from '../../../environments/environment';
import { DashboardPreferences, PreferencesChange } from './dashboard-preferences';

/** The colour scheme and dashboard layouts the signed-in account keeps. */
@Injectable({ providedIn: 'root' })
export class PreferencesService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiUrl}/users/me/dashboard-preferences`;

  read(): Observable<DashboardPreferences> {
    return this.http.get<DashboardPreferences>(this.url);
  }

  /**
   * Changes only the scheme or the dashboards named, so a change from a stale page keeps everything else.
   *
   * @param change the scheme, or the layouts to replace (null restores a dashboard's default)
   * @return the stored preferences after the change
   */
  change(change: PreferencesChange): Observable<DashboardPreferences> {
    return this.http.patch<DashboardPreferences>(this.url, change);
  }
}
