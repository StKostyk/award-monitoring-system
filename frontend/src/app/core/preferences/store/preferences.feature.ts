import { createFeature, createReducer, on } from '@ngrx/store';

import {
  DashboardId,
  DashboardLayouts,
  DashboardPreferences,
  PreferenceField,
  StoredColorScheme,
  toStoredColorScheme,
} from '../dashboard-preferences';
import { PreferencesActions } from './preferences.actions';

export interface PreferencesState {
  status: 'signed-out' | 'loading' | 'loaded' | 'failed';
  colorScheme: StoredColorScheme;
  layouts: DashboardLayouts;
  /** The choice the server last confirmed; a failed save returns its field to it. */
  saved: DashboardPreferences;
  /** The saves still waiting for an answer, per field. */
  pending: Partial<Record<PreferenceField, number>>;
  saveProblem: string | null;
}

export const initialState: PreferencesState = {
  status: 'signed-out',
  colorScheme: 'SYSTEM',
  layouts: {},
  saved: { colorScheme: 'SYSTEM', layouts: {} },
  pending: {},
  saveProblem: null,
};

function queued(state: PreferencesState, field: PreferenceField): PreferencesState['pending'] {
  if (state.status !== 'loaded') {
    return state.pending;
  }
  return { ...state.pending, [field]: (state.pending[field] ?? 0) + 1 };
}

function answered(state: PreferencesState, field: PreferenceField): PreferencesState['pending'] {
  const pending = { ...state.pending };
  const left = (pending[field] ?? 0) - 1;
  if (left > 0) {
    pending[field] = left;
  } else {
    delete pending[field];
  }
  return pending;
}

/** The confirmed value of every field without a save in flight, the screen's value of the others. */
function settled(
  state: PreferencesState,
  saved: DashboardPreferences,
  pending: PreferencesState['pending'],
): Pick<PreferencesState, 'colorScheme' | 'layouts'> {
  const layouts: DashboardLayouts = {};
  const dashboards = new Set([...Object.keys(state.layouts), ...Object.keys(saved.layouts)]);
  for (const dashboard of dashboards as Set<DashboardId>) {
    const layout = pending[dashboard] ? state.layouts[dashboard] : saved.layouts[dashboard];
    if (layout) {
      layouts[dashboard] = layout;
    }
  }
  return { colorScheme: pending.SCHEME ? state.colorScheme : saved.colorScheme, layouts };
}

export const preferencesFeature = createFeature({
  name: 'preferences',
  reducer: createReducer(
    initialState,
    on(PreferencesActions.signedIn, PreferencesActions.loadRetried, (state) => ({
      ...state,
      status: 'loading' as const,
      pending: {},
      saveProblem: null,
    })),
    on(PreferencesActions.signedOut, () => initialState),
    on(PreferencesActions.loaded, (state, { preferences }) => ({
      ...state,
      status: 'loaded' as const,
      colorScheme: preferences.colorScheme,
      layouts: preferences.layouts,
      saved: preferences,
    })),
    on(PreferencesActions.loadFailed, (state) => ({ ...state, status: 'failed' as const })),
    on(PreferencesActions.schemePicked, (state, { scheme }) => ({
      ...state,
      colorScheme: toStoredColorScheme(scheme),
      pending: queued(state, 'SCHEME'),
    })),
    on(PreferencesActions.layoutChanged, (state, { dashboard, layout }) => {
      const layouts = { ...state.layouts };
      if (layout) {
        layouts[dashboard] = layout;
      } else {
        delete layouts[dashboard];
      }
      return { ...state, layouts, pending: queued(state, dashboard) };
    }),
    on(PreferencesActions.saved, (state, { preferences, field }) => {
      const pending = answered(state, field);
      return {
        ...state,
        ...settled(state, preferences, pending),
        saved: preferences,
        pending,
        saveProblem: field === 'SCHEME' ? state.saveProblem : null,
      };
    }),
    on(PreferencesActions.saveFailed, (state, { problem, field }) => {
      const pending = answered(state, field);
      return {
        ...state,
        ...settled(state, state.saved, pending),
        pending,
        saveProblem: field === 'SCHEME' ? state.saveProblem : problem,
      };
    }),
  ),
});
