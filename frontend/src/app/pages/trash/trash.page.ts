import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { Entry } from '../../models/entry.model';
import { TrashService } from '../../services/trash.service';
import { failureMessage } from '../../utils/api-error';
import { localDay } from '../../utils/dates';

/** Deleted entries with Restore and Delete permanently; Empty trash. Permanent deletion asks for confirmation. */
@Component({
  selector: 'app-trash-page',
  imports: [MatButtonModule, MatListModule, MatPaginatorModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trash.page.html',
  styleUrl: './trash.page.scss',
})
export class TrashPage implements OnInit {
  private readonly service = inject(TrashService);

  readonly entries = signal<Entry[]>([]);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  /** All entries in the trash (the list shows one page); "Empty trash" deletes all of them. */
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(200);

  /** Asks before deleting for good; replaceable in tests. */
  confirm: (message: string) => boolean = (message) => window.confirm(message);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.service.list(this.page(), this.size()).subscribe({
      next: (p) => {
        if (!p.items.length && p.total > 0 && this.page() > 0) {
          // the last entry of the last page is gone: go back to the first page
          this.page.set(0);
          this.reload();
          return;
        }
        this.entries.set(p.items);
        this.total.set(p.total);
        this.loaded.set(true);
      },
      error: (err: unknown) => this.error.set(failureMessage(err, 'Could not load the trash.')),
    });
  }

  onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }

  restore(e: Entry): void {
    this.service.restore(e.id).subscribe(this.afterChange('Could not restore the entry.'));
  }

  deletePermanently(e: Entry): void {
    if (this.confirm(`Delete "${e.title}" permanently? This can't be undone.`)) {
      this.service.deletePermanently(e.id).subscribe(this.afterChange('Could not delete the entry.'));
    }
  }

  emptyTrash(): void {
    const n = this.total();
    if (this.confirm(`Delete all ${n} entries in the trash permanently? This can't be undone.`)) {
      this.service.empty().subscribe(this.afterChange('Could not empty the trash.'));
    }
  }

  /** Reloads the list after a change; a failed change shows its reason (the entry may be gone already: reload too). */
  private afterChange(fallback: string): { next: () => void; error: (err: unknown) => void } {
    return {
      next: () => {
        this.error.set(null);
        this.reload();
      },
      error: (err: unknown) => {
        this.error.set(failureMessage(err, fallback));
        this.reload();
      },
    };
  }

  /** The local calendar day of the deletion (not the UTC day). */
  protected day(iso: string | undefined): string {
    return localDay(iso);
  }
}
