import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { BackupService } from '../../services/backup.service';

/** Downloads everything the session may see as one JSON file (the in-app export; the database backup is a script). */
@Component({
  selector: 'app-export-page',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './export.page.html',
  styleUrl: './export.page.scss',
})
export class ExportPage {
  private readonly service = inject(BackupService);

  readonly busy = signal(false);
  readonly error = signal(false);

  /** Hands the file to the browser as a download; replaceable in tests. */
  save: (blob: Blob, filename: string) => void = (blob, filename) => {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
  };

  download(): void {
    this.busy.set(true);
    this.error.set(false);
    this.service.export().subscribe({
      next: (blob) => {
        this.save(blob, `pmdb-export-${new Date().toISOString().slice(0, 10)}.json`);
        this.busy.set(false);
      },
      error: () => {
        this.error.set(true);
        this.busy.set(false);
      },
    });
  }
}
