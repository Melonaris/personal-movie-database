import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { RouterLink } from '@angular/router';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { ExportFile, ImportPreview, ImportResult } from '../../models/backup.model';
import { SimilarEntry } from '../../models/tmdb.model';
import { BackupService } from '../../services/backup.service';
import { failureMessage, fieldErrorsOf, readableErrors } from '../../utils/api-error';
import { parseExportFile } from '../../utils/import-file';

/**
 * Imports an export file in two steps: choose the file and look at the preview (counts and likely duplicates, which are
 * ticked to be skipped), then confirm. The page never interprets the entries; it sends the parsed file back unchanged.
 */
@Component({
  selector: 'app-import-page',
  imports: [MatButtonModule, MatCheckboxModule, RouterLink, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './import.page.html',
  styleUrl: './import.page.scss',
})
export class ImportPage {
  private readonly service = inject(BackupService);

  private file: ExportFile | null = null;

  readonly filename = signal('');
  readonly preview = signal<ImportPreview | null>(null);
  /** Positions of the entries to leave out; the duplicates start out ticked. */
  readonly skipped = signal<ReadonlySet<number>>(new Set());
  readonly result = signal<ImportResult | null>(null);
  /** What went wrong, as lines for the user (empty = nothing). */
  readonly problems = signal<string[]>([]);
  readonly busy = signal(false);

  readonly toImport = computed(() => (this.preview()?.entries ?? 0) - this.skipped().size);

  async choose(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const chosen = input.files?.item(0);
    input.value = ''; // so choosing the same file again works
    if (!chosen) return;
    this.reset();
    this.filename.set(chosen.name);
    const parsed = parseExportFile(await chosen.text());
    if ('error' in parsed) {
      this.problems.set([parsed.error]);
      return;
    }
    this.file = parsed.file;
    this.busy.set(true);
    this.service.preview(parsed.file).subscribe({
      next: (preview) => {
        this.preview.set(preview);
        this.skipped.set(new Set(preview.duplicates.map((d) => d.index)));
        this.busy.set(false);
      },
      error: (e) => this.fail(e, 'The file could not be checked.'),
    });
  }

  toggleSkip(index: number, skip: boolean): void {
    const next = new Set(this.skipped());
    if (skip) next.add(index);
    else next.delete(index);
    this.skipped.set(next);
  }

  confirm(): void {
    if (!this.file) return;
    this.busy.set(true);
    this.problems.set([]);
    this.service.import(this.file, [...this.skipped()].sort((a, b) => a - b)).subscribe({
      next: (result) => {
        this.result.set(result);
        this.preview.set(null);
        this.file = null;
        this.busy.set(false);
      },
      error: (e) => this.fail(e, 'The import failed; nothing was imported.'),
    });
  }

  reset(): void {
    this.file = null;
    this.filename.set('');
    this.preview.set(null);
    this.skipped.set(new Set());
    this.result.set(null);
    this.problems.set([]);
  }

  protected summary(r: ImportResult): string {
    const imported = `Imported ${r.imported} ${r.imported === 1 ? 'entry' : 'entries'}`;
    return r.skipped ? `${imported}, skipped ${r.skipped}.` : `${imported}.`;
  }

  protected describe(m: SimilarEntry): string {
    const type = m.type === 'MOVIE' ? 'Movie' : 'Series';
    return m.year ? `${type} · ${m.year}` : type;
  }

  private fail(error: unknown, fallback: string): void {
    const errors = fieldErrorsOf(error);
    this.problems.set(errors ? [fallback, ...readableErrors(errors)] : [failureMessage(error, fallback)]);
    this.busy.set(false);
  }
}
