import { Location, NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  ChangeDetectorRef,
  Component,
  DestroyRef,
  ElementRef,
  HostListener,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatAnchor, MatButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import {
  MatDatepicker,
  MatDatepickerInput,
  MatDatepickerIntl,
  MatDatepickerToggle,
} from '@angular/material/datepicker';
import { MatDialog } from '@angular/material/dialog';
import { MatError, MatFormField, MatHint, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatOption, MatSelect } from '@angular/material/select';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  Observable,
  catchError,
  debounceTime,
  distinctUntilChanged,
  filter,
  finalize,
  first,
  map,
  merge,
  of,
  share,
  switchMap,
  tap,
  throwError,
} from 'rxjs';

import {
  ReadProblem,
  fieldProblems,
  knownProblem,
  problemStatus,
  problemType,
  readProblem,
} from '../../../core/api/problem';
import { AuthService } from '../../../core/auth/auth.service';
import { canManagePeople } from '../../../core/auth/permissions';
import { ConnectivityService } from '../../../core/connectivity/connectivity.service';
import { LanguageService } from '../../../core/i18n/language.service';
import { FormCopiesService } from '../../../core/storage/form-copies.service';
import { kyivToday, yearsBefore } from '../../../shared/date-format';
import { IconComponent } from '../../../shared/icons/icon.component';
import { KyivDatePipe } from '../../../shared/kyiv-date.pipe';
import { PageHeaderComponent } from '../../../shared/layout/page-header.component';
import { organizationName } from '../../../shared/organization-name';
import { StatusPageComponent } from '../../../shared/status-page/status-page.component';
import { coarsePointer, narrowScreen } from '../../../shared/touch';
import { TranslatedDatepickerIntl } from '../../../shared/translated-datepicker-intl';
import { PeopleService, Person } from '../../admin/people.service';
import { AwardDocumentsComponent } from '../award-documents/award-documents.component';
import { DocumentThumbnailComponent } from '../award-documents/document-thumbnail.component';
import {
  AwardDocument,
  DocumentsService,
  ExtractedField,
  ExtractedFields,
} from '../award-documents/documents.service';
import {
  AwardUploadStepComponent,
  UploadStepResult,
  titleFromFile,
} from '../award-upload-step/award-upload-step.component';
import {
  DESCRIPTION_LIMIT,
  ORGANIZATION_LIMIT,
  TITLE_LIMIT,
  URL_LIMIT,
  WEB_LINK,
  empty,
  fieldErrorKey,
  text,
  titleInOneLanguage,
} from '../award-fields';
import { LeavesUnsavedChanges } from '../awards.guards';
import {
  Award,
  AwardForm,
  AwardsService,
  CategoryNode,
  CategoryProposal,
  CategoryRef,
  CategorySuggestion,
  DuplicateMatch,
  MAX_AGE_YEARS,
  RecognitionLevel,
  SUGGESTION_MIN_LENGTH,
  UnitRef,
  awardTitle,
  categoryName,
  duplicateMatches,
  flattenCategories,
  isRecent,
} from '../awards.service';
import {
  CategoryProposalData,
  CategoryProposalDialogComponent,
} from '../category-proposal-dialog/category-proposal-dialog.component';
import { CategoryTypeaheadComponent } from '../category-typeahead/category-typeahead.component';
import { confirmAction } from '../confirm-dialog/confirm-dialog.component';
import {
  EXTRACTED_FIELD_NAMES,
  ExtractedFieldName,
  ExtractionOutcome,
  appliesTo,
  awaitExtraction,
  awaitsReading,
  fieldsToFill,
} from './award-extraction';
import { DuplicateDialogComponent } from '../duplicate-dialog/duplicate-dialog.component';

const COPY_DEBOUNCE = 400;
/** Stored key of a new award saved without a connection, shared by every tab of the user. */
const NEW_KEY = 'award-new-key';
const SUGGEST_DEBOUNCE = 400;
const PERCENT = 100;
/** Characters of each text sent for suggestions; enough for the rules and short enough for a request line. */
const SUGGEST_TEXT_LIMIT = 300;
const KNOWN_PROBLEMS = [
  'validation-failed',
  'award-incomplete',
  'award-stale',
  'award-not-editable',
  'award-possible-duplicate',
  'recipient-out-of-scope',
  'access-denied',
  'network',
];
const SUBMISSION_FIELDS = ['categoryId', 'awardingOrganization', 'awardDate'] as const;
/** Characters typed before colleagues are searched for. */
const COLLEAGUE_MIN_LENGTH = 2;
/** Controls of each step of the form on a phone; the documents sit on the last step. */
const STEP_FIELDS: readonly (readonly string[])[] = [
  [
    'recipient',
    'recipientOrganizationId',
    'recipientUserId',
    'colleague',
    'title',
    'titleUk',
    'categoryId',
  ],
  ['awardingOrganization', 'awardDate'],
  ['descriptionUk', 'description', 'externalUrl'],
];

type FieldName = keyof AwardForm | 'colleague';
type RecipientChoice = 'PERSON' | 'UNIT' | 'COLLEAGUE';
/** A text entered in Ukrainian and English, one tab each. */
type TextKind = 'title' | 'description';
type FormLanguage = 'uk' | 'en';
/** A line of the «ready to submit» checklist and the field it leads to. */
interface ChecklistItem {
  key: 'recipient' | 'title' | 'category' | 'awardingOrganization' | 'awardDate';
  field: FieldName;
  done: boolean;
}

const TEXT_FIELDS: Record<
  TextKind,
  Record<FormLanguage, 'title' | 'titleUk' | 'description' | 'descriptionUk'>
> = {
  title: { uk: 'titleUk', en: 'title' },
  description: { uk: 'descriptionUk', en: 'description' },
};

