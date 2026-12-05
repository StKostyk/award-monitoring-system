import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { of, throwError } from 'rxjs';
import { beforeEach, vi } from 'vitest';

import { DocumentCheckResult, ReviewsService } from '../reviews.service';
import { DocumentCheckPanelComponent } from './document-check-panel.component';

const DOCUMENT_ID = 40;

function result(overrides: Partial<DocumentCheckResult> = {}): DocumentCheckResult {
  return {
    awardId: 5,
    check: 'CHECK',
    confidence: 0.62,
    recipientNamed: true,
    fields: [
      {
        field: 'titleUk',
        awardValue: 'Грамота МОН',
        readValue: 'Грамота МОН',
        confidence: 0.94,
        probability: null,
        threshold: 0.7,
        result: 'MATCH',
        documentId: DOCUMENT_ID,
        flagged: false,
      },
      {
        field: 'awardingOrganization',
        awardValue: 'МОН України',
        readValue: 'Чернівецька ОДА',
        confidence: 0.88,
        probability: null,
        threshold: 0.7,
        result: 'DIFFERS',
        documentId: DOCUMENT_ID,
        flagged: true,
      },
      {
        field: 'awardDate',
        awardValue: '2025-05-01',
        readValue: null,
        confidence: null,
        probability: null,
        threshold: 0.7,
        result: 'NOT_FOUND',
        documentId: null,
        flagged: false,
      },
    ],
    ...overrides,
  };
}

const translations = {
  uk: {
    reviews: {
      check: { CHECK: 'Перевірте поля', MATCHES: 'Збігається з документом' },
      queue: {
        documentCheck: {
          title: 'Перевірка документа',
          confidence: 'Розпізнано · {{percent}} %',
          probability: 'Імовірність правильного розпізнавання · {{percent}} %',
          results: {
            MATCH: 'збігається',
            DIFFERS: 'інакше в документі',
            LOW: 'нижче порогу',
            NOT_FOUND: 'не знайдено',
          },
          symbols: { MATCH: '✓', DIFFERS: '≠', LOW: '?', NOT_FOUND: '—' },
          recipient: { named: 'Ім’я отримувача є в документі', missing: 'Ім’я не знайдено' },
          mark: 'Розпізнано неправильно',
          flagged: 'Позначено',
          problems: {
            'request-closed': 'Розгляд завершено',
            'request-claimed': '{{name}} вже розглядає нагороду',
            'request-claimed-unnamed': 'Нагороду розглядає інший рецензент',
            denied: 'Немає доступу',
            unknown: 'Помилка',
          },
        },
      },
    },
  },
};

