import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PeopleRequest, Person, PersonEntries, PersonListItem, PictureTask } from '../models/cast.model';
import { Entry, Page } from '../models/entry.model';

/**
 * Actors (step 13): the picture by URL (one picture per actor, shown everywhere the app shows that actor) and the
 * person page; the Actors page (step 22); the actor picture tasks and their unknown mark (step 25).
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

  /** "Leave empty" (step 25): marks the actor's picture as deliberately unknown; the actor is no task any more. */
  markPictureUnknown(personId: string): Observable<void> {
    return this.http.put<void>(`${person(personId)}/picture-unknown`, null);
  }

  /** Clears the mark: the actor needs a picture again (a task while it has none). */
  clearPictureUnknown(personId: string): Observable<void> {
    return this.http.delete<void>(`${person(personId)}/picture-unknown`);
  }

  /**
   * One page of the actor picture tasks (step 25): the actors the session can see without a picture and without the
   * mark, by name; `total` is the Tasks badge's actor count (`size` 1 reads it).
   */
  pictureTasks(page: number, size: number): Observable<Page<PictureTask>> {
    return this.http.get<Page<PictureTask>>('/api/people/picture-tasks', { params: { page, size } });
  }

  /** Actor suggestions (decision D2): the actors the session can see whose name contains `q`, by name. */
  search(q: string, limit = 20): Observable<Person[]> {
    return this.http.get<Person[]>('/api/people', { params: { q, limit } });
  }

  /** The person page (decision D1): the actor and the entries the session can see with its roles there. */
  entries(personId: string): Observable<PersonEntries<Entry>> {
    return this.http.get<PersonEntries<Entry>>(`${person(personId)}/entries`);
  }

  /**
   * The Actors page (step 22): one page of the actors the session can see with their entry count and newest entry.
   * `extra` are further query parameters the page's list options add (none in this build's shared code).
   */
  browse(request: PeopleRequest, extra: Readonly<Record<string, string>> = {}): Observable<Page<PersonListItem>> {
    const params: Record<string, string | number | boolean> = { ...extra, page: request.page, size: request.size };
    if (request.q) params['q'] = request.q;
    if (request.sort && request.sort !== 'name') params['sort'] = request.sort;
    if (request.noPicture) params['noPicture'] = true;
    return this.http.get<Page<PersonListItem>>('/api/people/browse', { params });
  }
}

function person(id: string): string {
  return `/api/people/${encodeURIComponent(id)}`;
}
