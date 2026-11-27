import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, map, Subject, switchMap } from 'rxjs';
import { CompanyCardComponent, CompanyMenuRequest } from '../../components/company-card/company-card.component';
import {
  CompanyListOptionsComponent,
  LIST_OPTIONS_OFFERED,
} from '../../components/company-list-options/company-list-options.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { SortSelectComponent, SortSelectOption } from '../../components/sort-select/sort-select.component';
import { CompanyKind, CompanyListItem, CompanySort } from '../../models/company.model';
import { CompanyService } from '../../services/company.service';
import { LabelOptionsService } from '../../services/label-options.service';
import { failureMessage } from '../../utils/api-error';
import {
  CompaniesState,
  DEFAULT_COMPANIES_STATE,
  MAX_COMPANY_TEXT,
  companiesRequest,
  companyCountText,
  parseCompaniesParams,
  toCompaniesParams,
} from '../../utils/companies-query';
import { filterListOptions, listOptionParams } from '../../utils/company-list-options';
import { CompanyMenuOption, companyMenuOptions, withCompanyChange } from '../../utils/company-options';

/** How long the name input waits after the last keystroke before it filters the list (the Actors page's). */
export const SEARCH_DELAY_MS = 300;

/** Where the focus goes back to after the menu or a change: a card's ⋮ button or its link. */
interface FocusTarget {
  id: string;
  source: CompanyMenuRequest['source'];
}

const COMPANY_SORTS: SortSelectOption<CompanySort>[] = [
  { value: 'name', label: 'By name' },
  { value: 'entries', label: 'Most entries' },
];

const KINDS: SegmentedOption<CompanyKind>[] = [
  { value: 'studio', label: 'Studios' },
  { value: 'network', label: 'Networks' },
];

/**
 * The Studios & Networks page (plan.md → Feature 17): the Genres page's layout for two lists, switched by a segmented
 * control (**Studios** · **Networks**). Each lists every studio (or network) a live entry the session can see carries,
 * with its entry count, searchable by name and sorted by name or by entry count; a card opens the library filtered by it.
 * The state lives in the URL (`utils/companies-query`: `kind=networks`, `q`, `sort=entries`; defaults not written); the
 * page loads what the URL says from the kind's own endpoint (the last request wins).
 *
 * The full build's menu (`utils/company-options`) is opened from a card's ⋮ button, its right-click or the menu key;
 * saving goes through `LabelOptionsService` and the card changes in place (names are not unique, so nothing merges).
 */
