import { episodeFraction, episodeText, formatProgress, progressProblem, startFailedNote, startProgressOf } from './watch-format';

describe('formatProgress', () => {
  it('shows the full form "S2E5 of 8 · 13/24 episodes"', () => {
    expect(
      formatProgress({ currentSeason: 2, currentEpisode: 5, seasonEpisodes: 8, episodesWatched: 13, totalEpisodes: 24 }),
    ).toBe('S2E5 of 8 · 13/24 episodes');
  });

  it('leaves out what the season data does not allow', () => {
    expect(formatProgress({ currentSeason: 2, currentEpisode: 5 })).toBe('S2E5');
  });

  it('says so before the first progress', () => {
    expect(formatProgress({})).toBe('no progress yet');
    expect(formatProgress({ totalEpisodes: 24 })).toBe('no progress yet · 24 episodes');
  });
});

describe('episodeText', () => {
  it('shows the episode and the episode count of its season: "S2E5 of 10"', () => {
    expect(episodeText({ currentSeason: 2, currentEpisode: 5, seasonEpisodes: 10, episodesWatched: 13, totalEpisodes: 24 })).toBe(
      'S2E5 of 10',
    );
  });

  it('leaves the count out without season data, and is nothing before the first progress update', () => {
    expect(episodeText({ currentSeason: 2, currentEpisode: 5 })).toBe('S2E5');
    expect(episodeText({})).toBeNull();
    expect(episodeText({ totalEpisodes: 24 })).toBeNull();
  });
});

describe('episodeFraction', () => {
  it('is the episodes watched of all episodes', () => {
    expect(episodeFraction({ currentSeason: 2, currentEpisode: 5, episodesWatched: 13, totalEpisodes: 24 })).toEqual({
      value: 13,
      max: 24,
    });
  });

  it('needs season data; before the first progress update none are watched', () => {
    expect(episodeFraction({ currentSeason: 2, currentEpisode: 5 })).toBeNull();
    expect(episodeFraction({ totalEpisodes: 0 })).toBeNull();
    expect(episodeFraction({ totalEpisodes: 24 })).toEqual({ value: 0, max: 24 });
  });
});

describe('progressProblem', () => {
  const seasons = [
    { seasonNumber: 1, episodeCount: 8 },
    { seasonNumber: 2, episodeCount: 8 },
  ];

  it('accepts empty and valid progress', () => {
    expect(progressProblem(seasons, null, null)).toBeNull();
    expect(progressProblem(seasons, 2, 8)).toBeNull();
  });

  it('wants season and episode together', () => {
    expect(progressProblem(seasons, 2, null)).toContain('both');
    expect(progressProblem(seasons, null, 2)).toContain('both');
  });

  it('rejects an episode beyond the season and a season that does not exist', () => {
    expect(progressProblem(seasons, 2, 9)).toBe('Season 2 has only 8 episodes.');
    expect(progressProblem(seasons, 3, 1)).toContain('Season 3');
  });

  it('allows free entry without season data but still wants positive numbers', () => {
    expect(progressProblem([], 9, 99)).toBeNull();
    expect(progressProblem([], -1, 1)).not.toBeNull();
    expect(progressProblem([], 1, 0)).not.toBeNull();
  });
});

describe('startProgressOf (U7)', () => {
  const seasons = [{ seasonNumber: 1, episodeCount: 7 }];

  it('takes whole numbers within the known seasons, season 0 like the watchthrough panel (R96)', () => {
    expect(startProgressOf(seasons, '1', '1')).toEqual({ progress: { currentSeason: 1, currentEpisode: 1 } });
    expect(startProgressOf([], '0', '2')).toEqual({ progress: { currentSeason: 0, currentEpisode: 2 } });
    expect(startProgressOf([{ seasonNumber: 0, episodeCount: 3 }], '0', '3')).toEqual({
      progress: { currentSeason: 0, currentEpisode: 3 },
    });
    expect(startProgressOf(seasons, ' 1 ', '7')).toEqual({ progress: { currentSeason: 1, currentEpisode: 7 } });
    expect(startProgressOf([], '4', '30')).toEqual({ progress: { currentSeason: 4, currentEpisode: 30 } });
  });

  it('refuses anything else', () => {
    const problem = 'Season must be 0 or more and episode 1 or more.';
    for (const [s, e] of [['', '1'], ['1', ''], ['1', '0'], ['1.5', '1'], ['-1', '2'], ['a', '1']]) {
      expect(startProgressOf([], s, e)).toEqual({ problem });
    }
    expect(startProgressOf(seasons, '2', '1')).toEqual({ problem: "Season 2 doesn't exist." });
    expect(startProgressOf(seasons, '0', '1')).toEqual({ problem: "Season 0 doesn't exist." });
    expect(startProgressOf(seasons, '1', '8')).toEqual({ problem: 'Season 1 has only 7 episodes.' });
  });
});

describe('startFailedNote', () => {
  it('names the cause without its full stop', () => {
    expect(startFailedNote('The server had a problem. Try again in a moment.')).toBe(
      'Added to your watchlist, but the watchthrough could not be started (The server had a problem. Try again in a moment). Start it below.',
    );
  });
});
