import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { GenreListItem, GenresRequest } from '../models/genre.model';

/** The Genres page (docs/drafts/genres-page.md): the only HttpClient user of `GET /api/genres/browse`. */
@Injectable({ providedIn: 'root' })
export class GenreService {
  private readonly http = inject(HttpClient);

  /** Every genre the session can see that a live entry it can see carries, with its entry count (a plain list). */
  browse(request: GenresRequest): Observable<GenreListItem[]> {
    const params: Record<string, string> = {};
    if (request.q) params['q'] = request.q;
    if (request.sort && request.sort !== 'name') params['sort'] = request.sort;
    return this.http.get<GenreListItem[]>('/api/genres/browse', { params });
  }
}
