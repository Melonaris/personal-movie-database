import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { TagListItem, TagsRequest } from '../models/tag.model';

/** The Tags page (docs/drafts/tags-page.md): the only HttpClient user of `GET /api/tags/browse`. */
@Injectable({ providedIn: 'root' })
export class TagService {
  private readonly http = inject(HttpClient);

  /** Every tag the session can see that a live entry it can see carries, with its entry count (a plain list). */
  browse(request: TagsRequest): Observable<TagListItem[]> {
    const params: Record<string, string> = {};
    if (request.q) params['q'] = request.q;
    if (request.sort && request.sort !== 'name') params['sort'] = request.sort;
    return this.http.get<TagListItem[]>('/api/tags/browse', { params });
  }
}
