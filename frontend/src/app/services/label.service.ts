import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';

/** Tags and genres: suggestions for autocomplete and, in full mode, their hidden flag. */
@Injectable({ providedIn: 'root' })
export class LabelService {
  private readonly http = inject(HttpClient);

  /** Suggestions; in normal mode only visible labels used by visible entries. */
  search(kind: LabelKind, q: string): Observable<Label[]> {
    return this.http.get<Label[]>(url(kind), { params: { q, limit: 20 } });
  }

  /** Full mode only: hides or shows a tag or genre label. */
  setHidden(kind: LabelKind, id: string, hidden: boolean): Observable<Label> {
    return this.http.patch<Label>(`${url(kind)}/${encodeURIComponent(id)}`, { hidden });
  }
}

function url(kind: LabelKind): string {
  return kind === 'tag' ? '/api/tags' : '/api/genres';
}
