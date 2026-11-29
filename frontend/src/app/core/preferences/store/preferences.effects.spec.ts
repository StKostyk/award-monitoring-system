import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { provideMockActions } from '@ngrx/effects/testing';
import { Action } from '@ngrx/store';
import { MockStore, provideMockStore } from '@ngrx/store/testing';
import { Subject, firstValueFrom, of, take, throwError, toArray } from 'rxjs';
import { vi } from 'vitest';

import { AuthService } from '../../auth/auth.service';
import { UserProfile } from '../../auth/user-profile';
import { ColorSchemeService } from '../../brand/color-scheme.service';
import { DashboardPreferences, arrange } from '../dashboard-preferences';
import { PreferencesService } from '../preferences.service';
import { PreferencesActions } from './preferences.actions';
import { PreferencesEffects } from './preferences.effects';
import { PreferencesState, initialState, preferencesFeature } from './preferences.feature';

const SCHEME_FAILED = 'Не вдалося зберегти тему';

const STORED: DashboardPreferences = {
  colorScheme: 'DARK',
  layouts: { MY_AWARDS: { order: ['RANK'], hidden: ['KPI'] } },
};

describe('PreferencesEffects', () => {
  let actions$: Subject<Action>;
  let effects: PreferencesEffects;
  let store: MockStore;
  const profile = signal<UserProfile | null>(null);
  const api = { read: vi.fn(), change: vi.fn() };
  const scheme = { use: vi.fn() };
  const snackBar = { open: vi.fn() };

  beforeEach(() => {
    actions$ = new Subject<Action>();
    profile.set(null);
    api.read.mockReset().mockReturnValue(of(STORED));
    api.change.mockReset().mockReturnValue(of({ colorScheme: 'LIGHT', layouts: STORED.layouts }));
    snackBar.open.mockReset();
    scheme.use.mockReset();
    TestBed.configureTestingModule({
      imports: [
        TranslocoTestingModule.forRoot({
          langs: { uk: { app: { scheme: { saveFailed: SCHEME_FAILED } } } },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
          preloadLangs: true,
        }),
      ],
      providers: [
        PreferencesEffects,
        provideMockActions(() => actions$),
        provideMockStore({ initialState: { preferences: initialState } }),
        { provide: PreferencesService, useValue: api },
        { provide: ColorSchemeService, useValue: scheme },
        { provide: AuthService, useValue: { profile } },
        { provide: MatSnackBar, useValue: snackBar },
      ],
    });
    effects = TestBed.inject(PreferencesEffects);
    store = TestBed.inject(MockStore);
  });

  function withState(state: Partial<PreferencesState>): void {
    store.setState({ preferences: { ...initialState, ...state } });
  }

  it('ac1_2_loads_after_the_profile_and_resets_on_sign_out', async () => {
    const session = firstValueFrom(effects.session$.pipe(take(3), toArray()));
    TestBed.tick();
    profile.set({ id: 7 } as UserProfile);
    TestBed.tick();
    profile.set({ id: 7, firstName: 'Changed' } as UserProfile);
    TestBed.tick();
    profile.set(null);
    TestBed.tick();

    expect(await session).toEqual([
      PreferencesActions.signedOut(),
      PreferencesActions.signedIn(),
      PreferencesActions.signedOut(),
    ]);
  });

  it('ac1_2_reads_the_preferences_and_reports_a_failed_read', async () => {
    const loaded = firstValueFrom(effects.load$);
    actions$.next(PreferencesActions.signedIn());

    expect(await loaded).toEqual(PreferencesActions.loaded({ preferences: STORED }));

    api.read.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    const failed = firstValueFrom(effects.load$);
    actions$.next(PreferencesActions.loadRetried());

    expect(await failed).toEqual(PreferencesActions.loadFailed());
  });

  it('ac1_2_applies_the_stored_scheme_once_loaded', () => {
    effects.applyStored$.subscribe();
    actions$.next(PreferencesActions.loaded({ preferences: STORED }));

    expect(scheme.use).toHaveBeenCalledWith('dark');
  });

  it('ac1_applies_a_picked_scheme_and_saves_only_the_scheme', async () => {
    effects.applyPicked$.subscribe();
    withState({ status: 'loaded', colorScheme: 'LIGHT', layouts: STORED.layouts });
    const saved = firstValueFrom(effects.save$);
    actions$.next(PreferencesActions.schemePicked({ scheme: 'light' }));

    expect(scheme.use).toHaveBeenCalledWith('light');
    expect(api.change).toHaveBeenCalledWith({ colorScheme: 'LIGHT' });
    expect(await saved).toEqual(
      PreferencesActions.saved({
        preferences: { colorScheme: 'LIGHT', layouts: STORED.layouts },
        field: 'SCHEME',
      }),
    );
  });

  it('ac2_saves_only_the_changed_dashboard_and_null_for_a_reset', async () => {
    withState({ status: 'loaded' });
    const layout = { order: ['TOP'], hidden: [] };
    const first = firstValueFrom(effects.save$);
    actions$.next(PreferencesActions.layoutChanged({ dashboard: 'HALL_OF_FAME', layout }));
    await first;
    const second = firstValueFrom(effects.save$);
    actions$.next(PreferencesActions.layoutChanged({ dashboard: 'MY_AWARDS', layout: null }));
    await second;

    expect(api.change.mock.calls).toEqual([
      [{ layouts: { HALL_OF_FAME: layout } }],
      [{ layouts: { MY_AWARDS: null } }],
    ]);
  });

  it('ac1_2_keeps_a_scheme_in_the_browser_only_while_signed_out', () => {
    const results: Action[] = [];
    effects.save$.subscribe((action) => results.push(action));
    actions$.next(PreferencesActions.schemePicked({ scheme: 'dark' }));

    expect(api.change).not.toHaveBeenCalled();
    expect(results).toEqual([]);
  });

  it('ac3_reports_a_failed_layout_save_without_a_scheme_notice', async () => {
    withState({ status: 'loaded' });
    api.change.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            error: { type: 'urn:awards:problem:invalid-parameter' },
            status: 400,
          }),
      ),
    );
    const failed = firstValueFrom(effects.save$);
    actions$.next(PreferencesActions.layoutChanged({ dashboard: 'MY_AWARDS', layout: null }));

    expect(await failed).toEqual(
      PreferencesActions.saveFailed({ problem: 'invalid-parameter', field: 'MY_AWARDS' }),
    );
  });

  it('ac3_restores_the_saved_scheme_and_tells_the_user_when_its_save_fails', async () => {
    effects.applyConfirmed$.subscribe();
    withState({ status: 'loaded', colorScheme: 'DARK' });
    api.change.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 0 })));
    const failed = firstValueFrom(effects.save$);
    actions$.next(PreferencesActions.schemePicked({ scheme: 'light' }));
    const action = await failed;
    actions$.next(action);

    expect(action).toEqual(PreferencesActions.saveFailed({ problem: 'network', field: 'SCHEME' }));
    expect(scheme.use).toHaveBeenLastCalledWith('dark');
    expect(snackBar.open).toHaveBeenCalledExactlyOnceWith(SCHEME_FAILED, undefined, {
      duration: 8000,
    });
  });

  it('ac3_a_layout_answer_applies_the_confirmed_scheme_without_a_notice', () => {
    effects.applyConfirmed$.subscribe();
    withState({ status: 'loaded', colorScheme: 'LIGHT' });
    actions$.next(PreferencesActions.saveFailed({ problem: 'unknown', field: 'MY_AWARDS' }));
    actions$.next(PreferencesActions.saved({ preferences: STORED, field: 'HALL_OF_FAME' }));

    expect(scheme.use).toHaveBeenCalledTimes(2);
    expect(scheme.use).toHaveBeenCalledWith('light');
    expect(snackBar.open).not.toHaveBeenCalled();
  });
});

