import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { RankingRound, RoundPlace } from '../models/ranking.model';
import {
  BREAK_EVERY,
  NEW_ROUND_NOTICE,
  RankingOverlayOptions,
  RankingOverlayService,
  newEntryRounds,
} from './ranking-overlay.service';

/** A stand-in for the opened dialog: the component's outputs, its inputs as set, and closing. */
class FakeRef {
  readonly componentInstance = {
    submitted: new Subject<RoundPlace[]>(),
    continued: new Subject<void>(),
    retry: new Subject<void>(),
  };
  readonly inputs: Record<string, unknown> = {};
  readonly componentRef = {
    setInput: (name: string, value: unknown) => (this.inputs[name] = value),
  };
  private readonly closed = new Subject<void>();
  afterClosed = () => this.closed;
  close = vi.fn(() => {
    this.closed.next();
    this.closed.complete();
  });
}

const round = (token: string): RankingRound => ({
  token,
  entries: ['a', 'b', 'c', 'd', 'e'].map((id) => ({ id, type: 'MOVIE', title: id.toUpperCase() })),
});
const PLACES: RoundPlace[] = ['a', 'b', 'c', 'd', 'e'].map((entry, i) => ({ entry, place: i + 1 }));

describe('RankingOverlayService', () => {
  let service: RankingOverlayService;
  let http: HttpTestingController;
  let ref: FakeRef;
  const open = vi.fn();

  beforeEach(() => {
    open.mockReset();
    ref = new FakeRef();
    open.mockImplementation(() => ref);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialog, useValue: { open } },
      ],
    });
    service = TestBed.inject(RankingOverlayService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const settle = () => new Promise((r) => setTimeout(r, 0));
  const flushRound = (token: string, include?: string) => {
    const req = http.expectOne((r) => r.url === '/api/ranking/round');
    expect(req.request.params.get('include')).toBe(include ?? null);
    req.flush(round(token));
  };
  const flushStatus = (needsRounds: boolean) =>
    http.expectOne('/api/ranking/status').flush({ needsRounds, canRank: true, unranked: 0 });
  const expectSubmit = (token: string) => {
    const req = http.expectOne('/api/ranking/rounds');
    expect(req.request.body).toEqual({ token, places: PLACES });
    return req;
  };
  const ok = { status: 204, statusText: 'No Content' };

  async function opened(
    options: RankingOverlayOptions,
    before: () => void = () => flushRound('t1'),
  ) {
    const result = service.open(options);
    before();
    await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
    return { result }; // not the promise itself: an async function would wait for it
  }

  it('opens nothing below 5 eligible entries (204) or when the round fails', async () => {
    const result = service.open();
    http.expectOne('/api/ranking/round').flush(null, ok);
    expect(await result).toBe(0);

    const failed = service.open();
    http.expectOne('/api/ranking/round').flush(null, { status: 500, statusText: 'Error' });
    expect(await failed).toBe(0);
    expect(open).not.toHaveBeenCalled();
  });

  it('the login rounds: nothing when no rounds are needed', async () => {
    const result = service.open({ rounds: 3, whileNeedsRounds: true });
    flushStatus(false);
    expect(await result).toBe(0);
    expect(open).not.toHaveBeenCalled();
  });

  it('runs the login rounds one after another and closes after the third', async () => {
    const result = service.open({ rounds: 3, whileNeedsRounds: true });
    flushStatus(true);
    await settle();
    flushRound('t1');
    await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
    expect(open.mock.calls[0][1]).toMatchObject({
      panelClass: 'ranking-dialog',
      disableClose: true,
    });
    expect(ref.inputs).toMatchObject({
      round: round('t1'),
      progress: '1 of 3',
      later: true,
      busy: false,
    });

    for (const [token, next] of [
      ['t1', 't2'],
      ['t2', 't3'],
    ]) {
      ref.componentInstance.submitted.next(PLACES);
      expect(ref.inputs['busy']).toBe(true);
      expectSubmit(token).flush(null, ok);
      flushStatus(true);
      flushRound(next);
      expect(ref.inputs['round']).toEqual(round(next));
    }
    expect(ref.inputs['progress']).toBe('3 of 3');
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t3').flush(null, ok);
    expect(ref.close).toHaveBeenCalled();
    expect(await result).toBe(3);
  });

  it('the login rounds stop early once nothing needs rounds', async () => {
    const result = service.open({ rounds: 3, whileNeedsRounds: true });
    flushStatus(true);
    await settle();
    flushRound('t1');
    await vi.waitFor(() => expect(open).toHaveBeenCalled());
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    flushStatus(false);
    expect(ref.close).toHaveBeenCalled();
    expect(await result).toBe(1);
  });

  it('every round includes the given entry; a single round has no progress', async () => {
    const { result } = await opened({ rounds: 1, include: 'n1' }, () => flushRound('t1', 'n1'));
    expect(ref.inputs['progress']).toBeNull();
    expect(ref.inputs['later']).toBe(true);
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    expect(ref.close).toHaveBeenCalled();
    expect(await result).toBe(1);
  });

  it('up to 6 rounds with the new entry in each, stopped with Later', async () => {
    const { result } = await opened({ rounds: 6, include: 'n1' }, () => flushRound('t1', 'n1'));
    expect(ref.inputs['progress']).toBe('1 of 6');
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    flushRound('t2', 'n1');
    expect(ref.inputs['progress']).toBe('2 of 6');
    ref.close(); // Later: the round on screen is never sent
    expect(await result).toBe(1);
  });

  describe('several new entries in one run (step 28.10)', () => {
    const BUILD_UP = { needsRounds: true, canRank: true, unranked: 3 };
    const MAINTENANCE = { needsRounds: false, canRank: true, unranked: 0 };

    it('runs each entry in turn, one round each in build-up, counted over all of them', async () => {
      const result = service.openForNewEntries(['n1', 'n2', 'n3'], BUILD_UP);
      flushRound('t1', 'n1');
      await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
      expect(ref.inputs).toMatchObject({ round: round('t1'), progress: '1 of 3', later: true });
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit('t1').flush(null, ok);
      flushRound('t2', 'n2');
      expect(ref.inputs['progress']).toBe('2 of 3');
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit('t2').flush(null, ok);
      flushRound('t3', 'n3');
      expect(ref.inputs['progress']).toBe('3 of 3');
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit('t3').flush(null, ok);
      expect(ref.close).toHaveBeenCalled();
      expect(await result).toBe(3);
      expect(open).toHaveBeenCalledTimes(1);
    });

    it('up to 6 rounds each in maintenance; Later ends the whole run', async () => {
      const result = service.openForNewEntries(['n1', 'n2'], MAINTENANCE);
      flushRound('t1', 'n1');
      await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
      expect(ref.inputs['progress']).toBe('1 of 12');
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit('t1').flush(null, ok);
      flushRound('t2', 'n1');
      expect(ref.inputs['progress']).toBe('2 of 12');
      ref.close(); // Later
      expect(await result).toBe(1);
      http.expectNone('/api/ranking/round');
    });

    it('an entry that gets no round is passed over; one entry is the single-entry run; none opens nothing', async () => {
      const result = service.openForNewEntries(['n1', 'n2'], BUILD_UP);
      http.expectOne((r) => r.url === '/api/ranking/round' && r.params.get('include') === 'n1').flush(null, ok);
      flushRound('t2', 'n2');
      await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
      expect(ref.inputs['progress']).toBe('2 of 2');
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit('t2').flush(null, ok);
      expect(await result).toBe(1);

      ref = new FakeRef();
      const single = service.openForNewEntries(['n9'], BUILD_UP);
      flushRound('t9', 'n9');
      await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(2));
      expect(ref.inputs['progress']).toBeNull();
      ref.close();
      expect(await single).toBe(0);

      expect(await service.openForNewEntries([], BUILD_UP)).toBe(0);
      expect(open).toHaveBeenCalledTimes(2);
    });
  });

  it('"Rank entries": rounds until the person leaves, counted, with a break every 8', async () => {
    const { result } = await opened({});
    expect(ref.inputs).toMatchObject({ progress: 'Rounds this session: 0', later: false });
    for (let i = 1; i <= BREAK_EVERY; i++) {
      ref.componentInstance.submitted.next(PLACES);
      expectSubmit(`t${i}`).flush(null, ok);
      if (i < BREAK_EVERY) flushRound(`t${i + 1}`);
    }
    expect(ref.inputs).toMatchObject({
      pause: true,
      progress: 'Rounds this session: 8',
      busy: false,
    });
    ref.componentInstance.continued.next();
    flushRound('t9');
    expect(ref.inputs).toMatchObject({
      pause: false,
      round: round('t9'),
      progress: 'Rounds this session: 8',
    });
    ref.close();
    expect(await result).toBe(8);
  });

  it('a refused round (400) is replaced by a new one, with a neutral notice, not counted', async () => {
    const { result } = await opened({ rounds: 3 });
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(
      { errors: { round: "can't be saved; rank a new round" } },
      { status: 400, statusText: 'Bad' },
    );
    flushRound('t2');
    expect(ref.inputs).toMatchObject({
      round: round('t2'),
      notice: NEW_ROUND_NOTICE,
      progress: '1 of 3',
      error: null,
    });
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t2').flush(null, ok);
    flushRound('t3');
    expect(ref.inputs).toMatchObject({ notice: null, progress: '2 of 3' });
    ref.close();
    expect(await result).toBe(1);
  });

  it('a failed submit keeps the round on screen to send again', async () => {
    const { result } = await opened({});
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, { status: 0, statusText: 'Unknown Error' });
    expect(ref.inputs['busy']).toBe(false);
    expect(ref.inputs['error']).toMatch(/^Could not save the round\./);
    expect(ref.inputs['round']).toEqual(round('t1'));
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    flushRound('t2');
    expect(ref.inputs['error']).toBeNull();
    ref.close();
    expect(await result).toBe(1);
  });

  it('a next round that fails to load can be tried again; one that is gone (204) closes', async () => {
    const { result } = await opened({});
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    http.expectOne('/api/ranking/round').flush(null, { status: 503, statusText: 'Unavailable' });
    expect(ref.inputs['round']).toBeNull();
    expect(ref.inputs['error']).toMatch(/^Could not pick the next round\./);
    ref.componentInstance.retry.next();
    http.expectOne('/api/ranking/round').flush(null, ok);
    expect(ref.close).toHaveBeenCalled();
    expect(await result).toBe(1);
  });

  it('closing while a round is being sent waits for it', async () => {
    const { result } = await opened({});
    ref.componentInstance.submitted.next(PLACES);
    const req = expectSubmit('t1');
    ref.close();
    let done: number | undefined;
    void result.then((n) => (done = n));
    await settle();
    expect(done).toBeUndefined();
    req.flush(null, ok);
    expect(await result).toBe(1);
    // closed: no next round is picked
  });

  it('one overlay at a time', async () => {
    const { result: first } = await opened({});
    expect(await service.open()).toBe(0);
    ref.close();
    expect(await first).toBe(0);
  });

  it('step 23.8: an entry that became eligible gets 6 rounds only when every other entry was settled', () => {
    expect(newEntryRounds({ needsRounds: false, canRank: true, unranked: 0 })).toBe(6);
    // build-up: another entry is below 6 rounds
    expect(newEntryRounds({ needsRounds: true, canRank: true, unranked: 3 })).toBe(1);
    // fewer than 5 others: they can't all be settled
    expect(newEntryRounds({ needsRounds: false, canRank: false, unranked: 0 })).toBe(1);
    // the status could not be read
    expect(newEntryRounds(null)).toBe(1);
  });

  it('step 23.8: the login rounds and the new entry rounds are the options of open', async () => {
    const spy = vi.spyOn(service, 'open').mockResolvedValue(0);
    await service.openAfterLogin();
    expect(spy).toHaveBeenLastCalledWith({ rounds: 3, whileNeedsRounds: true });
    await service.openForNewEntry('n1', { needsRounds: false, canRank: true, unranked: 0 });
    expect(spy).toHaveBeenLastCalledWith({ include: 'n1', rounds: 6 });
    await service.openForNewEntry('n1', null);
    expect(spy).toHaveBeenLastCalledWith({ include: 'n1', rounds: 1 });
  });

  it('step 23.8: tells every listener when an overlay closed, never when none opened', async () => {
    const closed: number[] = [];
    service.closed.subscribe((n) => closed.push(n));
    const none = service.open();
    http.expectOne('/api/ranking/round').flush(null, ok);
    await none;
    expect(closed).toEqual([]);

    const { result } = await opened({ rounds: 3 });
    ref.componentInstance.submitted.next(PLACES);
    expectSubmit('t1').flush(null, ok);
    flushRound('t2');
    ref.close();
    expect(await result).toBe(1);
    expect(closed).toEqual([1]);
  });
});
