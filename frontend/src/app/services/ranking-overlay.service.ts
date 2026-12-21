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

/** The day's first visit asks for up to this many rounds while the list is in build-up (ranking-spec 14.1, `DAILY_ROUNDS`). */
export const DAILY_ROUNDS = 3;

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
  /** Before every round, the first included, ask the status and stop once nothing needs rounds (the daily rounds). */
  whileNeedsRounds?: boolean;
  /**
   * Several entries that just became eligible (step 28.10, the add dialog's Several entries and collection mode): each
   * in turn gets `roundsEach` rounds, every round including its entry, counted "1 of n" over all of them; "Later" ends
   * the whole run. An entry for which no round can be had is passed over. Replaces `include` and `rounds`.
   */
  entries?: { ids: readonly string[]; roundsEach: number };
}

/** Where a run over several new entries stands: the entry whose rounds run, and its rounds so far. */
class EntryRun {
  private index = 0;
  private done = 0;

  constructor(
    private readonly ids: readonly string[],
    private readonly each: number,
  ) {}

  /** The entry the next round includes. */
  get current(): string | null {
    return this.ids[this.index] ?? null;
  }

  get finished(): boolean {
    return this.index >= this.ids.length;
  }

  /** Every round the run can ask for. */
  get total(): number {
    return this.ids.length * this.each;
  }

  /** The rounds behind it (stored, or passed over with their entry). */
  get position(): number {
    return this.index * this.each + this.done;
  }

  /** A round of the current entry was stored. */
  stored(): void {
    this.done++;
    if (this.done >= this.each) this.skip();
  }

  /** On to the next entry. */
  skip(): void {
    this.index++;
    this.done = 0;
  }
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

  /** The daily rounds (spec 14.1): up to 3, the status checked before each, with "Later". */
  openDaily(): Promise<number> {
    return this.open({ rounds: DAILY_ROUNDS, whileNeedsRounds: true });
  }

  /**
   * The rounds for an entry that just became eligible (spec 14.2): every round includes it; `before` is the status read
   * before the change (see `newEntryRounds`).
   */
  openForNewEntry(entryId: string, before: RankingStatus | null): Promise<number> {
    return this.open({ include: entryId, rounds: newEntryRounds(before) });
  }

  /**
   * The deferred rounds of the add dialog's Several entries and collection mode (step 28.10, plan.md → Feature 20 "Ranking
   * prompt deferred"): one overlay runs each entry's rounds in turn (1 each, or up to 6 each in maintenance, by the one
   * status read `before` the dialog's first create), counted over all of them; "Later" ends the whole run. One entry
   * is the same as `openForNewEntry`; none opens nothing.
   */
  openForNewEntries(entryIds: readonly string[], before: RankingStatus | null): Promise<number> {
    if (entryIds.length === 0) return Promise.resolve(0);
    if (entryIds.length === 1) return this.openForNewEntry(entryIds[0], before);
    return this.open({ entries: { ids: entryIds, roundsEach: newEntryRounds(before) } });
  }

  async open(options: RankingOverlayOptions = {}): Promise<number> {
    if (this.running) return 0;
    this.running = true;
    const run = options.entries ? new EntryRun(options.entries.ids, options.entries.roundsEach) : null;
    try {
      const first = await firstValueFrom(this.nextRound(options, run)).catch(() => null);
      if (!first) return 0;
      const [{ MatDialog }, { RankingOverlayComponent }] = await Promise.all([
        import('@angular/material/dialog'),
        import('../components/ranking-overlay/ranking-overlay.component'),
      ]);
      const ref = this.injector.get(MatDialog).open(RankingOverlayComponent, {
        width: '820px',
        maxWidth: 'calc(100vw - 32px)',
        panelClass: 'ranking-dialog',
        disableClose: true, // the component closes it: Escape and a click beside it ask first when the order would be lost
        autoFocus: false, // the component focuses the first entry
        restoreFocus: true,
      });
      const stored = await this.run(ref, options, run, first);
      this.running = false; // a page that reacts to `closed` may open the next one
      this.closedSubject.next(stored);
      return stored;
    } finally {
      this.running = false;
    }
  }

  /**
   * The next round, after the status check of the daily rounds; `null` when there is none to rank. A run over several
   * entries asks for the current entry's round and passes over an entry that gets none.
   */
  private nextRound(options: RankingOverlayOptions, run: EntryRun | null): Observable<RankingRound | null> {
    if (run) {
      const include = run.current;
      if (include === null) return of(null);
      return this.ranking.round(include).pipe(
        switchMap((round) => {
          if (round) return of(round);
          run.skip();
          return this.nextRound(options, run);
        }),
      );
    }
    const wanted = options.whileNeedsRounds
      ? this.ranking.status().pipe(map((s) => s.needsRounds))
      : of(true);
    return wanted.pipe(switchMap((ok) => (ok ? this.ranking.round(options.include) : of(null))));
  }

  private run(
    ref: MatDialogRef<RankingOverlayComponent>,
    options: RankingOverlayOptions,
    entryRun: EntryRun | null,
    first: RankingRound,
  ): Promise<number> {
    const limit = entryRun ? entryRun.total : options.rounds;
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
          ? `${Math.min((entryRun ? entryRun.position : stored) + 1, limit)} of ${limit}`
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
      if (entryRun ? entryRun.finished : limit !== undefined && stored >= limit) {
        ref.close();
        return;
      }
      set('busy', true);
      set('pause', false);
      loading?.unsubscribe();
      loading = this.nextRound(options, entryRun).subscribe({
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
            entryRun?.stored();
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
