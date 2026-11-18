import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, Page } from '../models/entry.model';
import { SearchRequest } from '../models/search.model';

/** The dynamic search: POST /api/entries/search with a filter tree, sort and page. */
@Injectable({ providedIn: 'root' })
export class SearchService {
  private readonly http = inject(HttpClient);

  /** One page of matching entries, in the same shape as the list. A 400 carries `{errors: {position: message}}`. */
  search(request: SearchRequest): Observable<Page<Entry>> {
    return this.http.post<Page<Entry>>('/api/entries/search', request);
  }
}
