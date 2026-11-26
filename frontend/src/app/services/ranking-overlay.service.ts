import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, Injector, inject } from '@angular/core';
import type { MatDialogRef } from '@angular/material/dialog';
import { Observable, Subject, Subscription, firstValueFrom, map, of, switchMap } from 'rxjs';
import type { RankingOverlayComponent } from '../components/ranking-overlay/ranking-overlay.component';
import { RankingRound, RankingStatus, RoundPlace } from '../models/ranking.model';
import { failureMessage } from '../utils/api-error';
import { RankingService } from './ranking.service';

/** "Rank entries" suggests a break after every this many rounds (ranking-spec 14.3, `BREAK_EVERY`). */
export const BREAK_EVERY = 8;

/** The login asks for up to this many rounds while the list is in build-up (ranking-spec 14.1, `LOGIN_ROUNDS`). */
export const LOGIN_ROUNDS = 3;

/** An entry that became eligible gets up to this many rounds when every other entry is settled (spec 14.2). */
export const NEW_ENTRY_ROUNDS = 6;

/**
 * How many rounds an entry that just became eligible gets (ranking-spec 14.2), from the status read **before** the
 * change that made it eligible, so it describes the other entries: up to 6 when they are all settled (maintenance: at
 * least 5 eligible entries and none below 6 rounds), else 1 (build-up, or fewer than 5 others, or the status could not
 * be read).
 */
export function newEntryRounds(before: RankingStatus | null): number {
  return before?.canRank && !before.needsRounds ? NEW_ENTRY_ROUNDS : 1;
}

/** Shown when a submit was refused (the plain 400): a new round replaces it; why is never said. */
export const NEW_ROUND_NOTICE = "That round couldn't be saved. Here is a new one.";

/** How a caller wants its rounds (plan.md → Feature 14 "Where rounds are asked for"). */
export interface RankingOverlayOptions {
  /** An entry every round includes (the entry that just became eligible). */
  include?: string | null;
  /**
   * At most this many rounds, with "Later" ("1 of 3" when more than one). Without it, one round after another until
   * the person leaves ("Rank entries": "Rounds this session: n" and the break reminder every 8 rounds).
   */
  rounds?: number;
  /** Before every round, the first included, ask the status and stop once nothing needs rounds (the login rounds). */
  whileNeedsRounds?: boolean;
}

/**
 * Opens the ranking overlay (step 23.7) and runs its rounds: picks a round, sends what the person submits, picks the
 * next one, and so on until the caller's rounds are done, nothing is left to pick (204), the status says no more
 * rounds are needed, or the person leaves (Later, Stop, close, Escape: the round on screen is never sent). No overlay
 * opens when the first round can't be had (fewer than 5 eligible entries, nothing needed, or a failed request).
 *
 * `open` resolves with the number of rounds stored once the overlay is closed, so the caller can refresh what shows
 * scores. One overlay at a time: a second `open` while one is open resolves with 0 at once. The dialog and the
 * component are loaded on first use, so a caller in the shell doesn't put the dialog, the CDK overlay or drag and
 * drop into the initial bundle (architecture.md → "Library page and top bar", review R97).
 */
@Injectable({ providedIn: 'root' })
export class RankingOverlayService {
  private readonly ranking = inject(RankingService);
  private readonly injector = inject(Injector);
  private running = false;
  private readonly closedSubject = new Subject<number>();

  /**
   * Emits the number of rounds stored every time an overlay closed (also 0), so every page that shows scores can load
   * them again, whoever opened it (spec 16.3). Nothing is emitted when no overlay opened.
   */
  readonly closed: Observable<number> = this.closedSubject.asObservable();

  /** The login rounds (spec 14.1): up to 3, the status checked before each, with "Later". */
  openAfterLogin(): Promise<number> {
    return this.open({ rounds: LOGIN_ROUNDS, whileNeedsRounds: true });
  }

  /**
   * The rounds for an entry that just became eligible (spec 14.2): every round includes it; `before` is the status read
   * before the change (see `newEntryRounds`).
   */
  openForNewEntry(entryId: string, before: RankingStatus | null): Promise<number> {
    return this.open({ include: entryId, rounds: newEntryRounds(before) });
  }

