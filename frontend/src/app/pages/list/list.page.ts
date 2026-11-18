import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { Entry, ListFilter, ListSort } from '../../models/entry.model';
import { EntryType } from '../../models/field.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { formatFieldValue } from '../../utils/field-format';
import { fieldValueOf } from '../../utils/field-values';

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
    if (e.releaseDate) {
      parts.push(e.releaseDate.slice(0, 4));
    }
    const status = this.statusField();
    const value = fieldValueOf(e, 'status');
    if (status && value) {
      parts.push(value.state === 'MISSING' ? 'status needs input' : formatFieldValue(status, value));
    }
    return parts.join(' · ');
  }
}
