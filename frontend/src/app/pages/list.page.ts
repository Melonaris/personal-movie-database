import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { formatFieldValue } from '../fields/field-format';
import { EntryType } from '../fields/field.model';
import { FieldService } from '../fields/field.service';
import { Entry, ListFilter, ListSort } from '../entries/entry.model';
import { EntryService } from '../entries/entry.service';
import { HiddenIconComponent } from '../entries/hidden-icon.component';

/** The library: quick filters (watchlist, watched, status needs input), type, sort and paging. */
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
  template: `
    <h2>Movies and series</h2>
    <div class="controls">
      <mat-button-toggle-group [value]="filter()" (change)="setFilter($event.value)" aria-label="Quick filter">
        @for (f of filters; track f.value) {
          <mat-button-toggle [value]="f.value" [attr.data-filter]="f.value">{{ f.label }}</mat-button-toggle>
        }
      </mat-button-toggle-group>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Type</mat-label>
        <mat-select [value]="type()" (selectionChange)="setType($event.value)">
          <mat-option [value]="null">Movies and series</mat-option>
          <mat-option value="MOVIE">Movies</mat-option>
          <mat-option value="SERIES">Series</mat-option>
        </mat-select>
      </mat-form-field>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Sort</mat-label>
        <mat-select [value]="sort()" (selectionChange)="setSort($event.value)">
          <mat-option value="TITLE">Title</mat-option>
          <mat-option value="CREATED">Recently added</mat-option>
          <mat-option value="UPDATED">Recently changed</mat-option>
          <mat-option value="RELEASE_DATE">Release date</mat-option>
        </mat-select>
      </mat-form-field>
      @if (canHide()) {
        <mat-slide-toggle class="hidden-filter" [checked]="hiddenOnly()" (change)="setHiddenOnly($event.checked)"
          >Only hidden</mat-slide-toggle
        >
      }
    </div>

    @if (error()) {
      <p class="error" role="alert">Could not load the list.</p>
    }
    <mat-nav-list>
      @for (e of entries(); track e.id) {
        <a mat-list-item [routerLink]="['/entries', e.id]" class="entry-row" [attr.data-id]="e.id">
          <span matListItemTitle>{{ e.title }} <app-hidden-icon [item]="e" /></span>
          <span matListItemLine>{{ describe(e) }}</span>
        </a>
      } @empty {
        @if (loaded()) {
          <p class="empty">Nothing here yet.</p>
        }
      }
    </mat-nav-list>
    <mat-paginator
      [length]="total()"
      [pageIndex]="page()"
      [pageSize]="size()"
      [pageSizeOptions]="[25, 50, 100]"
      (page)="onPage($event)"
    />
  `,
  styles: `
    .controls {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-bottom: 12px;
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class ListPage implements OnInit {
  private readonly entryService = inject(EntryService);
  private readonly fieldService = inject(FieldService);

  protected readonly filters: { value: ListFilter; label: string }[] = [
    { value: 'ALL', label: 'All' },
    { value: 'WATCHLIST', label: 'Watchlist' },
    { value: 'WATCHED', label: 'Watched' },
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
  readonly error = signal(false);
  /** The hidden filter only exists for full-mode sessions. */
  protected readonly canHide = this.fieldService.canHide;
  private readonly statusField = computed(() => this.fieldService.field('status'));

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    this.reload();
  }

  reload(): void {
    this.entryService
      .list({
        filter: this.filter(),
        type: this.type(),
        sort: this.sort(),
        page: this.page(),
        size: this.size(),
        hiddenOnly: this.canHide() && this.hiddenOnly(),
      })
      .subscribe({
        next: (p) => {
          this.entries.set(p.items);
          this.total.set(p.total);
          this.loaded.set(true);
          this.error.set(false);
        },
        error: () => this.error.set(true),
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
    const parts: string[] = [e.type === 'MOVIE' ? 'Movie' : 'Series'];
    const date = e.fields['releaseDate'];
    if (date?.state === 'KNOWN' && typeof date.value === 'string') {
      parts.push(date.value.slice(0, 4));
    }
    const status = this.statusField();
    const value = e.fields['status'];
    if (status && value) {
      parts.push(value.state === 'MISSING' ? 'status needs input' : formatFieldValue(status, value));
    }
    return parts.join(' · ');
  }
}
