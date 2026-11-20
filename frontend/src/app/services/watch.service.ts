import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ContinueWatchingItem,
  EndWatchthroughRequest,
  StartWatchthroughRequest,
  WatchEvent,
  WatchEventRequest,
  Watchthrough,
  WatchthroughProgressRequest,
  Watchthroughs,
} from '../models/watch.model';
import { localDate } from '../utils/dates';

/**
 * Watch tracking: the watch log of a movie, the watchthroughs of a series and "Continue watching". Logging a viewing or
 * starting a watchthrough also changes the entry (status, last watched), so callers reload the entry afterwards.
 */
@Injectable({ providedIn: 'root' })
export class WatchService {
  private readonly http = inject(HttpClient);

  events(entryId: string): Observable<WatchEvent[]> {
    return this.http.get<WatchEvent[]>(`${entry(entryId)}/watch-events`);
  }

  logEvent(entryId: string, body: WatchEventRequest = {}): Observable<WatchEvent> {
    return this.http.post<WatchEvent>(`${entry(entryId)}/watch-events`, body);
  }

  updateEvent(entryId: string, eventId: string, body: WatchEventRequest): Observable<WatchEvent> {
    return this.http.put<WatchEvent>(`${entry(entryId)}/watch-events/${encodeURIComponent(eventId)}`, body);
  }

  deleteEvent(entryId: string, eventId: string): Observable<void> {
    return this.http.delete<void>(`${entry(entryId)}/watch-events/${encodeURIComponent(eventId)}`);
  }

  watchthroughs(entryId: string): Observable<Watchthroughs> {
    return this.http.get<Watchthroughs>(`${entry(entryId)}/watchthroughs`);
  }

  start(entryId: string, body: StartWatchthroughRequest = {}): Observable<Watchthrough> {
    return this.http.post<Watchthrough>(`${entry(entryId)}/watchthroughs`, body);
  }

  setProgress(entryId: string, id: string, body: WatchthroughProgressRequest): Observable<Watchthrough> {
    return this.http.put<Watchthrough>(`${entry(entryId)}/watchthroughs/${encodeURIComponent(id)}/progress`, body);
  }

  /** Finishes a watchthrough today, the user's local day (the backend's own default is the server's day). */
  finish(entryId: string, id: string): Observable<Watchthrough> {
    const body: EndWatchthroughRequest = { finishedOn: localDate() };
    return this.http.post<Watchthrough>(`${entry(entryId)}/watchthroughs/${encodeURIComponent(id)}/finish`, body);
  }

  /** Abandons a watchthrough today, the user's local day. */
  abandon(entryId: string, id: string): Observable<Watchthrough> {
    const body: EndWatchthroughRequest = { finishedOn: localDate() };
    return this.http.post<Watchthrough>(`${entry(entryId)}/watchthroughs/${encodeURIComponent(id)}/abandon`, body);
  }

  deleteWatchthrough(entryId: string, id: string): Observable<void> {
    return this.http.delete<void>(`${entry(entryId)}/watchthroughs/${encodeURIComponent(id)}`);
  }

  /** Series with a watchthrough in progress, most recently started first. */
  continueWatching(): Observable<ContinueWatchingItem[]> {
    return this.http.get<ContinueWatchingItem[]>('/api/continue-watching');
  }
}

function entry(id: string): string {
  return `/api/entries/${encodeURIComponent(id)}`;
}
