import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/**
 * Full build only (review R113): saves a studio's or network's options, `PATCH /api/studios/{id}` or
 * `PATCH /api/networks/{id}` with `{hidden}` (endpoints only full sessions have).
 */
@Injectable({ providedIn: 'root' })
export class LabelOptionsService {
  private readonly http = inject(HttpClient);

  save(kind: 'studio' | 'network', labelId: string, change: object): Observable<unknown> {
    const path = kind === 'studio' ? '/api/studios' : '/api/networks';
    return this.http.patch(`${path}/${encodeURIComponent(labelId)}`, change);
  }
}
