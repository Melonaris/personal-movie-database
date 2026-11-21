import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/**
 * Full build only (step 13): saves an actor's options, `PATCH /api/people/{id}` with `{hidden}` (an endpoint only full
 * sessions have). The one `.full` service, so the architecture check allows `HttpClient` in `services/*.service.full.ts`.
 */
@Injectable({ providedIn: 'root' })
export class PersonOptionsService {
  private readonly http = inject(HttpClient);

  save(personId: string, change: object): Observable<unknown> {
    return this.http.patch(`/api/people/${encodeURIComponent(personId)}`, change);
  }
}