describe('DocumentCheckPanelComponent', () => {
  let fixture: ComponentFixture<DocumentCheckPanelComponent>;
  let element: HTMLElement;
  const reviews = { documentCheck: vi.fn(), flagFields: vi.fn() };
  const snackBar = { open: vi.fn() };

  async function render(check: DocumentCheckResult, canMark = true): Promise<void> {
    reviews.documentCheck.mockReturnValue(of(check));
    await TestBed.configureTestingModule({
      imports: [
        DocumentCheckPanelComponent,
        NoopAnimationsModule,
        TranslocoTestingModule.forRoot({
          langs: translations,
          translocoConfig: { availableLangs: ['uk'], defaultLang: 'uk' },
        }),
      ],
      providers: [
        { provide: ReviewsService, useValue: reviews },
        { provide: MatSnackBar, useValue: snackBar },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(DocumentCheckPanelComponent);
    fixture.componentRef.setInput('awardId', 5);
    fixture.componentRef.setInput('canMark', canMark);
    fixture.detectChanges();
    element = fixture.nativeElement;
  }

  function rows(): HTMLElement[] {
    return Array.from(
      element.querySelectorAll<HTMLElement>('[data-testid="document-check-field"]'),
    );
  }

  function markOf(row: HTMLElement): HTMLInputElement {
    return row.querySelector('[data-testid="document-check-mark"] input') as HTMLInputElement;
  }

  beforeEach(() => {
    reviews.documentCheck.mockReset();
    reviews.flagFields.mockReset();
    snackBar.open.mockReset();
  });

  it('ac4_3_lists_the_three_fields_with_values_confidence_result_and_the_recipient_line', async () => {
    await render(result());

    expect(element.textContent).toContain('Перевірка документа');
    expect(element.querySelector('[data-testid="document-check-status"]')?.textContent).toContain(
      'Перевірте поля',
    );
    const [title, organization, date] = rows();
    expect(title.textContent).toContain('Розпізнано · 94 %');
    expect(title.querySelector('[data-testid="document-check-result"]')?.textContent).toContain(
      '✓ збігається',
    );
    expect(organization.textContent).toContain('≠ інакше в документі');
    expect(date.textContent).toContain('не знайдено');
    expect(date.querySelector('[data-testid="document-check-confidence"]')).toBeNull();
    expect(
      element.querySelector('[data-testid="document-check-recipient"]')?.textContent,
    ).toContain('Ім’я отримувача є в документі');
  });

  it('ac4_4_shows_the_probability_and_falls_back_to_the_confidence_when_the_model_is_off', async () => {
    const check = result();
    check.fields[0] = { ...check.fields[0], probability: 0.812 };
    await render(check);

    const [title, organization] = rows();
    expect(title.textContent).toContain('Імовірність правильного розпізнавання · 81 %');
    expect(title.textContent).not.toContain('Розпізнано · 94 %');
    expect(organization.textContent).toContain('Розпізнано · 88 %');
  });

  it('ac4_3_a_differing_value_is_marked_up_not_only_coloured', async () => {
    await render(result());

    const differs = rows()[1].querySelector('mark[data-testid="document-check-read"]');
    expect(differs?.textContent?.trim()).toBe('Чернівецька ОДА');
    expect(rows()[0].querySelector('mark')).toBeNull();
  });

  it('ac4_3_nothing_is_shown_without_a_reading', async () => {
    await render(result({ check: null, confidence: null, recipientNamed: null, fields: [] }));

    expect(element.querySelector('[data-testid="document-check"]')).toBeNull();
  });

  it('ac4_4_a_mark_sends_every_marked_field_of_the_document', async () => {
    await render(result());
    reviews.flagFields.mockReturnValue(of({ fields: ['titleUk', 'awardingOrganization'] }));

    const [title, organization, date] = rows();
    expect(markOf(organization).checked).toBe(true);
    expect(markOf(date)).toBeNull();
    markOf(title).click();
    fixture.detectChanges();

    expect(reviews.flagFields).toHaveBeenCalledWith(DOCUMENT_ID, [
      'titleUk',
      'awardingOrganization',
    ]);
    expect(fixture.componentInstance.check()?.fields[0].flagged).toBe(true);
  });

  it('ac4_4_unmarking_the_last_field_clears_the_document', async () => {
    await render(result());
    reviews.flagFields.mockReturnValue(of({ fields: [] }));

    markOf(rows()[1]).click();
    fixture.detectChanges();

    expect(reviews.flagFields).toHaveBeenCalledWith(DOCUMENT_ID, []);
    expect(fixture.componentInstance.check()?.fields[1].flagged).toBe(false);
  });

  it('ac4_4_a_reader_who_may_not_decide_sees_the_marks_without_toggles', async () => {
    await render(result(), false);

    expect(element.querySelector('[data-testid="document-check-mark"]')).toBeNull();
    expect(rows()[1].querySelector('[data-testid="document-check-flagged"]')).not.toBeNull();
  });

  it('edge_a_closed_request_puts_the_mark_back_and_asks_for_a_reload', async () => {
    await render(result());
    const stale = vi.fn();
    fixture.componentInstance.stale.subscribe(stale);
    reviews.flagFields.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: HttpStatusCode.Conflict,
            error: { type: 'urn:awards:problem:request-closed' },
          }),
      ),
    );

    const title = rows()[0];
    markOf(title).click();
    fixture.detectChanges();

    expect(markOf(title).checked).toBe(false);
    expect(snackBar.open).toHaveBeenCalledWith('Розгляд завершено', undefined, { duration: 5000 });
    expect(stale).toHaveBeenCalled();
  });

  it('edge_a_revoked_role_answers_denied_and_asks_for_a_reload', async () => {
    await render(result());
    const stale = vi.fn();
    fixture.componentInstance.stale.subscribe(stale);
    reviews.flagFields.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: HttpStatusCode.Forbidden })),
    );

    markOf(rows()[0]).click();
    fixture.detectChanges();

    expect(snackBar.open).toHaveBeenCalledWith('Немає доступу', undefined, { duration: 5000 });
    expect(stale).toHaveBeenCalled();
  });

  it('ac1_ac2_a_claimed_request_names_the_holder_puts_the_mark_back_and_asks_for_a_reload', async () => {
    await render(result());
    const stale = vi.fn();
    fixture.componentInstance.stale.subscribe(stale);
    reviews.flagFields.mockReturnValue(throwError(() => claimed({ id: 7, name: 'Олена Коваль' })));

    const title = rows()[0];
    markOf(title).click();
    fixture.detectChanges();

    expect(markOf(title).checked).toBe(false);
    expect(snackBar.open).toHaveBeenCalledWith('Олена Коваль вже розглядає нагороду', undefined, {
      duration: 5000,
    });
    expect(stale).toHaveBeenCalled();
  });

  it('ac3_a_claimed_answer_without_a_holder_falls_back_to_a_message_without_a_name', async () => {
    await render(result());
    const stale = vi.fn();
    fixture.componentInstance.stale.subscribe(stale);
    reviews.flagFields.mockReturnValue(throwError(() => claimed(undefined)));

    markOf(rows()[0]).click();
    fixture.detectChanges();

    expect(snackBar.open).toHaveBeenCalledWith('Нагороду розглядає інший рецензент', undefined, {
      duration: 5000,
    });
    expect(stale).toHaveBeenCalled();
  });

  function claimed(reviewer: { id: number; name: string } | undefined): HttpErrorResponse {
    return new HttpErrorResponse({
      status: HttpStatusCode.Conflict,
      error: { type: 'urn:awards:problem:request-claimed', reviewer },
    });
  }
});
