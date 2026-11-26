import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of, throwError } from 'rxjs';
import { Entry } from '../models/entry.model';
import { Watchthrough } from '../models/watch.model';
import { normalEntry } from '../testing/test-entries';
import { localDate } from '../utils/dates';
import { EntryService } from './entry.service';
import { QuickActionsService, RunningWatch } from './quick-actions.service';
import { WatchService } from './watch.service';

const wt = (over: Partial<Watchthrough> = {}): Watchthrough => ({
  id: 'w1',
  status: 'IN_PROGRESS',
  startedOn: '2026-11-01',
  currentSeason: 2,
  currentEpisode: 4,
  createdAt: '2026-11-01T10:00:00Z',
  ...over,
});

describe('QuickActionsService', () => {
  let service: QuickActionsService;
  const watch = {
    watchthroughs: vi.fn(),
    logEvent: vi.fn(),
    deleteEvent: vi.fn(),
    start: vi.fn(),
    finish: vi.fn(),
    deleteWatchthrough: vi.fn(),
    setProgress: vi.fn(),
  };
  const entries = { update: vi.fn() };

  beforeEach(() => {
    for (const fn of [...Object.values(watch), ...Object.values(entries)]) fn.mockReset();
    for (const fn of Object.values(watch)) fn.mockReturnValue(of(wt()));
    entries.update.mockReturnValue(of({}));
    TestBed.configureTestingModule({
      providers: [
        { provide: WatchService, useValue: watch },
        { provide: EntryService, useValue: entries },
      ],
    });
    service = TestBed.inject(QuickActionsService);
  });

  const movie = (status: Entry['status']): Entry => ({ ...normalEntry('m1', 'Heat'), status });
  const series = (status: Entry['status']): Entry => ({ ...normalEntry('s1', 'Severance'), type: 'SERIES', status });
  const run = (): RunningWatch => ({
    watchthrough: wt(),
    seasons: [
      { seasonNumber: 1, episodeCount: 9 },
      { seasonNumber: 2, episodeCount: 10 },
      { seasonNumber: 3, episodeCount: 8 },
    ],
    at: { season: 2, episode: 4 },
  });

  it('finds the running watchthrough and the seasons of a series', async () => {
    watch.watchthroughs.mockReturnValue(
      of({ items: [wt({ id: 'old', status: 'FINISHED' }), wt()], seasons: [{ seasonNumber: 1, episodeCount: 9 }] }),
    );
    const r = await firstValueFrom(service.running('s1'));
    expect(r?.watchthrough.id).toBe('w1');
    expect(r?.at).toEqual({ season: 2, episode: 4 });
    expect(r?.seasons).toHaveLength(1);
    watch.watchthroughs.mockReturnValue(of({ items: [wt({ status: 'FINISHED' })], seasons: [] }));
    expect(await firstValueFrom(service.running('s1'))).toBeNull();
  });

  it('logs a viewing for today; undo deletes it, and puts a watchlist movie back on the watchlist', async () => {
    watch.logEvent.mockReturnValue(of({ id: 'ev1', watchedOn: localDate(), createdAt: '' }));
    watch.deleteEvent.mockReturnValue(of(undefined));
    const r = await firstValueFrom(service.logViewing(movie('WANT_TO_WATCH')));
    expect(r.message).toBe('Viewing of Heat added for today.');
    expect(watch.logEvent).toHaveBeenCalledWith('m1', { watchedOn: localDate() });
    await firstValueFrom(r.undo!());
    expect(watch.deleteEvent).toHaveBeenCalledWith('m1', 'ev1');
    expect(entries.update).toHaveBeenCalledWith('m1', { status: 'WANT_TO_WATCH' });
  });

  it('undoing an extra viewing of a watched movie leaves its status alone', async () => {
    watch.logEvent.mockReturnValue(of({ id: 'ev2', watchedOn: localDate(), createdAt: '' }));
    watch.deleteEvent.mockReturnValue(of(undefined));
    const r = await firstValueFrom(service.logViewing(movie('WATCHED')));
    await firstValueFrom(r.undo!());
    expect(entries.update).not.toHaveBeenCalled();
  });

  it('starts and finishes a watchthrough of a watchlist series; undo deletes it and restores the watchlist', async () => {
    watch.start.mockReturnValue(of(wt({ id: 'n1' })));
    watch.finish.mockReturnValue(of(wt({ id: 'n1', status: 'FINISHED' })));
    watch.deleteWatchthrough.mockReturnValue(of(undefined));
    const r = await firstValueFrom(service.startAndFinish(series('WANT_TO_WATCH')));
    expect(r.message).toBe('Started and finished a watchthrough of Severance.');
    expect(watch.start).toHaveBeenCalledWith('s1', { startedOn: localDate() });
    expect(watch.finish).toHaveBeenCalledWith('s1', 'n1');
    await firstValueFrom(r.undo!());
    expect(watch.deleteWatchthrough).toHaveBeenCalledWith('s1', 'n1');
    expect(entries.update).toHaveBeenCalledWith('s1', { status: 'WANT_TO_WATCH' });
  });

  it('leaves nothing half done when the finish fails after the start', async () => {
    watch.start.mockReturnValue(of(wt({ id: 'n1' })));
    watch.finish.mockReturnValue(throwError(() => new Error('boom')));
    watch.deleteWatchthrough.mockReturnValue(of(undefined));
    await expect(firstValueFrom(service.startAndFinish(series('WANT_TO_WATCH')))).rejects.toThrow('boom');
    expect(watch.deleteWatchthrough).toHaveBeenCalledWith('s1', 'n1');
    expect(entries.update).toHaveBeenCalledWith('s1', { status: 'WANT_TO_WATCH' });
  });

  it('starts a new watchthrough of a watched series at S1 E1; undo deletes it', async () => {
    watch.start.mockReturnValue(of(wt({ id: 'n2', currentSeason: 1, currentEpisode: 1 })));
    watch.deleteWatchthrough.mockReturnValue(of(undefined));
    const r = await firstValueFrom(service.startWatching(series('WATCHED')));
    expect(r.message).toBe('New watchthrough of Severance started at S1 E1.');
    expect(watch.start).toHaveBeenCalledWith('s1', { startedOn: localDate(), currentSeason: 1, currentEpisode: 1 });
    await firstValueFrom(r.undo!());
    expect(watch.deleteWatchthrough).toHaveBeenCalledWith('s1', 'n2');
    expect(entries.update).not.toHaveBeenCalled();
  });

  it('finishes the running watchthrough; undo replaces it by a new one at the same start day and position', async () => {
    watch.finish.mockReturnValue(of(wt({ status: 'FINISHED' })));
    watch.deleteWatchthrough.mockReturnValue(of(undefined));
    watch.start.mockReturnValue(of(wt({ id: 'w2' })));
    const r = await firstValueFrom(service.finish(series('WATCHED'), wt()));
    expect(r.message).toBe('Watchthrough of Severance finished.');
    expect(watch.finish).toHaveBeenCalledWith('s1', 'w1');
    await firstValueFrom(r.undo!());
    expect(watch.deleteWatchthrough).toHaveBeenCalledWith('s1', 'w1');
    expect(watch.start).toHaveBeenCalledWith('s1', { startedOn: '2026-11-01', currentSeason: 2, currentEpisode: 4 });
  });

  it('moves the progress with the three messages; undo sets it back', async () => {
    const s = series('WATCHED');
    const a = await firstValueFrom(service.moveTo(s, run(), { season: 2, episode: 5 }, 'episode'));
    expect(a.message).toBe('Severance moved to S2 E5');
    expect(watch.setProgress).toHaveBeenLastCalledWith('s1', 'w1', { currentSeason: 2, currentEpisode: 5 });
    const b = await firstValueFrom(service.moveTo(s, run(), { season: 3, episode: 1 }, 'season'));
    expect(b.message).toBe('Severance jumped from S2 E4 to S3 E1. Episodes in between are skipped.');
    const c = await firstValueFrom(service.moveTo(s, run(), { season: 3, episode: 2 }, 'set'));
    expect(c.message).toBe('Progress of Severance set to S3 E2');
    await firstValueFrom(c.undo!());
    expect(watch.setProgress).toHaveBeenLastCalledWith('s1', 'w1', { currentSeason: 2, currentEpisode: 4 });
  });

  it('undoing a first progress update clears the progress', async () => {
    const fresh: RunningWatch = { ...run(), at: null, watchthrough: wt({ currentSeason: undefined, currentEpisode: undefined }) };
    const r = await firstValueFrom(service.moveTo(series('WATCHED'), fresh, { season: 1, episode: 1 }, 'episode'));
    await firstValueFrom(r.undo!());
    expect(watch.setProgress).toHaveBeenLastCalledWith('s1', 'w1', { currentSeason: null, currentEpisode: null });
  });
});
