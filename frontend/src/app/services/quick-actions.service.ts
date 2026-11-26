import { Injectable, inject } from '@angular/core';
import { Observable, catchError, defaultIfEmpty, map, of, switchMap, throwError } from 'rxjs';
import { Entry } from '../models/entry.model';
import { Watchthrough } from '../models/watch.model';
import { localDate } from '../utils/dates';
import { Position, RunningSeries, positionText } from '../utils/quick-actions';
import { EntryService } from './entry.service';
import { WatchService } from './watch.service';

/** What an action did: the message to show, and how to take it back (absent when it can't be). */
export interface QuickResult {
  message: string;
  undo?: () => Observable<unknown>;
}

/** A series being watched as the menu needs it: its running watchthrough and where it stands. */
export interface RunningWatch extends RunningSeries {
  watchthrough: Watchthrough;
}

/**
 * The library's quick actions (plan.md → Feature 15): each one is a few calls of the existing watch endpoints, with
 * the message that follows and the calls that undo it (`WatchService` and `EntryService`; no HTTP of its own).
 * Callers reload the library afterwards.
 */
@Injectable({ providedIn: 'root' })
export class QuickActionsService {
  private readonly watch = inject(WatchService);
  private readonly entries = inject(EntryService);

  /** The running watchthrough of a series and its seasons, for the menu (null when it has none after all). */
  running(entryId: string): Observable<RunningWatch | null> {
    return this.watch.watchthroughs(entryId).pipe(
      map(({ items, seasons }) => {
        const watchthrough = items.find((w) => w.status === 'IN_PROGRESS');
        return watchthrough ? { watchthrough, seasons, at: positionOf(watchthrough) } : null;
      }),
    );
  }

  /** A movie: a viewing for today ("Mark as watched" and "Add a viewing"). */
  logViewing(entry: Entry): Observable<QuickResult> {
    return this.watch.logEvent(entry.id, { watchedOn: localDate() }).pipe(
      map((event) => ({
        message: `Viewing of ${entry.title} added for today.`,
        undo: () => this.watch.deleteEvent(entry.id, event.id).pipe(switchMap(() => this.restoreStatus(entry))),
      })),
    );
  }

  /** A series on the watchlist: starts a watchthrough and finishes it. */
  startAndFinish(entry: Entry): Observable<QuickResult> {
    return this.watch.start(entry.id, { startedOn: localDate() }).pipe(
      switchMap((started) => {
        const undo = () => this.watch.deleteWatchthrough(entry.id, started.id).pipe(switchMap(() => this.restoreStatus(entry)));
        return this.watch.finish(entry.id, started.id).pipe(
          map(() => ({ message: `Started and finished a watchthrough of ${entry.title}.`, undo })),
          // the first call worked and the second did not: leave nothing half done
          catchError((err: unknown) => undo().pipe(
              defaultIfEmpty(null),
              catchError(() => of(null)),
              switchMap(() => throwError(() => err)),
            )),
        );
      }),
    );
  }

  /** A watched series: a new watchthrough at S1 E1. */
  startWatching(entry: Entry): Observable<QuickResult> {
    return this.watch.start(entry.id, { startedOn: localDate(), currentSeason: 1, currentEpisode: 1 }).pipe(
      map((started) => ({
        message: `New watchthrough of ${entry.title} started at S1 E1.`,
        undo: () => this.watch.deleteWatchthrough(entry.id, started.id),
      })),
    );
  }

  /**
   * A series being watched: finishes its running watchthrough. There is no way to reopen a finished one, so Undo
   * deletes it and starts a new one with the same start day and position.
   */
  finish(entry: Entry, running: Watchthrough): Observable<QuickResult> {
    return this.watch.finish(entry.id, running.id).pipe(
      map(() => ({
        message: `Watchthrough of ${entry.title} finished.`,
        undo: () =>
          this.watch.deleteWatchthrough(entry.id, running.id).pipe(
            switchMap(() =>
              this.watch.start(entry.id, {
                ...(running.startedOn ? { startedOn: running.startedOn } : {}),
                ...(running.currentSeason !== undefined && running.currentEpisode !== undefined
                  ? { currentSeason: running.currentSeason, currentEpisode: running.currentEpisode }
                  : {}),
              }),
            ),
          ),
      })),
    );
  }

  /** Next episode, Next season and Update progress: the progress moves to `to`; Undo moves it back. */
  moveTo(entry: Entry, running: RunningWatch, to: Position, how: 'episode' | 'season' | 'set'): Observable<QuickResult> {
    const from = running.at;
    const back = () =>
      this.watch.setProgress(entry.id, running.watchthrough.id, {
        currentSeason: from?.season ?? null,
        currentEpisode: from?.episode ?? null,
      });
    return this.watch
      .setProgress(entry.id, running.watchthrough.id, { currentSeason: to.season, currentEpisode: to.episode })
      .pipe(map(() => ({ message: moveMessage(entry.title, from, to, how), undo: back })));
  }

  /** Puts a watchlist entry back on the watchlist after its action is undone (the action moved it to Watched). */
  private restoreStatus(entry: Entry): Observable<unknown> {
    return entry.status === 'WANT_TO_WATCH'
      ? this.entries.update(entry.id, { status: 'WANT_TO_WATCH' })
      : of(null);
  }
}

function positionOf(w: Watchthrough): Position | null {
  return w.currentSeason !== undefined && w.currentEpisode !== undefined
    ? { season: w.currentSeason, episode: w.currentEpisode }
    : null;
}

function moveMessage(title: string, from: Position | null, to: Position, how: 'episode' | 'season' | 'set'): string {
  if (how === 'episode') return `${title} moved to ${positionText(to)}`;
  if (how === 'season') {
    return from
      ? `${title} jumped from ${positionText(from)} to ${positionText(to)}. Episodes in between are skipped.`
      : `${title} moved to ${positionText(to)}`;
  }
  return `Progress of ${title} set to ${positionText(to)}`;
}
