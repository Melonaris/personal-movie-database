import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ExportFile, ImportPreview, ImportResult } from '../models/backup.model';

/** The JSON export and import (not the database backup, which is `scripts/backup.sh`). */
@Injectable({ providedIn: 'root' })
export class BackupService {
  private readonly http = inject(HttpClient);

  /** The export file as a blob, ready to be saved. */
  export(): Observable<Blob> {
    return this.http.get('/api/export', { responseType: 'blob' });
  }

  /** What importing the file would do; nothing is changed. */
  preview(file: ExportFile): Observable<ImportPreview> {
    return this.http.post<ImportPreview>('/api/import/preview', file);
  }

  /** Imports the file as new entries, except the entries at the positions in `skip`. */
  import(file: ExportFile, skip: number[]): Observable<ImportResult> {
    return this.http.post<ImportResult>('/api/import', { ...file, skip });
  }
}
