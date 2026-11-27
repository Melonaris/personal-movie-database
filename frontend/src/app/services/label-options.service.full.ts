import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/**
 * Full build only (review R113): saves a studio's, network's or genre's options, `PATCH /api/studios/{id}`,
 * `PATCH /api/networks/{id}` `PATCH /api/genres/{id}` or `PATCH /api/tags/{id}` with `{hidden}` (endpoints only full sessions have).
 */
@Injectable({ providedIn: 'root' })
export class LabelOptionsService {
  private readonly http = inject(HttpClient);

  save(kind: 'studio' | 'network' | 'genre' | 'tag', labelId: string, change: object): Observable<unknown> {
    const path = { studio: '/api/studios', network: '/api/networks', genre: '/api/genres', tag: '/api/tags' }[kind];
    return this.http.patch(`${path}/${encodeURIComponent(labelId)}`, change);
  }

  /** `DELETE /api/tags/{id}`: deletes the tag and removes it from every entry (full sessions only). */
  remove(_kind: 'tag', labelId: string): Observable<unknown> {
    return this.http.delete(`/api/tags/${encodeURIComponent(labelId)}`);
  }
}
