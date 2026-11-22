import { episodeFraction, episodeText, formatProgress, progressProblem } from './watch-format';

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
