import { Injectable } from '@angular/core';
import { Observable, of } from 'rxjs';

/**
 * Saves what `components/person-options` emits (step 13). The normal build has no actor options, so there is nothing
 * to save; the full build replaces this stand-in by `person-options.service.full.ts` (docs/architecture.md → "Normal
 * and full build").
 */
@Injectable({ providedIn: 'root' })
export class PersonOptionsService {
  save(_personId: string, _change: object): Observable<unknown> {
    return of(null);
  }
}
