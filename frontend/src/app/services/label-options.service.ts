import { Injectable } from '@angular/core';
import { Observable, of } from 'rxjs';

/**
 * Saves what `components/label-options` emits for a studio or network (review R113), and what the Genres page's menu
 * emits for a genre. The normal build has no label options, so there is nothing to save; the full build replaces this
 * stand-in by `label-options.service.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Injectable({ providedIn: 'root' })
export class LabelOptionsService {
  save(_kind: 'studio' | 'network' | 'genre' | 'tag', _labelId: string, _change: object): Observable<unknown> {
    return of(null);
  }

  /** Deletes a tag everywhere (full build only; nothing in the normal build). */
  remove(_kind: 'tag', _labelId: string): Observable<unknown> {
    return of(null);
  }
}
