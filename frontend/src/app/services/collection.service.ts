import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Collection,
  CollectionCreateRequest,
  CollectionDetail,
  CollectionEntriesRequest,
  CollectionUpdateRequest,
} from '../models/collection.model';
import { Entry, Page } from '../models/entry.model';

/** Collections (step 28, docs/plan.md → Feature 20): the only HttpClient user of `/api/collections` and an entry's collections. */
@Injectable({ providedIn: 'root' })
export class CollectionService {
  private readonly http = inject(HttpClient);

  /** Every collection that exists for the session, flat. */
  list(): Observable<Collection[]> {
    return this.http.get<Collection[]>('/api/collections');
  }

  /** One collection with its parents, sub-collections and its direct entries' ids. */
  get(id: string): Observable<CollectionDetail> {
    return this.http.get<CollectionDetail>(`/api/collections/${id}`);
  }

  /** The direct entries of a collection, by title, one page. */
  entries(id: string, request: CollectionEntriesRequest = {}): Observable<Page<Entry>> {
    const params: Record<string, string> = {};
    if (request.type) params['type'] = request.type;
    if (request.page !== undefined) params['page'] = String(request.page);
    if (request.size !== undefined) params['size'] = String(request.size);
    return this.http.get<Page<Entry>>(`/api/collections/${id}/entries`, { params });
  }

  /** The collections an entry is directly in (the entry page's tab). */
  ofEntry(entryId: string): Observable<Collection[]> {
    return this.http.get<Collection[]>(`/api/entries/${entryId}/collections`);
  }

  /** Creates a collection with its first members (a 400 names `members` when there are none). */
  create(request: CollectionCreateRequest): Observable<Collection> {
    return this.http.post<Collection>('/api/collections', request);
  }

  /** Edits the name, description or parents. */
  update(id: string, request: CollectionUpdateRequest): Observable<Collection> {
    return this.http.patch<Collection>(`/api/collections/${id}`, request);
  }

  /** Deletes the collection only; entries and sub-collections stay. */
  remove(id: string): Observable<void> {
    return this.http.delete<void>(`/api/collections/${id}`);
  }

  /** Puts `childId` into the collection (a silent 204 when it already is). */
  addChild(id: string, childId: string): Observable<void> {
    return this.http.put<void>(`/api/collections/${id}/children/${childId}`, null);
  }

  /** Takes `childId` out of the collection; a collection left empty is deleted by the server. */
  removeChild(id: string, childId: string): Observable<void> {
    return this.http.delete<void>(`/api/collections/${id}/children/${childId}`);
  }

  /** Puts an entry into the collection. */
  addEntry(id: string, entryId: string): Observable<void> {
    return this.http.put<void>(`/api/collections/${id}/entries/${entryId}`, null);
  }

  /** Takes an entry out of the collection; a collection left empty is deleted by the server. */
  removeEntry(id: string, entryId: string): Observable<void> {
    return this.http.delete<void>(`/api/collections/${id}/entries/${entryId}`);
  }

  /** Puts 1 to 200 entries into the collection at once. */
  addEntries(id: string, entryIds: string[]): Observable<void> {
    return this.http.post<void>(`/api/collections/${id}/entries`, { entryIds });
  }
}
