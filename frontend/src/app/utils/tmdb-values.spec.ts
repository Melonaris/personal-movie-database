import { HttpErrorResponse } from '@angular/common/http';
import { HEAT_PREVIEW } from '../testing/test-tmdb';
import { known } from './field-values';
import { posterUrl, seasonsSummary, tmdbErrorOf, tmdbValueOf, withTmdbGenreIds } from './tmdb-values';

describe('tmdb-values', () => {
  it('reads TMDB values by field key; absent or empty is undefined', () => {
    expect(tmdbValueOf(HEAT_PREVIEW, 'title')).toEqual(known('Heat'));
    expect(tmdbValueOf(HEAT_PREVIEW, 'runtimeMinutes')).toEqual(known(170));
    expect(tmdbValueOf(HEAT_PREVIEW, 'genre')).toEqual(known(['Action', 'Crime']));
    expect(tmdbValueOf(HEAT_PREVIEW, 'tmdbId')).toEqual(known(949));
    expect(tmdbValueOf(HEAT_PREVIEW, 'seriesStatus')).toBeUndefined();
    expect(tmdbValueOf(HEAT_PREVIEW, 'status')).toBeUndefined();
    expect(tmdbValueOf(HEAT_PREVIEW, 'tag')).toBeUndefined();
    expect(tmdbValueOf({ ...HEAT_PREVIEW, genres: [] }, 'genre')).toBeUndefined();
    expect(tmdbValueOf(null, 'title')).toBeUndefined();
  });

  it("sends TMDB's genres by their TMDB id and keeps other names", () => {
    const tmdb = HEAT_PREVIEW.genres;
    expect(withTmdbGenreIds({ genres: ['Action', 'Crime'] }, tmdb)).toEqual({ tmdbGenreIds: [28, 80] });
    expect(withTmdbGenreIds({ genres: ['crime', 'Heist'] }, tmdb)).toEqual({ genres: ['Heist'], tmdbGenreIds: [80] });
    // no genres chosen: still marked as coming from this TMDB title
    expect(withTmdbGenreIds({ title: 'Heat' }, tmdb)).toEqual({ title: 'Heat', tmdbGenreIds: [] });
    // a genre of yours without TMDB id stays a name
    expect(withTmdbGenreIds({ genres: ['Mine'] }, [{ name: 'Mine' }])).toEqual({ genres: ['Mine'], tmdbGenreIds: [] });
  });

  it('builds poster URLs on the TMDB image CDN', () => {
    expect(posterUrl('/x.jpg')).toBe('https://image.tmdb.org/t/p/w185/x.jpg');
    expect(posterUrl('/x.jpg', 'w92')).toBe('https://image.tmdb.org/t/p/w92/x.jpg');
    expect(posterUrl(undefined)).toBeNull();
  });

  it('summarises seasons', () => {
    expect(seasonsSummary([{ seasonNumber: 1, episodeCount: 1 }])).toBe('1 season · 1 episode');
    expect(
      seasonsSummary([
        { seasonNumber: 1, episodeCount: 7 },
        { seasonNumber: 2, episodeCount: 13 },
      ]),
    ).toBe('2 seasons · 20 episodes');
    expect(seasonsSummary([])).toBe('no seasons');
  });

  it("shows the backend's TMDB message, e.g. when no key is configured", () => {
    const notConfigured = new HttpErrorResponse({
      status: 503,
      error: { errors: { tmdb: 'TMDB is not configured (no API key). Add the entry by hand.' } },
    });
    expect(tmdbErrorOf(notConfigured)).toContain('not configured');
    expect(tmdbErrorOf(new HttpErrorResponse({ status: 404 }))).toBe('TMDB does not know this title.');
    expect(tmdbErrorOf(new HttpErrorResponse({ status: 0 }))).toBe('TMDB is not available right now.');
  });
});

describe('tmdbValueOf: the composer (step 15)', () => {
  it("is the first candidate's name, or nothing", () => {
    const values = { type: 'MOVIE' as const, tmdbId: 1, composers: [{ tmdbPersonId: 1, name: 'A' }, { tmdbPersonId: 2, name: 'B' }] };
    expect(tmdbValueOf(values, 'composer')).toEqual(known('A'));
    expect(tmdbValueOf({ ...values, composers: [] }, 'composer')).toBeUndefined();
    expect(tmdbValueOf({ type: 'MOVIE', tmdbId: 1 }, 'composer')).toBeUndefined();
  });
});

describe('tmdbValueOf: directors and creators (step 20)', () => {
  it("is every candidate's name in TMDB's order", () => {
    const values = {
      type: 'MOVIE' as const,
      tmdbId: 603,
      directors: [
        { tmdbPersonId: 9339, name: 'Lana Wachowski' },
        { tmdbPersonId: 9340, name: 'Lilly Wachowski' },
      ],
    };
    expect(tmdbValueOf(values, 'director')).toEqual(known(['Lana Wachowski', 'Lilly Wachowski']));
    expect(tmdbValueOf({ ...values, directors: [] }, 'director')).toBeUndefined();
    expect(tmdbValueOf(values, 'creator')).toBeUndefined();
  });
});

describe('tmdbValueOf: studios and networks (step 21)', () => {
  it("is every candidate's name in TMDB's order", () => {
    const values = {
      type: 'SERIES' as const,
      tmdbId: 1396,
      studios: [
        { tmdbId: 11073, name: 'Sony Pictures Television' },
        { tmdbId: 2605, name: 'Gran Via Productions' },
      ],
      networks: [{ tmdbId: 174, name: 'AMC' }],
    };
    expect(tmdbValueOf(values, 'studio')).toEqual(known(['Sony Pictures Television', 'Gran Via Productions']));
    expect(tmdbValueOf(values, 'network')).toEqual(known(['AMC']));
    expect(tmdbValueOf({ ...values, studios: [] }, 'studio')).toBeUndefined();
    expect(tmdbValueOf({ type: 'MOVIE', tmdbId: 1 }, 'network')).toBeUndefined();
  });
});
