import { STATUS_OPTIONS, STATUS_PILL, statusOptionsFor } from './add-status';

describe('add-status', () => {
  it('offers Watchlist, Watching, Watched in the library order', () => {
    expect(STATUS_OPTIONS.map((o) => o.label)).toEqual(['Watchlist', 'Watching', 'Watched']);
  });

  it('shows Watching for a series only', () => {
    const watching = (type: 'MOVIE' | 'SERIES') => statusOptionsFor(type).find((o) => o.value === 'WATCHING');
    expect(watching('SERIES')?.present).toBe(true);
    expect(watching('MOVIE')?.present).toBe(false);
    expect(statusOptionsFor('MOVIE').find((o) => o.value === 'WATCHED')?.present).toBeUndefined();
  });

  it('maps each status to its pill', () => {
    expect(STATUS_PILL).toEqual({ WANT_TO_WATCH: 'watchlist', WATCHING: 'watching', WATCHED: 'watched' });
  });
});
