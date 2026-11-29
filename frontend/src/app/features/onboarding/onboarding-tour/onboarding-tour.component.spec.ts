import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { signal } from '@angular/core';

import { AuthService } from '../../../core/auth/auth.service';
import { RoleScope, TokenPermissions } from '../../../core/auth/permissions';
import { translations } from '../../analytics/analytics.testing';
import {
  MAX_TOUR_STOPS,
  OnboardingTourComponent,
  placeBubble,
  tourStopsFor,
} from './onboarding-tour.component';

const EMPLOYEE = ['award:create', 'analytics:read:own'];

function tokenPermissions(granted: string[], roleScopes: RoleScope[] = []): TokenPermissions {
  return {
    permissions: granted,
    roleScopes,
    heldScopes: roleScopes,
    delegations: [],
    hasPermission: (permission: string) => granted.includes(permission),
    canGrant: () => false,
  };
}

describe('OnboardingTourComponent', () => {
  let fixture: ComponentFixture<OnboardingTourComponent>;
  let ended: ReturnType<typeof vi.fn<() => void>>;
  let search: HTMLButtonElement;

  beforeEach(async () => {
    search = document.createElement('button');
    search.dataset['testid'] = 'palette-open';
    vi.spyOn(search, 'getBoundingClientRect').mockReturnValue(
      DOMRect.fromRect({ x: 16, y: 80, width: 240, height: 40 }),
    );
    search.scrollIntoView = vi.fn();
    document.body.appendChild(search);
    TestBed.configureTestingModule({
      imports: [OnboardingTourComponent, translations('en')],
      providers: [
        { provide: AuthService, useValue: { permissions: signal(tokenPermissions(EMPLOYEE)) } },
      ],
    });
    fixture = TestBed.createComponent(OnboardingTourComponent);
    ended = vi.fn<() => void>();
    fixture.componentInstance.ended.subscribe(ended);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => search.remove());

  function element(testId: string): HTMLElement | null {
    return fixture.nativeElement.querySelector(`[data-testid="${testId}"]`);
  }

  function next(): void {
    element('tour-next')?.click();
    fixture.detectChanges();
  }

  it('ac9_5_lights_up_search_first_with_the_step_count', () => {
    expect(element('tour-count')?.textContent).toContain('Step 1 of 4');
    expect(element('tour-bubble')?.textContent).toContain('Ctrl K');
    expect(element('tour-spotlight')?.style.top).toBe('74px');
    expect(element('tour-back')).toBeNull();
    expect(document.activeElement).toBe(element('tour-next'));
  });

  it('ac9_5_keeps_the_lit_area_inside_the_window', () => {
    vi.mocked(search.getBoundingClientRect).mockReturnValue(
      DOMRect.fromRect({ x: 0, y: 2, width: 240, height: 40 }),
    );

    fixture.componentInstance.measure();
    fixture.detectChanges();

    expect(element('tour-spotlight')?.style.left).toBe('3px');
    expect(element('tour-spotlight')?.style.top).toBe('3px');
  });

  it('ac9_5_walks_the_award_stops_and_the_switch_and_back', () => {
    next();
    expect(element('tour-bubble')?.dataset['stop']).toBe('newAward');
    expect(element('tour-spotlight')).toBeNull();
    next();
    expect(element('tour-bubble')?.textContent).toContain('In rework');
    next();
    expect(element('tour-count')?.textContent).toContain('Step 4 of 4');
    expect(element('tour-bubble')?.textContent).toContain('Chart / Table');
    expect(element('tour-next')?.textContent).toContain('Done');

    element('tour-back')?.click();
    fixture.detectChanges();

    expect(element('tour-count')?.textContent).toContain('Step 3 of 4');
    expect(ended).not.toHaveBeenCalled();
  });

  it('ac9_5_ends_after_the_last_step', () => {
    next();
    next();
    next();
    next();

    expect(ended).toHaveBeenCalledTimes(1);
  });

  it('ac9_5_ends_on_skip_and_on_escape_once', () => {
    element('tour-skip')?.click();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));

    expect(ended).toHaveBeenCalledTimes(1);
  });

  it('ac9_5_ends_on_escape', () => {
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));

    expect(ended).toHaveBeenCalledTimes(1);
  });
});

describe('tourStopsFor', () => {
  const keys = (permissions: TokenPermissions) => tourStopsFor(permissions).map((stop) => stop.key);

  it('ac14_1_teaches_an_employee_the_award_path', () => {
    expect(keys(tokenPermissions(EMPLOYEE))).toEqual(['search', 'newAward', 'myAwards', 'views']);
  });

  it('ac14_2_adds_the_review_queue_and_unit_analytics_for_a_reviewer_within_the_limit', () => {
    const dean = tokenPermissions(
      [...EMPLOYEE, 'analytics:read:department', 'user:read:scope'],
      [{ role: 'DEAN', organizationId: 9 }],
    );

    expect(keys(dean)).toEqual([
      'search',
      'newAward',
      'myAwards',
      'views',
      'reviews',
      'unitAnalytics',
    ]);
    expect(keys(dean)).toHaveLength(MAX_TOUR_STOPS);
  });

  it('ac14_3_gives_the_administrator_and_the_officer_their_sections', () => {
    expect(keys(tokenPermissions(['user:read:all']))).toEqual(['search', 'navigation', 'users']);
    expect(keys(tokenPermissions(['user:read:all', 'compliance:read']))).toEqual([
      'search',
      'navigation',
      'users',
      'compliance',
    ]);
  });
});

describe('placeBubble', () => {
  const viewport = { width: 1280, height: 800 };
  const size = { width: 320, height: 160 };

  it('puts_the_bubble_beside_a_tall_element', () => {
    expect(placeBubble({ top: 100, left: 0, width: 260, height: 500 }, size, viewport)).toEqual({
      top: 100,
      left: 272,
    });
  });

  it('puts_the_bubble_below_a_short_element_inside_the_window', () => {
    expect(placeBubble({ top: 20, left: 1200, width: 60, height: 40 }, size, viewport)).toEqual({
      top: 72,
      left: 944,
    });
  });

  it('puts_the_bubble_above_an_element_at_the_bottom', () => {
    expect(placeBubble({ top: 700, left: 40, width: 200, height: 40 }, size, viewport)).toEqual({
      top: 528,
      left: 40,
    });
  });
});
