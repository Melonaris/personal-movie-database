import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CastRole, CastRoleChange, NewRoleRequest } from '../models/cast.model';

/**
 * An entry's cast (step 13): its roles in billing order, edits and removals, and adding an actor by hand (decision
 * D4). Roles are picked from TMDB with `EntryRequest.addCast` in the normal entry create or update.
 */
@Injectable({ providedIn: 'root' })
export class CastService {
  private readonly http = inject(HttpClient);

  list(entryId: string): Observable<CastRole[]> {
    return this.http.get<CastRole[]>(cast(entryId));
  }

  update(entryId: string, roleId: string, change: CastRoleChange): Observable<CastRole> {
    return this.http.patch<CastRole>(`${cast(entryId)}/${encodeURIComponent(roleId)}`, change);
  }

  remove(entryId: string, roleId: string): Observable<void> {
    return this.http.delete<void>(`${cast(entryId)}/${encodeURIComponent(roleId)}`);
  }

  add(entryId: string, request: NewRoleRequest): Observable<CastRole> {
    return this.http.post<CastRole>(cast(entryId), request);
  }
}

function cast(entryId: string): string {
  return `/api/entries/${encodeURIComponent(entryId)}/cast`;
}
