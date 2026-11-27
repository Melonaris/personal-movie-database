import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';

/** Tags, genres, (step 21) studios and networks, (step 15) composers and (step 20) directors and creators: suggestions. */
@Injectable({ providedIn: 'root' })
export class LabelService {
  private readonly http = inject(HttpClient);

  /**
   * Suggestions: only labels the session may see, used by entries it may see; names containing `q`, by name, at most
   * `limit` (the backend allows up to 500: the tag adder's whole list, step 26).
   */
  search(kind: LabelKind, q: string, limit = 20): Observable<Label[]> {
    return this.http.get<Label[]>(url(kind), { params: { q, limit } });
  }
}

function url(kind: LabelKind): string {
  switch (kind) {
    case 'tag':
      return '/api/tags';
    case 'genre':
      return '/api/genres';
    case 'studio':
      return '/api/studios';
    case 'network':
      return '/api/networks';
    case 'composer':
      return '/api/composers';
    case 'filmmaker':
      return '/api/filmmakers';
  }
}
