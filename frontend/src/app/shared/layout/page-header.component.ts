import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

/** One step of a page's breadcrumb: a translated label and, for every step but the page itself, its route. */
export interface Crumb {
  label: string;
  link?: string | readonly (string | number)[];
  testId?: string;
}

/**
 * The head of a page: a breadcrumb or a context line (unit, period or counts), the page title as the page's only h1,
 * an optional subtitle, and the chips and actions the caller projects with the pageChips and pageActions attributes.
 * Chips and actions sit beside the title on a wide screen and wrap below it on a phone.
 */
@Component({
  selector: 'app-page-header',
  imports: [RouterLink, TranslocoPipe],
  template: `
    <div class="page-header__text">
      @if (crumbs().length > 0) {
        <nav
          class="page-header__crumbs"
          [attr.aria-label]="'app.breadcrumb' | transloco"
          data-testid="page-crumbs"
        >
          <ol>
            @for (crumb of crumbs(); track $index) {
              <li>
                @if (crumb.link) {
                  <a [routerLink]="crumb.link" [attr.data-testid]="crumb.testId ?? null">{{
                    crumb.label
                  }}</a>
                } @else {
                  <span aria-current="page">{{ crumb.label }}</span>
                }
              </li>
            }
          </ol>
        </nav>
      }
      @if (context()) {
        <p class="page-header__context" data-testid="page-context">{{ context() }}</p>
      }
      <h1 class="page-header__title" data-testid="page-heading">{{ heading() }}</h1>
      @if (subtitle()) {
        <p class="page-header__subtitle" data-testid="page-subtitle">{{ subtitle() }}</p>
      }
    </div>
    <div class="page-header__side">
      <ng-content select="[pageChips]" />
      <ng-content select="[pageActions]" />
      <ng-content />
    </div>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-end;
      justify-content: space-between;
      gap: 12px 24px;
      margin-bottom: 24px;
    }

    .page-header__text {
      display: grid;
      align-content: end;
      gap: 4px;
      min-width: 0;
      flex: 1 1 auto;
    }

    .page-header__context {
      margin: 0;
      font: 400 0.8125rem / 1.4 var(--app-font-body);
      color: var(--app-muted);
      overflow-wrap: anywhere;
    }

    .page-header__crumbs ol {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      margin: 0;
      padding: 0;
      list-style: none;
      font: 400 0.8125rem / 1.4 var(--app-font-body);
      color: var(--app-muted);
    }

    .page-header__crumbs li {
      min-width: 0;
      overflow-wrap: anywhere;
    }

    .page-header__crumbs li + li::before {
      content: '/';
      margin-right: 4px;
      color: var(--app-muted);
    }

    .page-header__crumbs a {
      color: inherit;
    }

    .page-header__crumbs a:hover,
    .page-header__crumbs a:focus-visible {
      color: var(--mat-sys-on-surface);
    }

    .page-header__subtitle {
      margin: 0;
      font: 400 0.9375rem / 1.45 var(--app-font-body);
      color: var(--app-muted);
      overflow-wrap: anywhere;
    }

    .page-header__title {
      margin: 0;
      font: 800 1.75rem / 1.2 var(--app-font-heading);
      letter-spacing: -0.01em;
      overflow-wrap: anywhere;
    }

    .page-header__side {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      min-width: 0;
      max-width: 100%;
    }

    @media (min-width: 600px) {
      .page-header__text {
        min-height: 44px;
      }
    }

    @media (max-width: 599.98px) {
      .page-header__title {
        font: 800 1.5rem / 1.2 var(--app-font-heading);
      }

      .page-header__side {
        flex-basis: 100%;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PageHeaderComponent {
  /** The translated page title. */
  readonly heading = input.required<string>();
  /** The translated context line above the title: unit, period or counts. */
  readonly context = input<string | null>(null);
  /** The breadcrumb above the title, from the top of the trail to the page itself. */
  readonly crumbs = input<readonly Crumb[]>([]);
  /** The translated line under the title. */
  readonly subtitle = input<string | null>(null);
}
