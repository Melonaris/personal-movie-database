import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';

/** Tags, genres and (step 15) composers: suggestions for autocomplete. */
@Injectable({ providedIn: 'root' })
export class LabelService {
  private readonly http = inject(HttpClient);

  /** Suggestions: only labels the session may see, used by entries it may see. */
  search(kind: LabelKind, q: string): Observable<Label[]> {
    return this.http.get<Label[]>(url(kind), { params: { q, limit: 20 } });
  }
}

function url(kind: LabelKind): string {
  return kind === 'tag' ? '/api/tags' : kind === 'genre' ? '/api/genres' : '/api/composers';
}