describe('preferencesFeature', () => {
  const reducer = preferencesFeature.reducer;
  const fame = { order: ['TOP'], hidden: [] };

  it('ac1_3_keeps_the_loaded_preferences_and_the_changed_layouts', () => {
    const loading = reducer(initialState, PreferencesActions.signedIn());

    expect(loading.status).toBe('loading');

    const loaded = reducer(loading, PreferencesActions.loaded({ preferences: STORED }));

    expect(loaded).toMatchObject({
      status: 'loaded',
      colorScheme: 'DARK',
      layouts: STORED.layouts,
    });

    const picked = reducer(loaded, PreferencesActions.schemePicked({ scheme: 'system' }));

    expect(picked.colorScheme).toBe('SYSTEM');

    const moved = reducer(
      picked,
      PreferencesActions.layoutChanged({ dashboard: 'HALL_OF_FAME', layout: fame }),
    );

    expect(Object.keys(moved.layouts)).toEqual(['MY_AWARDS', 'HALL_OF_FAME']);

    const reset = reducer(
      moved,
      PreferencesActions.layoutChanged({ dashboard: 'MY_AWARDS', layout: null }),
    );

    expect(reset.layouts).toEqual({ HALL_OF_FAME: fame });
    expect(reset.pending).toEqual({ SCHEME: 1, HALL_OF_FAME: 1, MY_AWARDS: 1 });
    expect(reducer(reset, PreferencesActions.loadFailed()).status).toBe('failed');
    expect(reducer(reset, PreferencesActions.signedOut())).toEqual(initialState);
  });

  it('ac3_a_failed_save_rolls_back_only_its_field_and_keeps_the_queued_edits', () => {
    const loaded = reducer(initialState, PreferencesActions.loaded({ preferences: STORED }));
    const edited = [
      PreferencesActions.schemePicked({ scheme: 'light' }),
      PreferencesActions.layoutChanged({ dashboard: 'MY_AWARDS', layout: null }),
      PreferencesActions.layoutChanged({ dashboard: 'HALL_OF_FAME', layout: fame }),
    ].reduce(reducer, loaded);

    const schemeFailed = reducer(
      edited,
      PreferencesActions.saveFailed({ problem: 'network', field: 'SCHEME' }),
    );

    expect(schemeFailed).toMatchObject({
      colorScheme: 'DARK',
      layouts: { HALL_OF_FAME: fame },
      saveProblem: null,
    });

    const layoutFailed = reducer(
      schemeFailed,
      PreferencesActions.saveFailed({ problem: 'network', field: 'MY_AWARDS' }),
    );

    expect(layoutFailed).toMatchObject({
      layouts: { MY_AWARDS: STORED.layouts.MY_AWARDS, HALL_OF_FAME: fame },
      saveProblem: 'network',
    });

    const confirmed = reducer(
      layoutFailed,
      PreferencesActions.saved({
        preferences: { colorScheme: 'DARK', layouts: { ...STORED.layouts, HALL_OF_FAME: fame } },
        field: 'HALL_OF_FAME',
      }),
    );

    expect(confirmed).toMatchObject({
      layouts: { ...STORED.layouts, HALL_OF_FAME: fame },
      pending: {},
      saveProblem: null,
    });
  });

  it('ac1_a_confirmed_save_brings_in_the_fields_of_another_device_but_keeps_a_pending_edit', () => {
    const loaded = reducer(initialState, PreferencesActions.loaded({ preferences: STORED }));
    const edited = [
      PreferencesActions.schemePicked({ scheme: 'light' }),
      PreferencesActions.schemePicked({ scheme: 'system' }),
    ].reduce(reducer, loaded);

    const first = reducer(
      edited,
      PreferencesActions.saved({
        preferences: { colorScheme: 'LIGHT', layouts: { HALL_OF_FAME: fame } },
        field: 'SCHEME',
      }),
    );

    expect(first).toMatchObject({
      colorScheme: 'SYSTEM',
      layouts: { HALL_OF_FAME: fame },
      pending: { SCHEME: 1 },
    });
    expect(first.layouts.MY_AWARDS).toBeUndefined();
  });
});

describe('arrange', () => {
  const widgets = ['KPI', 'TREND', 'RANK', 'TOP'];

  it('ac1_5_puts_the_widgets_a_stored_order_misses_after_it_in_default_order', () => {
    expect(arrange(widgets, { order: ['RANK', 'KPI'], hidden: [] })).toEqual([
      'RANK',
      'KPI',
      'TREND',
      'TOP',
    ]);
  });

  it('ac1_5_drops_unknown_and_repeated_names_and_falls_back_to_the_default', () => {
    expect(arrange(widgets, { order: ['GONE', 'TOP', 'TOP'], hidden: [] })).toEqual([
      'TOP',
      'KPI',
      'TREND',
      'RANK',
    ]);
    expect(arrange(widgets, undefined)).toEqual(widgets);
  });
});
