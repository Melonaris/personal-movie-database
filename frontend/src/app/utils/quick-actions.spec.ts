import { Entry } from '../models/entry.model';
import { normalEntry } from '../testing/test-entries';
import {
  heroAction,
  nextEpisode,
  nextSeason,
  positionText,
  quickActions,
  seasonCount,
  updateProgressProblem,
} from './quick-actions';
import { progressMiss } from './watch-format';

const seasons = [
  { seasonNumber: 0, episodeCount: 3 },
  { seasonNumber: 1, episodeCount: 10 },
  { seasonNumber: 2, episodeCount: 8 },
  { seasonNumber: 3, episodeCount: 6 },
];

const movie = (status: Entry['status']): Entry => ({ ...normalEntry('m', 'Heat'), status });
const series = (over: Partial<Entry>): Entry => ({ ...normalEntry('s', 'Severance'), type: 'SERIES', ...over });
const labels = (e: Entry, running: Parameters<typeof quickActions>[1] = null) => quickActions(e, running).map((a) => a.label);

describe('quick actions', () => {
  it('a movie: Mark as watched until it was watched, then Add a viewing', () => {
    expect(labels(movie('WANT_TO_WATCH'))).toEqual(['Mark as watched']);
    expect(labels(movie('WATCHED'))).toEqual(['Add a viewing']);
    expect(quickActions(movie('WANT_TO_WATCH'), null)[0].icon).toBe('check');
  });

  it('a series on the watchlist: Mark as watched; a watched one: Start watching', () => {
    expect(labels(series({ status: 'WANT_TO_WATCH' }))).toEqual(['Mark as watched']);
    expect(labels(series({ status: 'WATCHED', watchthroughStatus: 'FINISHED' }))).toEqual(['Start watching']);
  });

  it('a series being watched: the four items in order, with the single and double triangle icons', () => {
    const e = series({ status: 'WATCHED', watchthroughStatus: 'IN_PROGRESS' });
    const actions = quickActions(e, { at: { season: 2, episode: 4 }, seasons });
    expect(actions.map((a) => a.label)).toEqual(['Mark as watched', 'Next episode', 'Next season', 'Update progress']);
    expect(actions[1].icon).toBe('play_arrow');
    expect(actions[2].icon).toBe('fast_forward');
  });

  it('hides Next episode at the very end and Next season in the last season', () => {
    const e = series({ status: 'WATCHED', watchthroughStatus: 'IN_PROGRESS' });
    expect(labels(e, { at: { season: 3, episode: 2 }, seasons })).toEqual(['Mark as watched', 'Next episode', 'Update progress']);
    expect(labels(e, { at: { season: 3, episode: 6 }, seasons })).toEqual(['Mark as watched', 'Update progress']);
  });

  it('computes the next episode, rolling over at a last episode', () => {
    expect(nextEpisode(seasons, { season: 2, episode: 4 })).toEqual({ season: 2, episode: 5 });
    expect(nextEpisode(seasons, { season: 2, episode: 8 })).toEqual({ season: 3, episode: 1 });
    expect(nextEpisode(seasons, { season: 3, episode: 6 })).toBeNull();
    expect(nextEpisode(seasons, null)).toEqual({ season: 1, episode: 1 });
    expect(nextEpisode([], { season: 1, episode: 2 })).toEqual({ season: 1, episode: 3 });
  });

  it('jumps to episode 1 of the next season, skipping the rest', () => {
    expect(nextSeason(seasons, { season: 1, episode: 3 })).toEqual({ season: 2, episode: 1 });
    expect(nextSeason(seasons, { season: 0, episode: 1 })).toEqual({ season: 1, episode: 1 });
    expect(nextSeason(seasons, { season: 3, episode: 1 })).toBeNull();
    expect(nextSeason(seasons, null)).toBeNull();
    expect(nextSeason([], { season: 1, episode: 1 })).toBeNull();
  });

  it('writes positions and counts seasons without the specials', () => {
    expect(positionText({ season: 2, episode: 5 })).toBe('S2 E5');
    expect(seasonCount(seasons)).toBe(3);
  });

  it('checks the typed progress like the entry page, worded for the dialog', () => {
    expect(updateProgressProblem(seasons, '2', '8')).toBeNull();
    expect(updateProgressProblem(seasons, '4', '1')).toBe('Season 4 does not exist. This show has 3 seasons.');
    expect(updateProgressProblem(seasons, '2', '9')).toBe('Season 2 has 8 episodes. Enter an episode from 1 to 8.');
    expect(updateProgressProblem(seasons, '2', '0')).toBe('Season must be 0 or more and episode 1 or more.');
    expect(updateProgressProblem(seasons, '', '1')).toBe('Season must be 0 or more and episode 1 or more.');
    expect(updateProgressProblem([], '9', '99')).toBeNull();
  });

  it('shares the existence check with the entry page', () => {
    expect(progressMiss(seasons, 4, 1)).toEqual({ kind: 'season' });
    expect(progressMiss(seasons, 2, 9)).toEqual({ kind: 'episode', episodeCount: 8 });
    expect(progressMiss(seasons, 2, 8)).toBeNull();
    expect(progressMiss([], 5, 5)).toBeNull();
  });
});

describe('hero action (step 26)', () => {
  it('a movie logs a viewing, watched or not', () => {
    expect(heroAction(movie('WANT_TO_WATCH'))).toEqual({ id: 'add-viewing', label: 'Log viewing', icon: 'add' });
    expect(heroAction(movie('WATCHED')).id).toBe('add-viewing');
  });

  it('a series being watched updates its progress; any other starts watching', () => {
    expect(heroAction(series({ watchthroughStatus: 'IN_PROGRESS' })).label).toBe('Update progress');
    expect(heroAction(series({ status: 'WANT_TO_WATCH' })).label).toBe('Start watching');
    expect(heroAction(series({ status: 'WATCHED', watchthroughStatus: 'FINISHED' })).id).toBe('start-watching');
    expect(heroAction(series({ watchthroughStatus: 'ABANDONED' })).id).toBe('start-watching');
  });
});
