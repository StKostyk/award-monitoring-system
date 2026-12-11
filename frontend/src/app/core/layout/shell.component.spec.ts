import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { MockStore, provideMockStore } from '@ngrx/store/testing';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';

import { DelegationsService } from '../../features/delegations/delegations.service';
import {
  ErasureRequest,
  PrivacyCentreService,
} from '../../features/privacy/privacy-centre.service';
import { AuthService } from '../auth/auth.service';
import { NO_PERMISSIONS, readPermissions } from '../auth/permissions';
import { BrandService, LocalizedText } from '../brand/brand.service';
import { LanguageService } from '../i18n/language.service';
import { NotificationApi } from '../notifications/notification.api';
import { PreferencesActions } from '../preferences/store/preferences.actions';
import { NARROW_SCREEN } from '../../shared/touch';
import { CommandPaletteService } from './command-palette.service';
import { ShellComponent } from './shell.component';

const dean = { id: 2, firstName: 'Мартин', lastName: 'Мартинюк', email: 'dean.fmi@chnu.edu.ua' };

function delegation(state: 'active' | 'revoked') {
  return {
    id: 1,
    role: 'DEAN' as const,
    organization: {
      id: 9,
      name: 'Faculty',
      nameUk: 'Факультет математики',
      code: 'FMI',
      type: 'FACULTY' as const,
    },
    delegator: dean,
    delegate: {
      id: 3,
      firstName: 'Аліна',
      lastName: 'Секретар',
      email: 'secretary.fmi@chnu.edu.ua',
    },
    validFrom: '2026-09-24',
    validTo: '2026-10-08',
    reason: null,
    state,
    createdAt: '2026-09-24T08:00:00Z',
    revokedAt: null,
  };
}

function tokenWith(claims: Record<string, unknown>): string {
  return `header.${btoa(JSON.stringify(claims))}.signature`;
}

