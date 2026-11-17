import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, EntryRequest, ListQuery, Page } from '../models/entry.model';

/** Entries: list, get, create, update, move to the trash. */
@Injectable({ providedIn: 'root' })
export class EntryService {
  private readonly http = inject(HttpClient);

  list(query: ListQuery = {}): Observable<Page<Entry>> {
    let params = new HttpParams();
    if (query.filter && query.filter !== 'ALL') params = params.set('filter', query.filter);
    if (query.type) params = params.set('type', query.type);
    if (query.sort) params = params.set('sort', query.sort);
    if (query.page !== undefined) params = params.set('page', query.page);
    if (query.size !== undefined) params = params.set('size', query.size);
    if (query.hiddenOnly) params = params.set('hidden', 'true');
    return this.http.get<Page<Entry>>('/api/entries', { params });
  }

  get(id: string): Observable<Entry> {
    return this.http.get<Entry>(`/api/entries/${encodeURIComponent(id)}`);
  }

  create(body: EntryRequest): Observable<Entry> {
    return this.http.post<Entry>('/api/entries', body);
  }

  /** Changes only the properties present in `body`. */
  update(id: string, body: EntryRequest): Observable<Entry> {
    return this.http.patch<Entry>(`/api/entries/${encodeURIComponent(id)}`, body);
  }

  /** Moves the entry to the trash. */
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/entries/${encodeURIComponent(id)}`);
  }
}