  async open(options: RankingOverlayOptions = {}): Promise<number> {
    if (this.running) return 0;
    this.running = true;
    try {
      const first = await firstValueFrom(this.nextRound(options)).catch(() => null);
      if (!first) return 0;
      const [{ MatDialog }, { RankingOverlayComponent }] = await Promise.all([
        import('@angular/material/dialog'),
        import('../components/ranking-overlay/ranking-overlay.component'),
      ]);
      const ref = this.injector.get(MatDialog).open(RankingOverlayComponent, {
        width: '820px',
        maxWidth: 'calc(100vw - 32px)',
        panelClass: 'ranking-dialog',
        disableClose: true, // Escape closes (the component), a click beside the dialog doesn't lose the order
        autoFocus: false, // the component focuses the first entry
        restoreFocus: true,
      });
      const stored = await this.run(ref, options, first);
      this.running = false; // a page that reacts to `closed` may open the next one
      this.closedSubject.next(stored);
      return stored;
    } finally {
      this.running = false;
    }
  }

  /** The next round, after the status check of the login rounds; `null` when there is none to rank. */
  private nextRound(options: RankingOverlayOptions): Observable<RankingRound | null> {
    const wanted = options.whileNeedsRounds
      ? this.ranking.status().pipe(map((s) => s.needsRounds))
      : of(true);
    return wanted.pipe(switchMap((ok) => (ok ? this.ranking.round(options.include) : of(null))));
  }

  private run(
    ref: MatDialogRef<RankingOverlayComponent>,
    options: RankingOverlayOptions,
    first: RankingRound,
  ): Promise<number> {
    const limit = options.rounds;
    let stored = 0;
    let round = first;
    let closed = false;
    /** Picking the next round: cancelled when the overlay closes. */
    let loading: Subscription | null = null;
    /** A submit on its way: never cancelled, the overlay's promise waits for it (its round may count). */
    let sending: Promise<void> | null = null;
    const set = (name: string, value: unknown) => {
      if (!closed) ref.componentRef?.setInput(name, value);
    };
    const progress = () =>
      limit === undefined
        ? `Rounds this session: ${stored}`
        : limit > 1
          ? `${Math.min(stored + 1, limit)} of ${limit}`
          : null;

    const show = (next: RankingRound, notice: string | null) => {
      round = next;
      set('round', next);
      set('notice', notice);
      set('error', null);
      set('pause', false);
      set('busy', false);
      set('progress', progress());
    };
    const loadNext = (notice: string | null = null) => {
      if (closed) return;
      if (limit !== undefined && stored >= limit) {
        ref.close();
        return;
      }
      set('busy', true);
      set('pause', false);
      loading?.unsubscribe();
      loading = this.nextRound(options).subscribe({
        next: (next) => (next ? show(next, notice) : ref.close()),
        error: (err: unknown) => {
          set('round', null);
          set('notice', null);
          set('busy', false);
          set('error', failureMessage(err, 'Could not pick the next round.'));
        },
      });
    };
    const submit = (places: RoundPlace[]) => {
      if (sending) return;
      set('busy', true);
      set('error', null);
      sending = new Promise<void>((done) =>
        this.ranking.submit(round.token, places).subscribe({
          next: () => {
            sending = null;
            done();
            stored++;
            if (limit === undefined && stored % BREAK_EVERY === 0) {
              set('progress', progress());
              set('busy', false);
              set('pause', true);
            } else {
              loadNext();
            }
          },
          error: (err: unknown) => {
            sending = null;
            done();
            if (err instanceof HttpErrorResponse && err.status === 400) {
              loadNext(NEW_ROUND_NOTICE);
            } else {
              set('busy', false);
              set('error', failureMessage(err, 'Could not save the round.'));
            }
          },
        }),
      );
    };

    set('later', limit !== undefined);
    show(first, null);
    const component = ref.componentInstance;
    const outputs = [
      component.submitted.subscribe(submit),
      component.continued.subscribe(() => loadNext()),
      component.retry.subscribe(() => loadNext()),
    ];
    return new Promise((resolve) => {
      ref.afterClosed().subscribe(async () => {
        closed = true;
        loading?.unsubscribe();
        outputs.forEach((o) => o.unsubscribe());
        await sending;
        resolve(stored);
      });
    });
  }
}
