import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Person, PersonEntries } from '../models/cast.model';
import { Entry } from '../models/entry.model';

/**
 * Actors (step 13): the picture by URL (one picture per actor, shown everywhere the app shows that actor) and the
 * person page.
 */
@Injectable({ providedIn: 'root' })
export class PersonService {
  private readonly http = inject(HttpClient);

  setPicture(personId: string, pictureUrl: string): Observable<Person> {
    return this.http.put<Person>(`${person(personId)}/picture`, { pictureUrl });
  }

  removePicture(personId: string): Observable<void> {
    return this.http.delete<void>(`${person(personId)}/picture`);
  }

  /** Actor suggestions (decision D2): the actors the session can see whose name contains `q`, by name. */
  search(q: string, limit = 20): Observable<Person[]> {
    return this.http.get<Person[]>('/api/people', { params: { q, limit } });
  }

  /** The person page (decision D1): the actor and the entries the session can see with its roles there. */
  entries(personId: string): Observable<PersonEntries<Entry>> {
    return this.http.get<PersonEntries<Entry>>(`${person(personId)}/entries`);
  }
}

function person(id: string): string {
  return `/api/people/${encodeURIComponent(id)}`;
}
