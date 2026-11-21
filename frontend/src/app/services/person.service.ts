import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Person } from '../models/cast.model';

/** Actors (step 13): the picture by URL. One picture per actor, shown everywhere the app shows that actor. */
@Injectable({ providedIn: 'root' })
export class PersonService {
  private readonly http = inject(HttpClient);

  setPicture(personId: string, pictureUrl: string): Observable<Person> {
    return this.http.put<Person>(`${person(personId)}/picture`, { pictureUrl });
  }

  removePicture(personId: string): Observable<void> {
    return this.http.delete<void>(`${person(personId)}/picture`);
  }
}

function person(id: string): string {
  return `/api/people/${encodeURIComponent(id)}`;
}
