import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatListModule } from '@angular/material/list';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { Entry } from '../../models/entry.model';
import { TrashService } from '../../services/trash.service';
import { failureMessage } from '../../utils/api-error';
import { localDay } from '../../utils/dates';

/** Deleted entries with Restore and Delete permanently; Empty trash. Permanent deletion asks for confirmation. */
@Component({
  selector: 'app-trash-page',
  imports: [MatButtonModule, MatListModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trash.page.html',
  styleUrl: './trash.page.scss',
})
export class TrashPage implements OnInit {
  private readonly service = inject(TrashService);

  readonly entries = signal<Entry[]>([]);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  /** Asks before deleting for good; replaceable in tests. */
  confirm: (message: string) => boolean = (message) => window.confirm(message);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.service.list(0, 200).subscribe({
      next: (p) => {
        this.entries.set(p.items);
        this.loaded.set(true);
      },
      error: (err: unknown) => this.error.set(failureMessage(err, 'Could not load the trash.')),
    });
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
    const n = this.entries().length;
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
