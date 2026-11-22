import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, Subject, switchMap } from 'rxjs';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { LabelSearch, QueryGroupComponent } from '../../components/query-group/query-group.component';
import { SavedSearchesComponent } from '../../components/saved-searches/saved-searches.component';
import { Entry } from '../../models/entry.model';
import { Suggestion } from '../../models/label.model';
import { QueryGroup, SavedSearch, SearchRequest, SortDir } from '../../models/search.model';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { PersonService } from '../../services/person.service';
import { SavedSearchService } from '../../services/saved-search.service';
import { SearchService } from '../../services/search.service';
import { failureMessage, readableErrors } from '../../utils/api-error';
import { describeEntry } from '../../utils/field-format';
import { errorsOf } from '../../utils/field-values';
import { labelSuggestions, latestSuggestions } from '../../utils/label-suggestions';
import {
  buildFilter,
  fromFilter,
  incompleteCount,
  newGroup,
  splitSearchErrors,
  titleContains,
} from '../../utils/search-query';

/**
 * The dynamic search: a quick title search, the query builder (nested AND / OR groups of conditions, rendered from
 * /api/fields), sort and the results with paging, and the saved searches. The query is one signal; `request` is the
 * JSON it sends.
 */
@Component({
  selector: 'app-search-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatListModule,
    MatPaginatorModule,
    ItemBadgeComponent,
    QueryGroupComponent,
    SavedSearchesComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './search.page.html',
  styleUrl: './search.page.scss',
})
export class SearchPage implements OnInit {
  private readonly fieldService = inject(FieldService);
  private readonly searchService = inject(SearchService);
  private readonly labelService = inject(LabelService);
  private readonly savedSearchService = inject(SavedSearchService);
  private readonly personService = inject(PersonService);

  readonly query = signal<QueryGroup>(newGroup('AND'));
  readonly quickText = signal('');
  readonly sortField = signal('title');
  readonly sortDir = signal<SortDir>('ASC');
  readonly page = signal(0);
  readonly size = signal(50);
  readonly results = signal<Entry[]>([]);
  readonly total = signal(0);
  readonly searched = signal(false);
  readonly errors = signal<string[]>([]);
  readonly saved = signal<SavedSearch[]>([]);
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  /** Actor suggestions for the search-only `actor` field (step 13, decision D2); actors have an id and a name too. */
  private readonly actors = latestSuggestions(this.personService.search.bind(this.personService));
  /** Field key → suggestions, for the query builder. */
  readonly suggestions = computed<Record<string, Suggestion[]>>(() => ({
    tag: this.labels.tags(),
    genre: this.labels.genres(),
    composer: this.labels.composers(),
    actor: this.actors.list(),
  }));
  /** The actor suggestions have the picture on request (review R55b). */
  protected readonly pictureFields = ['actor'];
  /** Condition id → the backend's rejection of that condition in the last search, shown under the row. */
  readonly conditionErrors = signal<Record<number, string>>({});
  /**
   * Every search goes through here, with the request positions of its conditions; `switchMap` drops an older
   * request, so the last one always wins.
   */
  private readonly searches = new Subject<{ request: SearchRequest; paths: Map<string, number> }>();

  /** The fields the builder offers: the session's searchable fields from /api/fields. */
  protected readonly fields = this.fieldService.searchable;
  protected readonly sortableFields = computed(() => this.fieldService.fields().filter((f) => f.sortable));
  protected readonly incomplete = computed(() => incompleteCount(this.query(), this.fieldService.byKey()));
  private readonly statusField = computed(() => this.fieldService.field('status'));

  /** The filter of the current query and the request position of each of its conditions. */
  private readonly built = computed(() => buildFilter(this.query(), this.fieldService.byKey()));

  /** The request body for the current query, sort and page. */
  readonly request = computed<SearchRequest>(() => {
    const filter = this.built().filter;
    return {
      ...(filter ? { filter } : {}),
      sort: [{ field: this.sortField(), dir: this.sortDir() }],
      page: this.page(),
      size: this.size(),
    };
  });

  constructor() {
    this.searches
      .pipe(
        switchMap(({ request, paths }) =>
          this.searchService.search(request).pipe(
            catchError((err: unknown) => {
              this.showErrors(errorsOf(err, 'The search failed.'), paths);
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((p) => {
        this.results.set(p.items);
        this.total.set(p.total);
        this.searched.set(true);
        this.errors.set([]);
        this.conditionErrors.set({});
      });
  }

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    this.refreshSaved();
  }

  /** Runs the search from the first page. */
  search(): void {
    this.page.set(0);
    this.run();
  }

  /** The quick search box adds a "title contains" condition to the top-level group and searches. */
  quickSearch(): void {
    const text = this.quickText().trim();
    if (text === '') return;
    this.query.update((g) => ({ ...g, children: [...g.children, titleContains(text)] }));
    this.quickText.set('');
    this.search();
  }

  clear(): void {
    this.query.set(newGroup('AND'));
    this.results.set([]);
    this.total.set(0);
    this.searched.set(false);
    this.errors.set([]);
    this.conditionErrors.set({});
  }

  /** Saves the current filter and sort under a name (paging is not part of a saved search). */
  saveCurrent(name: string): void {
    const { filter, sort } = this.request();
    this.savedSearchService.create({ name, ...(filter ? { filter } : {}), sort }).subscribe({
      next: () => {
        this.errors.set([]);
        this.refreshSaved();
      },
      error: (err: unknown) => this.showErrors(errorsOf(err, 'The search could not be saved.'), this.built().paths),
    });
  }

  /** Loads a saved search into the builder and the sort controls, and runs it. */
  applySaved(saved: SavedSearch): void {
    this.query.set(fromFilter(saved.filter));
    this.sortField.set(saved.sort?.[0]?.field ?? 'title');
    this.sortDir.set(saved.sort?.[0]?.dir ?? 'ASC');
    this.search();
  }

  removeSaved(saved: SavedSearch): void {
    this.savedSearchService.delete(saved.id).subscribe({
      next: () => this.refreshSaved(),
      error: (err: unknown) => this.errors.set([failureMessage(err, 'The saved search could not be deleted.')]),
    });
  }

  setSortField(field: string): void {
    this.sortField.set(field);
    if (this.searched()) this.search();
  }

  setSortDir(dir: SortDir): void {
    this.sortDir.set(dir);
    if (this.searched()) this.search();
  }

  onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.run();
  }

  onLabelSearch(event: LabelSearch): void {
    if (event.field === 'actor') {
      this.actors.search(event.q);
      return;
    }
    const kind =
      event.field === 'tag' || event.field === 'genre' || event.field === 'composer' ? event.field : null;
    if (!kind) return;
    this.labels.search(kind, event.q);
  }

  protected setQuickText(event: Event): void {
    this.quickText.set((event.target as HTMLInputElement).value);
  }

  protected describe(e: Entry): string {
    return describeEntry(e, this.statusField());
  }

  private refreshSaved(): void {
    this.savedSearchService.list().subscribe({ next: (list) => this.saved.set(list), error: () => undefined });
  }

  private run(): void {
    this.searches.next({ request: this.request(), paths: this.built().paths });
  }

  /** A condition's errors go under its row; the rest (sort, limits) is listed above the results. */
  private showErrors(errors: Record<string, string>, paths: Map<string, number>): void {
    if (errors['request']) {
      this.errors.set([errors['request']]);
      this.conditionErrors.set({});
      return;
    }
    const { byCondition, rest } = splitSearchErrors(errors, paths);
    this.conditionErrors.set(byCondition);
    this.errors.set(readableErrors(rest));
  }
}
