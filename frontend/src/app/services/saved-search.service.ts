import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SavedSearch, SavedSearchRequest } from '../models/search.model';

/** Saved searches: a name plus the filter and sort of the search. The list only has the session's own. */
@Injectable({ providedIn: 'root' })
export class SavedSearchService {
  private readonly http = inject(HttpClient);

  list(): Observable<SavedSearch[]> {
    return this.http.get<SavedSearch[]>('/api/saved-searches');
  }

  /** A 400 carries `{errors: {position: message}}`, keyed like the search's. */
  create(request: SavedSearchRequest): Observable<SavedSearch> {
    return this.http.post<SavedSearch>('/api/saved-searches', request);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/saved-searches/${encodeURIComponent(id)}`);
  }
}
