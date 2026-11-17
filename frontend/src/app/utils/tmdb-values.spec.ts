import { HttpErrorResponse } from '@angular/common/http';
import { HEAT_PREVIEW } from '../testing/test-tmdb';
import { known } from './field-values';
import { posterUrl, seasonsSummary, tmdbErrorOf, tmdbValueOf } from './tmdb-values';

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
