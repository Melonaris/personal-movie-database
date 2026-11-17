import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatListModule } from '@angular/material/list';
import { Entry } from '../entries/entry.model';
import { EntryService } from '../entries/entry.service';
import { HiddenIconComponent } from '../entries/hidden-icon.component';

/** Deleted entries with Restore and Delete permanently; Empty trash. Permanent deletion asks for confirmation. */
@Component({
  selector: 'app-trash-page',
  imports: [MatButtonModule, MatListModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Trash</h2>
    @if (entries().length) {
      <button mat-stroked-button type="button" class="empty-trash" (click)="emptyTrash()">Empty trash</button>
    }
    <mat-list>
      @for (e of entries(); track e.id) {
        <mat-list-item class="trash-row" [attr.data-id]="e.id">
          <span matListItemTitle>{{ e.title }} <app-hidden-icon [item]="e" /></span>
          <span matListItemLine>{{ e.type === 'MOVIE' ? 'Movie' : 'Series' }} · deleted {{ day(e.deletedAt) }}</span>
          <span matListItemMeta class="row-actions">
            <button mat-button type="button" class="restore" (click)="restore(e)">Restore</button>
            <button mat-button type="button" class="delete-permanently" (click)="deletePermanently(e)">
              Delete permanently
            </button>
          </span>
        </mat-list-item>
      } @empty {
        @if (loaded()) {
          <p class="empty">The trash is empty.</p>
        }
      }
    </mat-list>
  `,
  styles: `
    .empty-trash {
      margin-bottom: 8px;
    }
    .row-actions {
      display: flex;
      gap: 4px;
    }
  `,
})
export class TrashPage implements OnInit {
  private readonly service = inject(EntryService);

  readonly entries = signal<Entry[]>([]);
  readonly loaded = signal(false);

  /** Asks before deleting for good; replaceable in tests. */
  confirm: (message: string) => boolean = (message) => window.confirm(message);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.service.trash(0, 200).subscribe((p) => {
      this.entries.set(p.items);
      this.loaded.set(true);
    });
  }

  restore(e: Entry): void {
    this.service.restore(e.id).subscribe(() => this.reload());
  }

  deletePermanently(e: Entry): void {
    if (this.confirm(`Delete "${e.title}" permanently? This can't be undone.`)) {
      this.service.deletePermanently(e.id).subscribe(() => this.reload());
    }
  }

  emptyTrash(): void {
    const n = this.entries().length;
    if (this.confirm(`Delete all ${n} entries in the trash permanently? This can't be undone.`)) {
      this.service.emptyTrash().subscribe(() => this.reload());
    }
  }

  protected day(iso: string | undefined): string {
    return iso ? iso.slice(0, 10) : '';
  }
}
