import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslocoTestingModule } from '@jsverse/transloco';

import { Crumb, PageHeaderComponent } from './page-header.component';

@Component({
  imports: [PageHeaderComponent],
  template: `
    <app-page-header [crumbs]="crumbs" heading="Грамота МОН" subtitle="Подано 10.12.2026">
      <button pageActions type="button" data-testid="action">Редагувати</button>
    </app-page-header>
  `,
})
class HostComponent {
  readonly crumbs: Crumb[] = [{ label: 'Мої нагороди', link: '/awards' }, { label: 'Грамота МОН' }];
}

describe('PageHeaderComponent', () => {
  async function render(): Promise<HTMLElement> {
    await TestBed.configureTestingModule({
      imports: [
        HostComponent,
        TranslocoTestingModule.forRoot({
          langs: { uk: { app: { breadcrumb: 'Навігаційний ланцюжок' } } },
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [provideRouter([])],
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('ac9_2_22_shows_the_breadcrumb_title_subtitle_and_actions', async () => {
    const element = await render();

    const nav = element.querySelector('[data-testid="page-crumbs"]');
    expect(nav?.getAttribute('aria-label')).toBe('Навігаційний ланцюжок');
    const link = nav?.querySelector('a');
    expect(link?.textContent?.trim()).toBe('Мої нагороди');
    expect(link?.getAttribute('href')).toBe('/awards');
    expect(nav?.querySelector('[aria-current="page"]')?.textContent?.trim()).toBe('Грамота МОН');
    expect(element.querySelector('h1')?.textContent?.trim()).toBe('Грамота МОН');
    expect(element.querySelector('[data-testid="page-subtitle"]')?.textContent?.trim()).toBe(
      'Подано 10.12.2026',
    );
    expect(element.querySelector('.page-header__side [data-testid="action"]')).not.toBeNull();
  });
});
