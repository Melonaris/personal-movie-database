import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/**
 * Full build only (review R113): saves a studio's, network's or genre's options, `PATCH /api/studios/{id}`,
 * `PATCH /api/networks/{id}` or `PATCH /api/genres/{id}` with `{hidden}` (endpoints only full sessions have).
 */
@Injectable({ providedIn: 'root' })
export class LabelOptionsService {
  private readonly http = inject(HttpClient);

  save(kind: 'studio' | 'network' | 'genre', labelId: string, change: object): Observable<unknown> {
    const path = kind === 'studio' ? '/api/studios' : kind === 'network' ? '/api/networks' : '/api/genres';
    return this.http.patch(`${path}/${encodeURIComponent(labelId)}`, change);
  }
}