describe('ShellComponent', () => {
  const auth = {
    isAuthenticated: signal(true),
    fullName: computed(() => 'Martyn Martyniuk'),
    permissions: signal(NO_PERMISSIONS),
    profile: signal<{ firstName: string; lastName: string; roles: { role: string }[] } | null>({
      firstName: 'Martyn',
      lastName: 'Martyniuk',
      roles: [{ role: 'LECTURER' }],
    }),
    logout: vi.fn().mockResolvedValue(undefined),
    login: vi.fn(),
  };
  const language = { toggle: vi.fn(), current: () => 'uk' };
  const delegations = { list: vi.fn().mockReturnValue(of({ given: [], received: [] })) };
  const notifications = {
    unreadCount: vi.fn().mockReturnValue(of(3)),
    list: vi.fn().mockReturnValue(of({ content: [], totalElements: 0 })),
  };
  const privacy = {
    erasure: signal<ErasureRequest | null>(null),
    summary: vi.fn().mockReturnValue(of({})),
    forgetErasure: vi.fn(),
  };
  const layout = new BehaviorSubject<BreakpointState>({ matches: true, breakpoints: {} });
  const brands = {
    brand: signal({
      id: 'chnu',
      name: { uk: 'Облік нагород ЧНУ', en: 'ChNU Awards' },
      organization: { uk: 'Чернівецький університет', en: 'Chernivtsi University' },
      logo: 'brand/chnu/logo.svg',
    }),
    text: (text: LocalizedText) => text.uk,
  };

  const palette = { listen: vi.fn(), open: vi.fn() };

  beforeEach(async () => {
    palette.listen.mockClear();
    palette.open.mockClear();
    auth.logout.mockClear();
    auth.permissions.set(NO_PERMISSIONS);
    language.toggle.mockClear();
    delegations.list.mockClear();
    privacy.erasure.set(null);
    privacy.summary.mockClear();
    privacy.forgetErasure.mockClear();
    delegations.list.mockReturnValue(of({ given: [], received: [] }));
    layout.next({ matches: true, breakpoints: {} });
    document.documentElement.removeAttribute('data-color-scheme');
    await TestBed.configureTestingModule({
      imports: [
        ShellComponent,
        TranslocoTestingModule.forRoot({
          langs: {
            uk: {
              app: {
                language: 'EN',
                logout: 'Вийти',
                menu: 'Меню',
                home: 'Головна',
                newAward: 'Нова нагорода',
                palette: { open: 'Пошук і переходи' },
                scheme: { title: 'Тема', system: 'Як на пристрої', light: 'Світла', dark: 'Темна' },
              },
              admin: { users: { title: 'Користувачі' }, import: { title: 'Імпорт нагород' } },
              notifications: {
                bell: 'Сповіщення',
                bellUnread: 'Сповіщення, непрочитаних: {{count}}',
              },
              delegations: {
                title: 'Мої делегування',
                actingFor: 'Діє за дорученням: {{name}}',
              },
              compliance: { title: 'Відповідність' },
              privacy: {
                centre: { menu: 'Конфіденційність і мої дані' },
                erasure: {
                  banner: 'Ваш обліковий запис буде видалено {{date}}.',
                  bannerLink: 'Скасувати',
                },
              },
            },
          },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [
        provideRouter([{ path: '**', children: [] }]),
        provideMockStore(),
        { provide: AuthService, useValue: auth },
        { provide: LanguageService, useValue: language },
        { provide: DelegationsService, useValue: delegations },
        { provide: PrivacyCentreService, useValue: privacy },
        { provide: NotificationApi, useValue: notifications },
        { provide: BrandService, useValue: brands },
        { provide: BreakpointObserver, useValue: { observe: () => layout } },
        { provide: CommandPaletteService, useValue: palette },
      ],
    }).compileComponents();
  });

  it('ac12 shows the signed-in user and the logout button', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector('[data-testid="user-name"]')?.textContent).toContain(
      'Martyn Martyniuk',
    );
    (element.querySelector('[data-testid="logout"]') as HTMLButtonElement).click();

    expect(auth.logout).toHaveBeenCalled();
  });

  it('ac1_1_puts_the_tools_and_the_bell_after_the_user_at_the_foot_of_the_sidebar', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const side = element.querySelector('[data-testid="side-nav"]') as HTMLElement;
    const bell = side.querySelector('[data-testid="notification-bell"]') as HTMLElement;
    const account = side.querySelector('[data-testid="user-menu"]') as HTMLElement;

    expect(account.compareDocumentPosition(bell) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(bell.getAttribute('aria-label')).toBe('Сповіщення, непрочитаних: 3');
    for (const tool of ['palette-open', 'language-toggle', 'color-scheme-menu', 'logout']) {
      expect(side.querySelector(`[data-testid="${tool}"]`)).not.toBeNull();
    }
    expect(account.querySelector('.shell__avatar')!.textContent).toBe('MM');
  });

  it('ac17 toggles the language from the toolbar', () => {
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    (
      fixture.nativeElement.querySelector('[data-testid="language-toggle"]') as HTMLButtonElement
    ).click();

    expect(language.toggle).toHaveBeenCalled();
  });

  it('ac2_10_shows_the_users_entry_only_to_callers_who_may_open_the_directory', () => {
    auth.isAuthenticated.set(true);
    const anonymous = TestBed.createComponent(ShellComponent);
    anonymous.detectChanges();

    expect(anonymous.nativeElement.querySelector('[data-testid="nav-users"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ permissions: ['user:read:scope'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('[data-testid="nav-users"]');

    expect(link.getAttribute('href')).toBe('/admin/users');
    expect(link.textContent).toContain('Користувачі');
  });

  it('ac5_1_shows_the_import_entry_only_to_a_faculty_secretary_or_dean', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['user:read:scope'] })));
    const reader = TestBed.createComponent(ShellComponent);
    reader.detectChanges();

    expect(reader.nativeElement.querySelector('[data-testid="nav-import"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['FACULTY_SECRETARY:9'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('[data-testid="nav-import"]');

    expect(link.getAttribute('href')).toBe('/admin/import');
    expect(link.textContent).toContain('Імпорт нагород');
  });

  it('ac2_shows_my_awards_only_to_a_holder_of_award_create', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:read:own'] })));
    const oversight = TestBed.createComponent(ShellComponent);
    oversight.detectChanges();

    expect(oversight.nativeElement.querySelector('[data-testid="nav-awards"]')).toBeNull();

    auth.permissions.set(
      readPermissions(tokenWith({ permissions: ['award:read:own', 'award:create'] })),
    );
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[data-testid="nav-awards"]').getAttribute('href'),
    ).toBe('/awards');
  });

  it('ac3_offers_home_only_to_a_visitor_without_a_role_home', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['analytics:read:own'] })));
    const employee = TestBed.createComponent(ShellComponent);
    employee.detectChanges();

    expect(employee.nativeElement.querySelector('[data-testid="nav-home"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:read:own'] })));
    const pending = TestBed.createComponent(ShellComponent);
    pending.detectChanges();

    expect(pending.nativeElement.querySelector('[data-testid="nav-home"]')).not.toBeNull();
  });

  it('ac2_4_shows_my_dashboard_to_a_holder_of_analytics_read_own', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:read:own'] })));
    const without = TestBed.createComponent(ShellComponent);
    without.detectChanges();

    expect(without.nativeElement.querySelector('[data-testid="nav-dashboard"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ permissions: ['analytics:read:own'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[data-testid="nav-dashboard"]').getAttribute('href'),
    ).toBe('/dashboard');
  });

  it('ac2_1_shows_unit_analytics_to_a_holder_of_analytics_read_department', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['analytics:read:own'] })));
    const without = TestBed.createComponent(ShellComponent);
    without.detectChanges();

    expect(without.nativeElement.querySelector('[data-testid="nav-unit-analytics"]')).toBeNull();

    auth.permissions.set(
      readPermissions(tokenWith({ permissions: ['analytics:read:department'] })),
    );
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement
        .querySelector('[data-testid="nav-unit-analytics"]')
        .getAttribute('href'),
    ).toBe('/analytics');
  });

  it('ac12_6_offers_a_rector_one_analytics_entry_for_the_university_and_the_units', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(
      readPermissions(
        tokenWith({ permissions: ['analytics:read:department', 'analytics:read:university'] }),
      ),
    );
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    const entries = fixture.nativeElement.querySelectorAll('a[href^="/analytics"]');
    expect(entries.length).toBe(1);
    expect(entries[0].getAttribute('data-testid')).toBe('nav-unit-analytics');
    expect(entries[0].textContent).toContain('titles.analytics');
  });

  it('ac3_3_lists_the_hall_of_fame_for_a_rector_or_dean_only', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['FACULTY_SECRETARY:9'] })));
    const secretary = TestBed.createComponent(ShellComponent);
    secretary.detectChanges();

    expect(secretary.nativeElement.querySelector('[data-testid="nav-hall-of-fame"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['DEAN:9'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[data-testid="nav-hall-of-fame"]').getAttribute('href'),
    ).toBe('/hall-of-fame');
  });

  it('ac5_1_lists_the_command_centre_for_a_secretary_or_dean_only', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['EMPLOYEE:5'] })));
    const employee = TestBed.createComponent(ShellComponent);
    employee.detectChanges();

    expect(employee.nativeElement.querySelector('[data-testid="nav-command-centre"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['FACULTY_SECRETARY:9'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(
      fixture.nativeElement
        .querySelector('[data-testid="nav-command-centre"]')
        .getAttribute('href'),
    ).toBe('/command-centre');
  });

  it('ac3_6_shows_the_delegations_entry_only_to_a_holder_of_an_approval_role', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['EMPLOYEE:64'] })));
    const employee = TestBed.createComponent(ShellComponent);
    employee.detectChanges();

    expect(employee.nativeElement.querySelector('[data-testid="nav-delegations"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['DEAN:9'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('[data-testid="nav-delegations"]');

    expect(link.getAttribute('href')).toBe('/delegations');
    expect(link.textContent).toContain('Мої делегування');
  });

  it('ac2_5_shows_the_compliance_entry_only_to_the_gdpr_officer', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['user:read:all'] })));
    const administrator = TestBed.createComponent(ShellComponent);
    administrator.detectChanges();

    expect(administrator.nativeElement.querySelector('[data-testid="nav-compliance"]')).toBeNull();

    auth.permissions.set(readPermissions(tokenWith({ permissions: ['compliance:read'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('[data-testid="nav-compliance"]');

    expect(link.getAttribute('href')).toBe('/compliance');
    expect(link.textContent).toContain('Відповідність');
  });

  it('ac1_shows_the_privacy_centre_in_the_side_menu_to_every_signed_in_person', () => {
    auth.isAuthenticated.set(false);
    const anonymous = TestBed.createComponent(ShellComponent);
    anonymous.detectChanges();

    expect(anonymous.nativeElement.querySelector('[data-testid="nav-privacy-centre"]')).toBeNull();

    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const link = fixture.nativeElement.querySelector('[data-testid="nav-privacy-centre"]');

    expect(link.getAttribute('href')).toBe('/privacy');
    expect(link.textContent).toContain('Конфіденційність і мої дані');
  });

  it('ac3_6_names_the_delegator_while_a_received_delegation_is_active', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(
      readPermissions(
        tokenWith({ role_scopes: ['FACULTY_SECRETARY:9', 'DEAN:9'], delegations: ['DEAN:9:2'] }),
      ),
    );
    delegations.list.mockReturnValue(of({ given: [], received: [delegation('active')] }));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(delegations.list).toHaveBeenCalledWith('active');
    expect(fixture.nativeElement.querySelector('[data-testid="acting-for"]').textContent).toContain(
      'Діє за дорученням: Мартин Мартинюк',
    );
  });

  it('ac3_2_ac3_3_keeps_the_banner_away_without_a_delegation_in_the_token', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ role_scopes: ['FACULTY_SECRETARY:9'] })));
    delegations.list.mockReturnValue(of({ given: [], received: [delegation('revoked')] }));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(delegations.list).not.toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('[data-testid="acting-for"]')).toBeNull();
  });

  it('hides the user controls when anonymous', () => {
    auth.isAuthenticated.set(false);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="logout"]')).toBeNull();
  });

  it('ac2_5_offers_an_anonymous_visitor_to_sign_in_and_come_back', () => {
    auth.isAuthenticated.set(false);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const router = TestBed.inject(Router);
    vi.spyOn(router, 'url', 'get').mockReturnValue('/public/achievements?year=2025');

    (fixture.nativeElement.querySelector('[data-testid="login"]') as HTMLButtonElement).click();

    expect(auth.login).toHaveBeenCalledWith('/public/achievements?year=2025');
    expect(fixture.nativeElement.querySelector('[data-testid="language-toggle"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="nav-achievements"]')).toBeNull();
  });

  it('ac2_5_a_signed_in_user_gets_no_sign_in_button', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="login"]')).toBeNull();
  });

  it('ac3_shows_the_brand_name_organization_and_logo_in_the_side_menu', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const nav: HTMLElement = fixture.nativeElement.querySelector('[data-testid="side-nav"]');

    expect(nav.textContent).toContain('Облік нагород ЧНУ');
    expect(nav.textContent).toContain('Чернівецький університет');
    expect(nav.querySelector('img')?.getAttribute('src')).toBe('brand/chnu/logo.svg');
  });

  it('ac8_1_links_the_side_menu_logo_to_the_home_of_a_signed_in_person', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const logo: HTMLAnchorElement | null = fixture.nativeElement.querySelector(
      '[data-testid="side-nav"] [data-testid="home-logo"]',
    );

    expect(logo?.tagName).toBe('A');
    expect(logo?.getAttribute('href')).toBe('/');
    expect(logo?.hasAttribute('aria-label')).toBe(false);
    expect(logo?.textContent).toContain('Облік нагород ЧНУ');
  });

  it('ac8_2_closes_the_drawer_when_the_logo_is_chosen_on_a_phone', async () => {
    auth.isAuthenticated.set(true);
    layout.next({ matches: false, breakpoints: {} });
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const drawer = () => element.querySelector('mat-sidenav') as HTMLElement;
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/awards');

    (element.querySelector('[data-testid="nav-toggle"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(drawer().classList).toContain('mat-drawer-opened');

    (element.querySelector('[data-testid="home-logo"]') as HTMLElement).click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(router.url).toBe('/');
    expect(drawer().classList).not.toContain('mat-drawer-opened');
  });

  it('ac1_1_ac1_2_makes_the_sidebar_the_banner_and_a_phone_the_slim_bar', () => {
    auth.isAuthenticated.set(true);
    const wide = TestBed.createComponent(ShellComponent);
    wide.detectChanges();
    const banners = wide.nativeElement.querySelectorAll('[role="banner"]');

    expect(banners).toHaveLength(1);
    expect(banners[0].dataset['testid']).toBe('side');
    expect(banners[0].querySelector('[data-testid="home-logo"]')).not.toBeNull();

    layout.next({ matches: false, breakpoints: { [NARROW_SCREEN]: true } });
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const banner: HTMLElement = fixture.nativeElement.querySelector('[role="banner"]');

    expect(banner.classList).toContain('shell__toolbar');
    expect(banner.querySelector('[data-testid="nav-toggle"]')).not.toBeNull();
    expect(banner.querySelector('[data-testid="page-title"]')!.textContent).toContain(
      'Облік нагород ЧНУ',
    );
    expect(banner.querySelector('[data-testid="user-menu"]')).toBeNull();
    expect(fixture.nativeElement.querySelectorAll('[role="banner"]')).toHaveLength(1);
    const side = fixture.nativeElement.querySelector('[data-testid="side"]') as HTMLElement;
    expect(side.getAttribute('role')).toBe('region');
    expect(side.getAttribute('aria-label')).toBe('Меню');
  });

  it('ac5_keeps_the_side_menu_open_on_a_wide_screen', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector('[data-testid="nav-toggle"]')).toBeNull();
    expect(element.querySelector('[data-testid="brand"]')).toBeNull();
    expect(element.querySelector('[data-testid="nav-home"]')?.textContent).toContain('Головна');
    expect(element.querySelector('mat-sidenav')?.classList).toContain('mat-drawer-opened');
  });

  it('ac5_opens_the_drawer_from_the_menu_button_and_closes_it_when_a_link_is_chosen', async () => {
    auth.isAuthenticated.set(true);
    layout.next({ matches: false, breakpoints: {} });
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const drawer = () => element.querySelector('mat-sidenav') as HTMLElement;

    expect(drawer().classList).not.toContain('mat-drawer-opened');
    expect(element.querySelector('[data-testid="page-title"]')?.textContent).toContain(
      'Облік нагород ЧНУ',
    );

    (element.querySelector('[data-testid="nav-toggle"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(drawer().classList).toContain('mat-drawer-opened');

    (element.querySelector('[data-testid="nav-home"]') as HTMLElement).click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(drawer().classList).not.toContain('mat-drawer-opened');
  });

  it('ac2_3_offers_the_privacy_centre_in_the_account_menu', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    (fixture.nativeElement.querySelector('[data-testid="user-menu"]') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(document.querySelector('[data-testid="nav-privacy"]')?.getAttribute('href')).toBe(
      '/privacy',
    );
  });

  it('ac1_1_picks_the_colour_scheme_from_the_toolbar', async () => {
    auth.isAuthenticated.set(true);
    const dispatch = vi.spyOn(TestBed.inject(MockStore), 'dispatch');
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    (
      fixture.nativeElement.querySelector('[data-testid="color-scheme-menu"]') as HTMLButtonElement
    ).click();
    fixture.detectChanges();
    await fixture.whenStable();
    (document.querySelector('[data-testid="color-scheme-dark"]') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(dispatch).toHaveBeenCalledWith(PreferencesActions.schemePicked({ scheme: 'dark' }));
  });

  it('ac1_2_keeps_the_scheme_and_sign_out_in_the_drawer_on_a_phone', () => {
    auth.isAuthenticated.set(true);
    layout.next({ matches: false, breakpoints: { [NARROW_SCREEN]: true } });
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const side = element.querySelector('[data-testid="side-nav"]') as HTMLElement;

    expect(element.querySelector('[role="banner"] [data-testid="color-scheme-menu"]')).toBeNull();
    expect(side.querySelector('[data-testid="color-scheme-menu"]')).not.toBeNull();
    (side.querySelector('[data-testid="logout"]') as HTMLButtonElement).click();

    expect(auth.logout).toHaveBeenCalled();
  });

  it('ac3_1_marks_the_current_section_and_shows_no_bottom_bar', async () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:create'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    await TestBed.inject(Router).navigateByUrl('/awards');
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector('[data-testid="nav-awards"]')?.getAttribute('aria-current')).toBe(
      'page',
    );
    expect(
      element.querySelector('[data-testid="nav-home"]')?.getAttribute('aria-current'),
    ).toBeNull();
    expect(element.querySelector('mat-tab-nav-bar, .bottom-bar')).toBeNull();
  });

  it('ac1_2_shows_no_new_award_button_on_a_phone', () => {
    auth.isAuthenticated.set(true);
    layout.next({ matches: false, breakpoints: {} });
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:create'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="new-award"]')).toBeNull();
  });

  it('ac3_2_shows_no_new_award_button_on_a_wide_screen', () => {
    auth.isAuthenticated.set(true);
    auth.permissions.set(readPermissions(tokenWith({ permissions: ['award:create'] })));
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="new-award"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="page-title"]')).toBeNull();
  });

  it('ac3_4_opens_the_palette_from_the_toolbar_and_listens_for_the_shortcut', () => {
    auth.isAuthenticated.set(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    (
      fixture.nativeElement.querySelector('[data-testid="palette-open"]') as HTMLButtonElement
    ).click();

    expect(palette.listen).toHaveBeenCalledTimes(1);
    expect(palette.open).toHaveBeenCalled();
  });

  it('ac3_4_offers_no_palette_to_an_anonymous_visitor', () => {
    auth.isAuthenticated.set(false);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="palette-open"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="nav-awards"]')).toBeNull();
  });

  it('ac4_8_shows_the_erasure_date_with_a_link_to_the_privacy_centre', () => {
    auth.isAuthenticated.set(true);
    privacy.erasure.set({
      id: 7,
      requestedAt: '2026-10-16T10:00:00Z',
      scheduledFor: '2026-11-15T10:00:00Z',
      postponed: false,
    });
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    const banner = fixture.nativeElement.querySelector('[data-testid="erasure-banner"]');
    expect(privacy.summary).toHaveBeenCalled();
    expect(banner?.textContent).toContain('15.11.2026');
    expect(
      fixture.nativeElement
        .querySelector('[data-testid="erasure-banner-link"]')
        ?.getAttribute('href'),
    ).toBe('/privacy');

    privacy.erasure.set(null);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="erasure-banner"]')).toBeNull();
  });

  it('ac4_8_reads_no_erasure_for_an_anonymous_visitor', () => {
    auth.isAuthenticated.set(false);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();

    expect(privacy.summary).not.toHaveBeenCalled();
    expect(privacy.forgetErasure).toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('[data-testid="erasure-banner"]')).toBeNull();
  });
});
