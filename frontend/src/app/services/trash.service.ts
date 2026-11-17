import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, Page } from '../models/entry.model';

/** The trash: list, restore, delete permanently, empty. */
@Injectable({ providedIn: 'root' })
export class TrashService {
  private readonly http = inject(HttpClient);

  list(page = 0, size = 50): Observable<Page<Entry>> {
    return this.http.get<Page<Entry>>('/api/trash', { params: { page, size } });
  }

  restore(id: string): Observable<Entry> {
    return this.http.post<Entry>(`/api/trash/${encodeURIComponent(id)}/restore`, null);
  }

  deletePermanently(id: string): Observable<void> {
    return this.http.delete<void>(`/api/trash/${encodeURIComponent(id)}`);
  }

  empty(): Observable<void> {
    return this.http.delete<void>('/api/trash');
  }
}
