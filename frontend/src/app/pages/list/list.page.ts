import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, Subject, switchMap } from 'rxjs';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { Entry, ListFilter, ListQuery, ListSort } from '../../models/entry.model';
import { EntryType } from '../../models/field.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { failureMessage } from '../../utils/api-error';
import { describeEntry } from '../../utils/field-format';

/** The library: quick filters (watchlist, watched, currently watching, status needs input), type, sort and paging. */
@Component({
  selector: 'app-list-page',
  imports: [
    RouterLink,
    MatButtonToggleModule,
    MatListModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatSelectModule,
    MatSlideToggleModule,
    HiddenIconComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list.page.html',
  styleUrl: './list.page.scss',
})
export class ListPage implements OnInit {
  private readonly entryService = inject(EntryService);
  private readonly fieldService = inject(FieldService);

  protected readonly filters: { value: ListFilter; label: string }[] = [
    { value: 'ALL', label: 'All' },
    { value: 'WATCHLIST', label: 'Watchlist' },
    { value: 'WATCHED', label: 'Watched' },
    { value: 'WATCHING', label: 'Currently watching' },
    { value: 'STATUS_NEEDS_INPUT', label: 'Status needs input' },
  ];

  readonly filter = signal<ListFilter>('ALL');
  readonly type = signal<EntryType | null>(null);
  readonly sort = signal<ListSort>('TITLE');
  readonly hiddenOnly = signal(false);
  readonly page = signal(0);
  readonly size = signal(50);
  readonly entries = signal<Entry[]>([]);
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  /** The hidden filter only exists for full-mode sessions. */
  protected readonly canHide = this.fieldService.canHide;
  private readonly statusField = computed(() => this.fieldService.field('status'));

  /** Every reload goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<ListQuery>();

  constructor() {
    this.requests
      .pipe(
        switchMap((query) =>
          this.entryService.list(query).pipe(
            catchError((err: unknown) => {
              this.error.set(failureMessage(err, 'Could not load the list.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((p) => {
        this.entries.set(p.items);
        this.total.set(p.total);
        this.loaded.set(true);
        this.error.set(null);
      });
  }

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    this.reload();
  }

  reload(): void {
    this.requests.next({
      filter: this.filter(),
      type: this.type(),
      sort: this.sort(),
      page: this.page(),
      size: this.size(),
      hiddenOnly: this.canHide() && this.hiddenOnly(),
    });
  }

  setFilter(value: ListFilter): void {
    this.filter.set(value);
    this.page.set(0);
    this.reload();
  }

  setType(value: EntryType | null): void {
    this.type.set(value);
    this.page.set(0);
    this.reload();
  }

  setSort(value: ListSort): void {
    this.sort.set(value);
    this.reload();
  }

  setHiddenOnly(value: boolean): void {
    this.hiddenOnly.set(value);
    this.page.set(0);
    this.reload();
  }

  onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }

  protected describe(e: Entry): string {
    return describeEntry(e, this.statusField());
  }
}