@Component({
  selector: 'app-award-form',
  imports: [
    PageHeaderComponent,
    NgTemplateOutlet,
    ReactiveFormsModule,
    MatFormField,
    MatLabel,
    MatHint,
    MatError,
    MatInput,
    MatDatepicker,
    MatDatepickerInput,
    MatDatepickerToggle,
    MatSuffix,
    MatSelect,
    MatOption,
    MatAnchor,
    MatButton,
    MatProgressBar,
    MatButtonToggleGroup,
    MatButtonToggle,
    MatAutocompleteModule,
    RouterLink,
    TranslocoPipe,
    AwardDocumentsComponent,
    AwardUploadStepComponent,
    CategoryTypeaheadComponent,
    DocumentThumbnailComponent,
    IconComponent,
    KyivDatePipe,
    StatusPageComponent,
  ],
  providers: [{ provide: MatDatepickerIntl, useClass: TranslatedDatepickerIntl }],
  templateUrl: './award-form.component.html',
  styleUrl: './award-form.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AwardFormComponent implements OnInit, LeavesUnsavedChanges {
  private readonly fb = inject(FormBuilder);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly dialog = inject(MatDialog);
  private readonly service = inject(AwardsService);
  private readonly auth = inject(AuthService);
  private readonly copies = inject(FormCopiesService);
  private readonly language = inject(LanguageService);
  private readonly connectivity = inject(ConnectivityService);
  private readonly people = inject(PeopleService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly category = viewChild(CategoryTypeaheadComponent);
  private readonly changes = inject(ChangeDetectorRef);
  private readonly documents = inject(DocumentsService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly readDocuments = new Set<number>();
  private fileTitles: string[] = [];

  private id: number | null = null;
  private owner: string | null = null;
  private creationKey: string | null = null;
  private version = 0;
  private leaving = false;
  private running: Observable<Award> | null = null;
  private changedOffline = false;

  /** The date picker opens as a full-screen dialog on touch screens. */
  readonly touch = coarsePointer();
  /** Phone screens show the form in steps; the choice is read once, so a rotated phone keeps its layout. */
  readonly steps = narrowScreen();
  readonly stepCount = STEP_FIELDS.length;
  readonly step = signal(1);
  readonly recentDate = signal(false);
  readonly limits = {
    title: TITLE_LIMIT,
    description: DESCRIPTION_LIMIT,
    organization: ORGANIZATION_LIMIT,
    url: URL_LIMIT,
  };
  readonly categories = signal<{ category: CategoryNode; depth: number }[]>([]);
  readonly current = signal<Award | null>(null);
  /** The reviewer's return of the draft being edited, shown until the draft is submitted again. */
  readonly returned = signal<{ comment: string | null } | null>(null);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly notFound = signal(false);
  /** Why the draft of this address could not be loaded; the form stays hidden until it is. */
  readonly loadFailed = signal<ReadProblem | 'network' | null>(null);
  readonly message = signal<string | null>(null);
  readonly problem = signal<string | null>(null);
  readonly stale = signal(false);
  readonly restoreOffer = signal<AwardForm | null>(null);
  /** A new award starts with its document while online and nothing is being restored. */
  readonly stepShown = signal(false);
  /** The document the award was started from, which offers «Інший файл». */
  readonly attached = signal<number | null>(null);
  readonly suggestions = signal<CategorySuggestion[]>([]);
  readonly categoryChosen = signal(false);
  /** A category proposed in this form and not saved yet; sent right after the next save of the draft. */
  readonly proposal = signal<CategoryProposal | null>(null);
  readonly documentCount = signal(0);
  readonly units = signal<UnitRef[]>([]);
  readonly unitChosen = signal(false);
  readonly offline = computed(() => !this.connectivity.online());
  /** A save was asked for, or failed for want of a connection, and runs once the connection returns. */
  readonly pending = signal(false);
  readonly titleNeeded = signal(false);
  readonly notStored = signal(false);
  readonly submitRefused = signal(false);
  /** The number of documents whose reading the form waits for. */
  readonly reading = signal(0);
  /** A reading failed or gave no fields; said once per visit. */
  readonly readingFailed = signal(false);
  /** The fields filled from a document, until the person edits them. */
  readonly marks = signal<Partial<Record<ExtractedFieldName, ExtractedField>>>({});
  /** The number of fields the last reading filled, for the screen reader. */
  readonly readingFilled = signal<number | null>(null);
  readonly readingSummary = computed(() => {
    const marks = Object.values(this.marks());
    return marks.length
      ? { filled: marks.length, check: marks.filter((mark) => mark.needsReview).length }
      : null;
  });
  readonly offlineNotice = computed(() => {
    if (this.titleNeeded()) {
      return 'awards.offline.titleNeeded';
    }
    if (!this.offline()) {
      return null;
    }
    if (this.notStored()) {
      return 'awards.offline.notStored';
    }
    return this.pending() ? 'awards.offline.pending' : 'awards.offline.notice';
  });
  /** The recipient choice is offered to faculty secretaries and deans, and kept on a unit draft of anyone. */
  readonly unitOptions = computed(() => {
    const current = this.current()?.recipient.organization;
    return current && !this.units().some((unit) => unit.id === current.id)
      ? [current, ...this.units()]
      : this.units();
  });
  /** A unit no longer offered was restored or refused; the choice stays so that the award can go to «Я». */
  readonly recipientKept = signal(false);
  /** A new award may go to a colleague without an account of the caller's faculty secretary or dean scope. */
  readonly colleagueOffered = computed(
    () => this.current() === null && canManagePeople(this.auth.permissions()),
  );
  readonly colleagueChosen = signal(false);
  readonly colleagues = signal<Person[]>([]);
  /** The colleague without an account who owns the draft; the recipient no longer changes then. */
  readonly managedOwner = computed(() => {
    const award = this.current();
    return award?.ownerWithoutAccount ? award.owner.name : null;
  });
  readonly recipientShown = computed(
    () =>
      this.managedOwner() === null &&
      (this.unitOptions().length > 0 || this.recipientKept() || this.colleagueOffered()),
  );
  private readonly chosenUnit = signal<number | null>(null);
  /** The chosen unit when the person can no longer choose it, so the picker names it as such. */
  readonly unavailableUnit = computed(() => {
    const id = this.chosenUnit();
    return id !== null && !this.unitOptions().some((unit) => unit.id === id) ? id : null;
  });
  readonly editing = computed(() => this.current() !== null);
  readonly removable = computed(() => {
    const award = this.current();
    return award !== null && award.request === null;
  });
  readonly cancelLink = computed(() => {
    const award = this.current();
    return award ? ['/awards', award.id] : ['/awards'];
  });
  readonly duplicates = computed(
    () =>
      this.current()?.warnings.find((warning) => warning.code === 'POSSIBLE_DUPLICATE')?.matches ??
      [],
  );
  readonly retiredCategory = computed(() => {
    const category = this.current()?.category;
    return category && !this.categories().some((item) => item.category.id === category.id)
      ? category
      : null;
  });

  readonly form = this.fb.group(
    {
      recipient: ['PERSON' as RecipientChoice],
      recipientOrganizationId: [null as number | null],
      recipientUserId: [null as number | null],
      colleague: [null as Person | string | null],
      title: ['', Validators.maxLength(TITLE_LIMIT)],
      titleUk: ['', Validators.maxLength(TITLE_LIMIT)],
      description: ['', Validators.maxLength(DESCRIPTION_LIMIT)],
      descriptionUk: ['', Validators.maxLength(DESCRIPTION_LIMIT)],
      categoryId: [null as number | null],
      awardingOrganization: ['', Validators.maxLength(ORGANIZATION_LIMIT)],
      awardDate: [''],
      externalUrl: ['', [Validators.maxLength(URL_LIMIT), Validators.pattern(WEB_LINK)]],
    },
    { validators: titleInOneLanguage },
  );

  readonly languages: readonly FormLanguage[] = ['uk', 'en'];
  private readonly tabs = signal<Record<TextKind, FormLanguage>>({
    title: 'uk',
    description: 'uk',
  });
  private readonly values = toSignal(
    this.form.valueChanges.pipe(map(() => this.form.getRawValue())),
    { initialValue: this.form.getRawValue() },
  );
  /** The first document of the draft, shown beside the form. */
  readonly preview = signal<AwardDocument | null>(null);
  /**
   * The category proposal shown under the category field: the one entered here, or the one saved with the draft
   * while the draft keeps the root category it was given.
   */
  readonly shownProposal = computed<CategoryProposal | null>(() => {
    const entered = this.proposal();
    if (entered) {
      return entered;
    }
    const award = this.current();
    const saved = award?.proposedCategory;
    return saved && award.category && this.values().categoryId === award.category.id
      ? { ...saved, level: award.category.level }
      : null;
  });
  readonly categoryOptions = computed<CategoryRef[]>(() => {
    const all = this.categories().map((item) => item.category);
    const retired = this.retiredCategory();
    return retired ? [retired, ...all] : all;
  });
  /** The fields filled from the document, listed under its preview. */
  readonly readFields = computed(() =>
    EXTRACTED_FIELD_NAMES.flatMap((name) => {
      const mark = this.marks()[name];
      return mark ? [{ name, mark }] : [];
    }),
  );
  /** Without a document the last part of the form has the «ready to submit» panel beside it. */
  readonly panelShown = computed(() => this.preview() === null && this.shown(this.stepCount));
  readonly checklist = computed<ChecklistItem[]>(() => {
    const values = this.values();
    const items: ChecklistItem[] = [];
    if (values.recipient === 'UNIT') {
      items.push({
        key: 'recipient',
        field: 'recipientOrganizationId',
        done: values.recipientOrganizationId != null,
      });
    } else if (values.recipient === 'COLLEAGUE') {
      items.push({ key: 'recipient', field: 'colleague', done: values.recipientUserId != null });
    }
    items.push(
      { key: 'title', field: 'titleUk', done: !empty(values.titleUk) || !empty(values.title) },
      { key: 'category', field: 'categoryId', done: values.categoryId != null },
      {
        key: 'awardingOrganization',
        field: 'awardingOrganization',
        done: !empty(values.awardingOrganization),
      },
      {
        key: 'awardDate',
        field: 'awardDate',
        done: !empty(values.awardDate) && this.form.controls.awardDate.valid,
      },
    );
    return items;
  });
  readonly readiness = computed(() => {
    const items = this.checklist();
    const done = items.filter((item) => item.done).length;
    return { done, total: items.length, percent: Math.round((done / items.length) * PERCENT) };
  });
  /** The award card as the list will show it, from what is entered so far. */
  readonly cardPreview = computed(() => {
    const values = this.values();
    const uk = text(values.titleUk) ?? '';
    const en = text(values.title) ?? '';
    const category = this.categoryOptions().find((item) => item.id === values.categoryId) ?? null;
    return {
      title: this.language.current() === 'en' ? en || uk : uk || en,
      level: category?.level ?? null,
      category: category ? this.optionName(category) : null,
      organization: text(values.awardingOrganization) ?? '',
      date: text(values.awardDate),
    };
  });

  /** Today on the Kyiv calendar, read at every check so that a form left open past midnight stays right. */
  get today(): string {
    return kyivToday();
  }

  /** The oldest award date accepted. */
  get oldest(): string {
    return yearsBefore(this.today, MAX_AGE_YEARS);
  }

  constructor() {
    this.form.valueChanges
      .pipe(
        tap(() => (this.changedOffline ||= this.offline())),
        debounceTime(COPY_DEBOUNCE),
        takeUntilDestroyed(),
      )
      .subscribe(() => this.keepCopy());
    this.connectivity.reconnected$.pipe(takeUntilDestroyed()).subscribe(() => this.reconnected());
    this.form.controls.awardDate.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((date) => this.recentDate.set(isRecent(date, this.today)));
    this.form.controls.categoryId.valueChanges.pipe(takeUntilDestroyed()).subscribe((id) => {
      this.categoryChosen.set(id !== null);
      const entered = this.proposal();
      if (entered && id !== this.rootOf(entered.level)) {
        this.proposal.set(null);
      }
    });
    for (const name of EXTRACTED_FIELD_NAMES) {
      this.form.controls[name].valueChanges
        .pipe(takeUntilDestroyed())
        .subscribe((value) => this.unmark(name, value));
    }
    this.form.controls.recipient.valueChanges.pipe(takeUntilDestroyed()).subscribe((choice) => {
      this.unitChosen.set(choice === 'UNIT');
      this.colleagueChosen.set(choice === 'COLLEAGUE');
      if (choice !== 'UNIT') {
        this.form.controls.recipientOrganizationId.setValue(null);
      }
      if (choice !== 'COLLEAGUE') {
        this.form.controls.colleague.setValue(null);
      }
    });
    this.form.controls.colleague.valueChanges
      .pipe(
        filter(() => this.current() === null),
        takeUntilDestroyed(),
      )
      .subscribe((value) =>
        this.form.controls.recipientUserId.setValue(
          typeof value === 'object' && value ? value.id : null,
        ),
      );
    this.form.controls.colleague.valueChanges
      .pipe(
        debounceTime(SUGGEST_DEBOUNCE),
        map((value) => (typeof value === 'string' ? value.trim() : '')),
        distinctUntilChanged(),
        switchMap((query) => this.searchColleagues(query)),
        takeUntilDestroyed(),
      )
      .subscribe((people) => this.colleagues.set(people));
    this.form.controls.recipientOrganizationId.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((id) => this.chosenUnit.set(id ?? null));
    this.suggestionInput()
      .pipe(
        switchMap(({ title, organization }) =>
          title.length < SUGGESTION_MIN_LENGTH && organization.length < SUGGESTION_MIN_LENGTH
            ? of([])
            : this.service.suggestions(title, organization).pipe(catchError(() => of([]))),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((suggestions) => this.suggestions.set(suggestions));
  }

  ngOnInit(): void {
    this.service.categories().subscribe({
      next: (tree) => this.categories.set(flattenCategories(tree)),
      error: () => this.categories.set([]),
    });
    this.service.recipientUnits().subscribe({
      next: (units) => this.units.set(units),
      error: () => this.units.set([]),
    });
    const param = this.route.snapshot.paramMap.get('id');
    if (param === null) {
      this.offerCopy();
      const person = this.route.snapshot.queryParamMap.get('person');
      if (person !== null && /^\d+$/.test(person) && this.colleagueOffered()) {
        this.preselect(Number(person));
        return;
      }
      this.stepShown.set(this.restoreOffer() === null && this.connectivity.linked());
      return;
    }
    if (!/^\d+$/.test(param)) {
      this.notFound.set(true);
      return;
    }
    this.id = Number(param);
    this.attached.set((history.state as { attached?: number } | null)?.attached ?? null);
    this.load(this.id);
  }

  /**
   * Opens the form after the upload step: on the saved draft with its document, or empty without a file.
   *
   * @param result the draft and document the step saved
   */
  stepDone(result: UploadStepResult): void {
    if (result.awardId === null) {
      this.stepShown.set(false);
      return;
    }
    this.router.navigate(['/awards', result.awardId, 'edit'], {
      replaceUrl: true,
      state: { attached: result.document?.id ?? null },
    });
  }

  @HostListener('window:beforeunload', ['$event'])
  keepOnUnload(event: BeforeUnloadEvent): void {
    if (this.form.dirty && !this.leaving) {
      this.keepCopy();
      if (this.auth.isAuthenticated() && this.copies.keepsCopies()) {
        event.preventDefault();
      }
    }
  }

  confirmLeave(): boolean | Observable<boolean> {
    if (!this.form.dirty || this.leaving) {
      return true;
    }
    return confirmAction(this.dialog, 'awards.leave').pipe(
      tap((confirmed) => {
        if (confirmed) {
          this.dropCopy();
          this.leaving = true;
        }
      }),
    );
  }

  restore(): void {
    const copy = this.restoreOffer();
    const userId = this.copyOwner();
    if (this.id === null && userId) {
      this.creationKey ??= this.copies.load<string>(userId, NEW_KEY);
    }
    if (copy) {
      this.recipientKept.update((kept) => kept || copy.recipientOrganizationId !== null);
      this.form.patchValue({
        ...copy,
        recipient: recipientOf(copy),
      });
      if (copy.recipientUserId && this.current() === null) {
        this.preselect(copy.recipientUserId);
      }
      this.form.markAsDirty();
      this.form.markAllAsTouched();
      this.pickTabs();
    }
    this.restoreOffer.set(null);
    this.step.set(1);
  }

  /**
   * Whether the fields of a step are rendered: always on a wide screen, only the current step on a phone.
   *
   * @param step the step, from 1
   * @return true when its fields are shown
   */
  shown(step: number): boolean {
    return !this.steps || this.step() === step;
  }

  /** Moves to the next step when the fields of this one are valid, otherwise focuses the first invalid field. */
  next(): void {
    const index = this.step() - 1;
    for (const name of STEP_FIELDS[index]) {
      this.form.get(name)?.markAsTouched();
    }
    if (this.stepInvalid(index)) {
      this.focusLater(() => this.invalidField(index));
      return;
    }
    this.showStep(index + 2, true);
  }

  /** Enter in a field: the next step on a phone before the last one, otherwise «Зберегти чернетку». */
  enter(): void {
    if (this.shown(this.stepCount)) {
      this.save();
    } else {
      this.next();
    }
  }

  /** Moves to the previous step without validation. */
  back(): void {
    this.showStep(this.step() - 1, true);
  }

  discard(): void {
    this.dropCopy();
    this.restoreOffer.set(null);
  }

  /** Loads the draft of this address again after its load failed. */
  retry(): void {
    if (this.id !== null && !this.loading()) {
      this.load(this.id);
    }
  }

  reload(): void {
    if (this.id !== null) {
      this.keepCopy();
      this.load(this.id);
    }
  }

  save(): void {
    if (this.saving()) {
      return;
    }
    this.clearMarkedErrors();
    this.titleNeeded.set(false);
    if (this.form.invalid || this.unitMissing()) {
      this.form.markAllAsTouched();
      this.showFirstError();
      return;
    }
    if (!this.connectivity.linked()) {
      this.goPending(false);
      return;
    }
    this.persist('awards.messages.saved');
  }

  /** Saves a new award before its first file is uploaded, exactly as «Зберегти чернетку» does. */
  readonly prepareUpload = (): Observable<number> => {
    if (this.running !== null) {
      return this.running.pipe(map((award) => award.id));
    }
    this.clearMarkedErrors();
    if (this.saving() || this.form.invalid || this.unitMissing()) {
      this.form.markAllAsTouched();
      this.showFirstError();
      return throwError(() => new Error('The draft cannot be saved'));
    }
    this.start();
    return this.store().pipe(
      tap({
        next: (award) => this.finish(award, 'awards.messages.saved'),
        error: (error: unknown) => this.failed(error),
      }),
      map((award) => award.id),
    );
  };

  submit(): void {
    if (this.saving()) {
      return;
    }
    if (!this.connectivity.linked()) {
      this.submitRefused.set(true);
      return;
    }
    this.clearMarkedErrors();
    const missing = SUBMISSION_FIELDS.filter((field) => empty(this.form.controls[field].value));
    missing.forEach((field) => this.form.controls[field].setErrors({ required: true }));
    if (this.unitMissing() || this.form.invalid || missing.length) {
      this.form.markAllAsTouched();
      this.problem.set(missing.length ? 'awards.problems.award-incomplete' : null);
      this.showFirstError();
      return;
    }
    if (this.documentCount() > 0) {
      this.send();
      return;
    }
    confirmAction(this.dialog, 'awards.submitWithout')
      .pipe(filter(Boolean))
      .subscribe(() => this.send());
  }

  /**
   * Takes an upload refused because the draft was deleted or submitted elsewhere; a running save meets the
   * same refusal itself.
   *
   * @param error the refusal of the upload
   */
  documentsLost(error: unknown): void {
    if (!this.saving()) {
      this.failed(error);
    }
  }

  /**
   * Waits for the reading of each new document of the draft that is still being read, or that was read
   * after the draft was last saved, and fills the empty fields from it.
   *
   * @param documents the documents of the draft
   */
  documentsListed(documents: AwardDocument[]): void {
    this.preview.set(documents[0] ?? null);
    this.fileTitles = documents.map((document) => titleFromFile(document.fileName));
    const award = this.current();
    if (award?.status !== 'DRAFT') {
      return;
    }
    const savedAt = award.updatedAt;
    for (const document of documents) {
      if (!this.readDocuments.has(document.id) && awaitsReading(document, savedAt)) {
        this.readDocuments.add(document.id);
        this.reading.update((count) => count + 1);
        awaitExtraction(this.documents, document.id)
          .pipe(
            finalize(() => this.reading.update((count) => count - 1)),
            takeUntilDestroyed(this.destroyRef),
          )
          .subscribe((outcome) => this.readingEnded(document.id, outcome, savedAt));
      }
    }
  }

  /**
   * The mark of a field filled from a document.
   *
   * @param name the field
   * @returns its recognition, or null once edited
   */
  markOf(name: ExtractedFieldName): ExtractedField | null {
    return this.marks()[name] ?? null;
  }

  /**
   * The calibrated probability of a recognised field in whole percent, its confidence while the field model is off.
   *
   * @param mark the recognition
   * @returns the percentage
   */
  percentOf(mark: ExtractedField): number {
    return Math.round((mark.probability ?? mark.confidence) * PERCENT);
  }

  private readingEnded(id: number, outcome: ExtractionOutcome, savedAt: string): void {
    if (outcome.kind === 'found') {
      this.fill(outcome.fields, outcome.processedAt, savedAt);
    } else if (outcome.kind === 'failed' && this.offline()) {
      this.readDocuments.delete(id);
    } else if (outcome.kind === 'failed') {
      this.readingFailed.set(true);
    }
  }

  private fill(fields: ExtractedFields, processedAt: string | null, savedAt: string): void {
    if (this.saving()) {
      toObservable(this.saving, { injector: this.injector })
        .pipe(first((saving) => !saving))
        .subscribe(() => this.fill(fields, processedAt, savedAt));
      return;
    }
    if (this.current()?.status !== 'DRAFT' || !appliesTo(processedAt, savedAt)) {
      return;
    }
    const filled = fieldsToFill(fields, this.form.getRawValue(), this.fileTitles, this.today);
    if (!filled.length) {
      return;
    }
    for (const [name, field] of filled) {
      const control = this.form.controls[name];
      control.setValue(field.value);
      control.markAsDirty();
    }
    const title = this.form.controls.title;
    if (
      filled.some(([name]) => name === 'titleUk') &&
      this.fileTitles.includes(title.value?.trim() ?? '')
    ) {
      title.setValue('');
      title.markAsDirty();
    }
    this.marks.update((marks) => ({ ...marks, ...Object.fromEntries(filled) }));
    this.readingFilled.set(Object.keys(this.marks()).length);
  }

  private unmark(name: ExtractedFieldName, value: string | null): void {
    const mark = this.marks()[name];
    if (mark && mark.value !== value) {
      this.marks.update((marks) => {
        const rest = { ...marks };
        delete rest[name];
        return rest;
      });
    }
  }

  private persist(message: string): void {
    this.start();
    const request = this.store().pipe(
      finalize(() => (this.running = null)),
      share(),
    );
    this.running = request;
    request.subscribe({
      next: (award) => this.finish(award, message),
      error: (error: unknown) => this.failed(error),
    });
  }

  /** Saves what was entered or asked for while offline, once, when the connection returns. */
  private reconnected(): void {
    this.submitRefused.set(false);
    if (this.saving() || this.leaving) {
      return;
    }
    if (this.loading()) {
      return;
    }
    if (this.loadFailed() !== null) {
      this.retry();
      return;
    }
    const due = this.pending() || (this.changedOffline && this.form.dirty);
    this.changedOffline = false;
    if (!due) {
      return;
    }
    if (this.form.invalid || this.unitMissing()) {
      this.pending.set(false);
      this.titleNeeded.set(this.form.hasError('titleRequired'));
      this.form.markAllAsTouched();
      this.showFirstError();
      return;
    }
    this.persist('awards.messages.reconnected');
  }

  private send(): void {
    this.start();
    this.store()
      .pipe(switchMap((award) => this.service.submit(award.id, award.version)))
      .subscribe({
        next: (award) => this.submitted(award),
        error: (error: unknown) => this.submitFailed(error),
      });
  }

  /**
   * Asks for a category that is not in the catalogue; the draft takes the root category of the chosen level
   * until an administrator settles the proposal, which is sent with the next save.
   *
   * @param typed the text typed in the category field
   */
  proposeCategory(typed: string): void {
    const shown = this.shownProposal();
    const data: CategoryProposalData = {
      name: typed || shown?.name || '',
      level: shown?.level ?? this.suggestions()[0]?.level ?? null,
      note: shown?.note ?? null,
    };
    this.dialog
      .open(CategoryProposalDialogComponent, { data, width: '520px' })
      .afterClosed()
      .pipe(filter((result): result is CategoryProposal => !!result))
      .subscribe((result) => {
        const root = this.rootOf(result.level);
        if (root === null) {
          return;
        }
        this.proposal.set(result);
        const control = this.form.controls.categoryId;
        control.setValue(root);
        control.markAsDirty();
        control.markAsTouched();
      });
  }

  /** Drops the proposed category; the category is chosen again. */
  dropProposal(): void {
    this.proposal.set(null);
    const control = this.form.controls.categoryId;
    control.setValue(null);
    control.markAsDirty();
  }

  private rootOf(level: RecognitionLevel): number | null {
    return (
      this.categories().find((item) => item.depth === 0 && item.category.level === level)?.category
        .id ?? null
    );
  }

  remove(): void {
    const id = this.id;
    if (id === null || !this.removable() || this.saving()) {
      return;
    }
    confirmAction(this.dialog, 'awards.remove')
      .pipe(
        filter(Boolean),
        switchMap(() => this.startRemoval(id)),
      )
      .subscribe({
        next: () => this.removed(),
        error: (error: unknown) =>
          problemStatus(error) === HttpStatusCode.NotFound ? this.removed() : this.failed(error),
      });
  }

  errorKey(field: FieldName): string | null {
    return fieldErrorKey(this.form.controls[field].errors);
  }

  /**
   * The language tab shown for a text.
   *
   * @param kind the title or the description
   * @returns its shown language
   */
  tab(kind: TextKind): FormLanguage {
    return this.tabs()[kind];
  }

  /**
   * Shows a language tab of a text.
   *
   * @param kind the title or the description
   * @param language the language to show
   */
  setTab(kind: TextKind, language: FormLanguage): void {
    this.tabs.update((tabs) => ({ ...tabs, [kind]: language }));
  }

  /**
   * Whether a text is entered in a language, which marks its tab.
   *
   * @param kind the title or the description
   * @param language the language
   * @returns whether that field holds text
   */
  filledIn(kind: TextKind, language: FormLanguage): boolean {
    return !empty(this.values()[TEXT_FIELDS[kind][language]]);
  }

  /**
   * Shows and focuses a field: its step on a phone and its language tab.
   *
   * @param field the field to go to
   */
  goTo(field: FieldName): void {
    this.reveal(field);
    const index = STEP_FIELDS.findIndex((names) => names.includes(field));
    if (this.steps && index >= 0) {
      this.step.set(index + 1);
    }
    this.focusLater(() => this.fieldElement(field));
  }

  choose(suggestion: CategorySuggestion): void {
    this.form.controls.categoryId.setValue(suggestion.id);
    this.form.controls.categoryId.markAsDirty();
  }

  /** The name of a colleague as offered, and as shown in the search once chosen. */
  readonly colleagueName = (person: Person | string | null): string =>
    typeof person === 'object' && person
      ? `${person.lastName} ${person.firstName}`
      : (person ?? '');

  unitName(unit: UnitRef): string {
    return organizationName(unit, this.language.current());
  }

  optionName(category: CategoryRef): string {
    return categoryName(category, this.language.current());
  }

  matchTitle(match: DuplicateMatch): string {
    return awardTitle(match, this.language.current());
  }

  /** Marks the unit picker or the colleague search when that choice is made without a unit or colleague. */
  private unitMissing(): boolean {
    const { recipient, recipientOrganizationId, recipientUserId, colleague } = this.form.controls;
    const missing = recipient.value === 'UNIT' && recipientOrganizationId.value === null;
    if (missing) {
      recipientOrganizationId.setErrors({ required: true });
    }
    const noColleague = recipient.value === 'COLLEAGUE' && recipientUserId.value === null;
    if (noColleague) {
      colleague.setErrors({ required: true });
    }
    return missing || noColleague;
  }

  private searchColleagues(query: string): Observable<Person[]> {
    if (query.length < COLLEAGUE_MIN_LENGTH) {
      return of([]);
    }
    return this.people.list(query).pipe(
      map((page) => page.content.filter((person) => person.status === 'UNCLAIMED')),
      catchError(() => of([])),
    );
  }

  /** Opens a new award for a colleague without an account; the upload step is left out, it saves an own draft. */
  private preselect(personId: number): void {
    this.form.controls.recipient.setValue('COLLEAGUE');
    this.people.get(personId).subscribe({
      next: (person) => {
        if (person.status === 'UNCLAIMED' && this.form.controls.recipient.value === 'COLLEAGUE') {
          this.form.controls.colleague.setValue(person);
        }
      },
      error: () => this.colleagues.set([]),
    });
  }

  private startRemoval(id: number): Observable<void> {
    this.start();
    return this.service.remove(id);
  }

  private removed(): void {
    this.saving.set(false);
    this.dropCopy();
    this.leaving = true;
    void this.router.navigate(['/awards'], {
      replaceUrl: true,
      state: { notice: 'awards.messages.removed' },
    });
  }

  private suggestionInput(): Observable<{ title: string; organization: string }> {
    const { title, titleUk, awardingOrganization } = this.form.controls;
    return merge(title.valueChanges, titleUk.valueChanges, awardingOrganization.valueChanges).pipe(
      debounceTime(SUGGEST_DEBOUNCE),
      map(() => ({
        title: [titleUk.value, title.value]
          .map((value) => value?.trim().substring(0, SUGGEST_TEXT_LIMIT) ?? '')
          .filter((value) => value !== '')
          .join(' '),
        organization: awardingOrganization.value?.trim().substring(0, SUGGEST_TEXT_LIMIT) ?? '',
      })),
      distinctUntilChanged((a, b) => a.title === b.title && a.organization === b.organization),
    );
  }

  private submitted(award: Award): void {
    this.finish(award, null);
    this.leaving = true;
    void this.router.navigate(['/awards', award.id, 'submitted'], { replaceUrl: true });
  }

  private submitFailed(error: unknown): void {
    const matches = duplicateMatches(error);
    if (problemType(error) !== 'award-possible-duplicate' || !matches.length || this.id === null) {
      this.failed(error);
      return;
    }
    const id = this.id;
    this.saving.set(false);
    this.dropCopy();
    this.dialog
      .open(DuplicateDialogComponent, { data: { matches }, width: '480px' })
      .afterClosed()
      .subscribe((confirmed?: boolean) => {
        if (!confirmed) {
          this.message.set('awards.messages.saved');
          return;
        }
        this.start();
        this.service.submit(id, this.version, true).subscribe({
          next: (award) => this.submitted(award),
          error: (failure: unknown) => this.failed(failure),
        });
      });
  }

  private load(id: number): void {
    this.loading.set(true);
    this.service.get(id).subscribe({
      next: (award) => {
        this.loading.set(false);
        if (award.status !== 'DRAFT') {
          this.leaving = true;
          void this.router.navigate(['/awards', award.id], { replaceUrl: true });
          return;
        }
        this.loadFailed.set(null);
        this.show(award);
        this.pickTabs();
        this.returned.set(
          award.request?.status === 'RETURNED'
            ? { comment: award.request.returnComment ?? null }
            : null,
        );
        this.stale.set(false);
        this.problem.set(null);
        this.offerCopy();
      },
      error: (error: unknown) => {
        this.loading.set(false);
        if (problemStatus(error) === HttpStatusCode.NotFound) {
          this.notFound.set(true);
        } else if (this.current() !== null) {
          this.problem.set(this.problemKey(error));
        } else {
          this.loadFailed.set(problemType(error) === 'network' ? 'network' : readProblem(error));
        }
      },
    });
  }

  private store(): Observable<Award> {
    return this.storeForm().pipe(switchMap((award) => this.storeProposal(award)));
  }

  /** Sends the category proposal entered since the last save, once the draft it belongs to is saved. */
  private storeProposal(award: Award): Observable<Award> {
    const entered = this.proposal();
    if (!entered || award.category?.id !== this.rootOf(entered.level)) {
      return of(award);
    }
    return this.service.proposeCategory(award.id, entered, award.version).pipe(
      tap((proposed) => {
        this.proposal.set(null);
        this.show(proposed);
      }),
    );
  }

  private storeForm(): Observable<Award> {
    const value = this.value();
    if (this.id !== null) {
      return this.service
        .update(this.id, { ...value, recipientUserId: null }, this.version)
        .pipe(tap((award) => this.show(award)));
    }
    this.creationKey ??= crypto.randomUUID();
    return this.service.create(value, this.creationKey).pipe(
      tap(({ award, repeated }) => {
        this.dropCopy();
        this.id = award.id;
        this.creationKey = null;
        this.location.replaceState(`/awards/${award.id}/edit`);
        this.show(award);
        if (repeated && JSON.stringify(this.value()) !== JSON.stringify(value)) {
          this.restoreOffer.set(value);
        }
      }),
      map(({ award }) => award),
    );
  }

  private show(award: Award): void {
    this.current.set(award);
    this.version = award.version;
    this.form.reset({
      recipient: award.ownerWithoutAccount ? 'COLLEAGUE' : award.recipient.type,
      recipientOrganizationId: award.recipient.organization?.id ?? null,
      recipientUserId: award.ownerWithoutAccount ? award.owner.id : null,
      title: award.title ?? '',
      titleUk: award.titleUk ?? '',
      description: award.description ?? '',
      descriptionUk: award.descriptionUk ?? '',
      categoryId: award.category?.id ?? null,
      awardingOrganization: award.awardingOrganization ?? '',
      awardDate: award.awardDate ?? '',
      externalUrl: award.externalUrl ?? '',
    });
  }

  private start(): void {
    this.saving.set(true);
    this.pending.set(false);
    this.titleNeeded.set(false);
    this.submitRefused.set(false);
    this.message.set(null);
    this.problem.set(null);
  }

  private finish(award: Award, message: string | null): void {
    this.saving.set(false);
    this.dropCopy();
    this.message.set(message);
    this.form.markAsPristine();
    this.current.set(award);
  }

  private failed(error: unknown): void {
    this.saving.set(false);
    if (error instanceof HttpErrorResponse && error.status === 0) {
      this.connectivity.unreachable();
      this.goPending(true);
      return;
    }
    const known = this.id !== null || this.creationKey !== null;
    if (known && problemStatus(error) === HttpStatusCode.NotFound) {
      this.deletedElsewhere();
      return;
    }
    const type = problemType(error);
    if (type === 'award-not-editable' && this.id !== null) {
      this.dropCopy();
      this.leaving = true;
      void this.router.navigate(['/awards', this.id], { state: { problem: type } });
      return;
    }
    if (type === 'award-stale') {
      this.keepCopy(true);
      this.stale.set(true);
    }
    for (const problem of fieldProblems(error)) {
      const person = problem.field === 'recipientUserId';
      const control = this.form.get(person ? 'colleague' : problem.field);
      control?.setErrors({ server: person ? `person-${problem.code}` : problem.code });
      control?.markAsTouched();
      if (problem.field === 'recipientOrganizationId') {
        this.recipientKept.set(true);
      }
    }
    this.problem.set(this.problemKey(error));
    this.showFirstError();
  }

  /** Shows the language tab of a text field in error; on a phone, moves to its step and focuses the field. */
  private showFirstError(): void {
    this.revealErrors();
    const index = STEP_FIELDS.findIndex((_, step) => this.stepInvalid(step));
    if (!this.steps || index < 0) {
      return;
    }
    if (index + 1 === this.step()) {
      this.focusLater(() => this.invalidField(index));
      return;
    }
    this.showStep(index + 1, false);
  }

  private stepInvalid(index: number): boolean {
    const fields = STEP_FIELDS[index].some((name) => this.form.get(name)?.invalid);
    return fields || (index === 0 && (this.form.hasError('titleRequired') || this.unitMissing()));
  }

  private showStep(step: number, header: boolean): void {
    const target = Math.min(Math.max(step, 1), this.stepCount);
    const marked = STEP_FIELDS[target - 1].map((name) => {
      const control = this.form.get(name);
      return { control, errors: control?.errors ?? null, value: control?.value };
    });
    this.step.set(target);
    this.focusLater(() => {
      for (const { control, errors, value } of marked) {
        if (control && errors && control.value === value) {
          control.setErrors(errors);
        }
      }
      this.changes.markForCheck();
      return header
        ? this.host.nativeElement.querySelector('[data-testid="award-step"]')
        : this.invalidField(target - 1);
    });
  }

  private invalidField(index: number): HTMLElement | null {
    for (const name of STEP_FIELDS[index]) {
      const element = this.form.get(name)?.invalid ? this.fieldElement(name) : null;
      if (element) {
        return element;
      }
    }
    return index === 0
      ? this.host.nativeElement.querySelector('[data-testid="award-title-uk"]')
      : null;
  }

  private fieldElement(name: string): HTMLElement | null {
    const root = this.host.nativeElement;
    if (name === 'categoryId') {
      return root.querySelector('[data-testid="award-category"]');
    }
    const element = root.querySelector<HTMLElement>(`[formcontrolname="${name}"]`);
    return element?.matches('mat-button-toggle-group')
      ? element.querySelector<HTMLElement>('.mat-button-toggle-checked button, button')
      : element;
  }

  private reveal(field: string): void {
    for (const kind of ['title', 'description'] as const) {
      for (const language of this.languages) {
        if (TEXT_FIELDS[kind][language] === field) {
          this.setTab(kind, language);
        }
      }
    }
  }

  /** Shows the tab of a title or description in error, Ukrainian first; a missing title opens Ukrainian. */
  private revealErrors(): void {
    for (const kind of ['title', 'description'] as const) {
      const { uk, en } = TEXT_FIELDS[kind];
      const missing = kind === 'title' && this.form.hasError('titleRequired');
      if (missing || this.form.controls[uk].invalid) {
        this.setTab(kind, 'uk');
      } else if (this.form.controls[en].invalid) {
        this.setTab(kind, 'en');
      }
    }
  }

  /** Opens the English tab of a text entered only in English. */
  private pickTabs(): void {
    const raw = this.form.getRawValue();
    const only = (kind: TextKind): FormLanguage =>
      empty(raw[TEXT_FIELDS[kind].uk]) && !empty(raw[TEXT_FIELDS[kind].en]) ? 'en' : 'uk';
    this.tabs.set({ title: only('title'), description: only('description') });
  }

  private focusLater(target: () => HTMLElement | null): void {
    afterNextRender(
      () => {
        target()?.focus();
        this.category()?.closeList();
      },
      { injector: this.injector },
    );
  }

  private goPending(evenIfPristine: boolean): void {
    this.message.set(null);
    this.pending.set(true);
    this.keepCopy(evenIfPristine);
  }

  /** The draft was deleted in another window: the typed values become a new draft that is not saved yet. */
  private deletedElsewhere(): void {
    this.dropCopy();
    this.id = null;
    this.creationKey = null;
    this.version = 0;
    this.current.set(null);
    this.stale.set(false);
    this.message.set(null);
    this.location.replaceState('/awards/new');
    this.form.markAsDirty();
    this.keepCopy();
    this.problem.set('awards.problems.award-deleted');
  }

  private problemKey(error: unknown): string {
    const fields = fieldProblems(error);
    const onlyRecipient =
      fields.length === 1 &&
      fields[0].field === 'recipientOrganizationId' &&
      fields[0].code === 'out-of-scope';
    const type = onlyRecipient ? 'recipient-out-of-scope' : problemType(error);
    return `awards.problems.${knownProblem(type, KNOWN_PROBLEMS)}`;
  }

  private clearMarkedErrors(): void {
    this.problem.set(null);
    for (const control of Object.values(this.form.controls)) {
      if (control.hasError('server') || control.hasError('required')) {
        control.updateValueAndValidity({ emitEvent: false });
      }
    }
  }

  private value(): AwardForm {
    const raw = this.form.getRawValue();
    return {
      title: text(raw.title),
      titleUk: text(raw.titleUk),
      description: text(raw.description),
      descriptionUk: text(raw.descriptionUk),
      categoryId: raw.categoryId ?? null,
      awardingOrganization: text(raw.awardingOrganization),
      awardDate: text(raw.awardDate),
      externalUrl: text(raw.externalUrl),
      recipientOrganizationId:
        raw.recipient === 'UNIT' ? (raw.recipientOrganizationId ?? null) : null,
      recipientUserId: raw.recipient === 'COLLEAGUE' ? (raw.recipientUserId ?? null) : null,
    };
  }

  private offerCopy(): void {
    const userId = this.copyOwner();
    const copy = userId ? this.copies.load<AwardForm>(userId, this.copyName()) : null;
    const differs = copy && JSON.stringify(copy) !== JSON.stringify(this.value());
    this.restoreOffer.set(differs ? copy : null);
  }

  private keepCopy(evenIfPristine = false): void {
    const userId = this.copyOwner();
    if (userId && (this.form.dirty || evenIfPristine) && !this.leaving) {
      this.notStored.set(!this.copies.save(userId, this.copyName(), this.value()));
      if (this.id === null && this.offline()) {
        this.creationKey ??= this.copies.load<string>(userId, NEW_KEY) ?? crypto.randomUUID();
        this.copies.save(userId, NEW_KEY, this.creationKey);
      }
    }
  }

  private dropCopy(): void {
    const userId = this.copyOwner();
    if (!userId) {
      return;
    }
    this.copies.remove(userId, this.copyName());
    if (this.id === null && this.creationKey !== null) {
      if (this.copies.load<string>(userId, NEW_KEY) === this.creationKey) {
        this.copies.remove(userId, NEW_KEY);
      }
    }
  }

  /** The user the form was opened for; the copy stays theirs while the session is being renewed or has ended. */
  private copyOwner(): string | null {
    this.owner ??= this.auth.userId();
    return this.owner;
  }

  private copyName(): string {
    return this.id === null ? 'award-new' : `award-${this.id}`;
  }
}

function recipientOf(copy: AwardForm): RecipientChoice {
  if (copy.recipientUserId) {
    return 'COLLEAGUE';
  }
  return copy.recipientOrganizationId ? 'UNIT' : 'PERSON';
}
