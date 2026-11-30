import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AddShortsRequest, EntryShort, OrderShortsRequest, ShortLookup } from '../models/short.model';

/**
 * The shorts of an entry (step 30, plan.md → Feature 22 "API"). Every call answers the whole ordered list, except
 * remove (204). A hidden, trashed or missing entry is the plain 404.
 */
@Injectable({ providedIn: 'root' })
export class ShortService {
  private readonly http = inject(HttpClient);

  /** The key and YouTube's title of a link that is on no entry yet. */
  lookup(link: string): Observable<ShortLookup> {
    return this.http.get<ShortLookup>('/api/shorts/title', { params: { link } });
  }

  list(entryId: string): Observable<EntryShort[]> {
    return this.http.get<EntryShort[]>(shorts(entryId));
  }

  add(entryId: string, links: string[]): Observable<EntryShort[]> {
    const body: AddShortsRequest = { links };
    return this.http.post<EntryShort[]>(shorts(entryId), body);
  }

  order(entryId: string, ids: string[]): Observable<EntryShort[]> {
    const body: OrderShortsRequest = { ids };
    return this.http.put<EntryShort[]>(`${shorts(entryId)}/order`, body);
  }

  remove(entryId: string, shortId: string): Observable<void> {
    return this.http.delete<void>(`${shorts(entryId)}/${encodeURIComponent(shortId)}`);
  }
}

function shorts(entryId: string): string {
  return `/api/entries/${encodeURIComponent(entryId)}/shorts`;
}