@Component({
  selector: 'app-studios-networks-page',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    CompanyCardComponent,
    CompanyListOptionsComponent,
    SegmentedControlComponent,
    SortSelectComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './studios-networks.page.html',
  styleUrl: './studios-networks.page.scss',
})
export class StudiosNetworksPage {
  private readonly companies = inject(CompanyService);
  private readonly labelOptions = inject(LabelOptionsService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** The state the URL describes. */
  readonly state = signal<CompaniesState>(DEFAULT_COMPANIES_STATE);
  protected readonly kindOptions = KINDS;
  protected readonly sortOptions: SortSelectOption<CompanySort>[] = COMPANY_SORTS;
  /** Whether the list options draw anything: then the Sort sits in their row, else beside the search. */
  protected readonly optionsOffered = LIST_OPTIONS_OFFERED;
  protected readonly maxText = MAX_COMPANY_TEXT;
  /** The name input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  readonly items = signal<CompanyListItem[]>([]);
  /** The list options the URL carries (the full build's Only hidden); the page shows what they leave in view. */
  protected readonly optionParams = signal<Record<string, string>>({});
  protected readonly shown = computed(() => filterListOptions(this.items(), this.optionParams()));
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  /** The name text the shown results were filtered by (for the empty text). */
  private readonly shownQ = signal('');

  /** "23 studios" beside the sort (a polite live region). */
  protected readonly countText = computed(() =>
    this.loaded() ? companyCountText(this.state().kind, this.shown().length) : '',
  );
  protected readonly emptyText = computed(() => {
    const kind = this.state().kind;
    const q = this.shownQ();
    if (q) return `No ${kind} matches "${q}".`;
    return this.items().length ? 'Nothing matches these options.' : `No ${kind}s yet.`;
  });

  /** The studio or network whose menu is open, and where the menu opens (viewport coordinates). */
  protected readonly menuItem = signal<CompanyListItem | null>(null);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  /** The menu's items for it (none in the normal build, where no menu opens). */
  protected readonly menuOptions = computed<CompanyMenuOption[]>(() => {
    const item = this.menuItem();
    return item ? companyMenuOptions(item, this.state().kind) : [];
  });
  protected readonly menuLabel = computed(() => {
    const item = this.menuItem();
    return item ? `Actions for ${item.label.name}` : '';
  });
  protected readonly menuTrigger = viewChild.required(MatMenuTrigger);
  protected readonly menuIsOpen = signal(false);
  protected readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private menuOrigin: FocusTarget | null = null;
  private menuActed = false;
  /** Where the focus goes once the next load is shown. */
  private focusAfterLoad: FocusTarget | null = null;

  /** The last name text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  private firstUrl = true;
  private typingTimer: ReturnType<typeof setTimeout> | undefined;

  /** Every load goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<CompaniesState>();

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.typingTimer));
    this.requests
      .pipe(
        switchMap((state) =>
          this.companies.browse(state.kind, companiesRequest(state)).pipe(
            map((items) => ({ items, state })),
            catchError((err: unknown) => {
              this.error.set(failureMessage(err, `Could not load the ${state.kind}s.`));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ items, state }) => {
        this.items.set(items);
        this.shownQ.set(state.q.trim());
        this.loaded.set(true);
        this.error.set(null);
        const target = this.focusAfterLoad;
        this.focusAfterLoad = null;
        if (target) afterNextRender(() => this.focus(target), { injector: this.injector });
      });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(params));
  }

  /** Takes over a state from the URL and loads it when the request changes (a change of the kind, sort or text). */
  private applyUrl(params: ParamMap): void {
    const next = parseCompaniesParams(params);
    this.optionParams.set(listOptionParams(params));
    const first = this.firstUrl;
    this.firstUrl = false;
    const previous = this.state();
    this.state.set(next);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    if (!first && previous.kind !== next.kind) {
      // the other list: nothing of the old one stays on screen while it loads
      this.items.set([]);
      this.loaded.set(false);
      this.error.set(null);
    }
    if (
      first ||
      previous.kind !== next.kind ||
      previous.q.trim() !== next.q.trim() ||
      previous.sort !== next.sort
    ) {
      this.reload();
    }
  }

  /** Loads the list the state describes (again). */
  reload(): void {
    this.requests.next(this.state());
  }

  /** Navigates to the state with changes; the URL is what the page then loads. */
  private go(patch: Partial<CompaniesState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    this.navigate({ ...toCompaniesParams(next), ...this.optionParams() }, replace);
  }

  private navigate(queryParams: Record<string, string>, replace: boolean): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, replaceUrl: replace });
  }

  /** An option changed: the URL keeps the state and the other options, and sets or removes the changed ones. */
  protected setOptions(change: Record<string, string | null>): void {
    const params: Record<string, string> = { ...this.optionParams() };
    for (const [key, value] of Object.entries(change)) {
      if (value === null) delete params[key];
      else params[key] = value;
    }
    this.navigate({ ...toCompaniesParams(this.state()), ...params }, false);
  }

  // --- the name search ---------------------------------------------------------------------------------------------

  protected onSearchInput(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.typingTimer);
    this.typingTimer = setTimeout(() => this.commitSearch(), SEARCH_DELAY_MS);
  }

  /** Enter filters at once. */
  searchEntered(): void {
    clearTimeout(this.typingTimer);
    this.commitSearch();
  }

  /** The clear button: no name filter, at once; the focus stays in the input. */
  clearSearch(): void {
    clearTimeout(this.typingTimer);
    this.text.set('');
    this.commitSearch();
    this.searchInput()?.nativeElement.focus();
  }

  private commitSearch(): void {
    const q = this.text().trim();
    if (q === this.state().q.trim()) return;
    this.committedQ = q;
    this.go({ q }, true);
  }

  setSort(sort: CompanySort): void {
    this.go({ sort });
  }

  /** The Studios | Networks switch: the name text and the sort stay. */
  setKind(kind: CompanyKind): void {
    clearTimeout(this.typingTimer);
    const q = this.text().trim();
    this.committedQ = q;
    this.go({ kind, q });
  }

  // --- the menu (full build) ---------------------------------------------------------------------------------------

  /** Opens the menu for a card where the card asked (at the pointer, or below its link or ⋮ button). */
  protected openMenu(item: CompanyListItem, request: CompanyMenuRequest): void {
    this.menuItem.set(item);
    this.menuAt.set({ x: request.x, y: request.y });
    this.menuOrigin = { id: item.label.id, source: request.source };
    this.menuActed = false;
    const trigger = this.menuTrigger();
    if (trigger.menuOpen) trigger.closeMenu();
    // the anchor moves first, so the menu opens at its new place
    afterNextRender(() => trigger.openMenu(), { injector: this.injector });
  }

  /** The menu closed: without an action the focus goes back to the card. */
  protected menuClosed(): void {
    this.menuIsOpen.set(false);
    const origin = this.menuOrigin;
    if (!this.menuActed && origin) this.focus(origin);
  }

  /** Saves the picked option, then changes the card in place (no reload). */
  protected saveOption(option: CompanyMenuOption): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    const origin = this.menuOrigin;
    const kind = this.state().kind;
    this.labelOptions.save(kind, item.label.id, option.change).subscribe({
      next: () => {
        // the kind may have been switched while the request ran: then the list on screen is not the saved one's
        if (this.state().kind === kind) {
          this.items.update((list) =>
            list.map((i) => (i.label.id === item.label.id ? withCompanyChange(i, option.change) : i)),
          );
        }
        if (origin) afterNextRender(() => this.focus(origin), { injector: this.injector });
      },
      error: (err: unknown) => {
        this.error.set(failureMessage(err, `The ${kind} could not be saved.`));
        if (origin) this.focus(origin);
      },
    });
  }

  /** The card's ⋮ button or its link. */
  private focus(target: FocusTarget): void {
    const card = this.host.nativeElement.querySelector(`.company[data-id="${CSS.escape(target.id)}"]`);
    const el = card?.querySelector<HTMLElement>(target.source === 'button' ? '.more' : '.company-link');
    if (el) el.focus();
    else this.searchInput()?.nativeElement.focus();
  }
}
