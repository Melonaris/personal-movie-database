import { certaintyLabel, certaintyText, isRankable, scoreDetails, scoreText } from './score-format';

describe('score-format', () => {
  it('shows a score with one decimal', () => {
    expect(scoreText(7.43)).toBe('7.4');
    expect(scoreText(9.07)).toBe('9.1');
    expect(scoreText(0.93)).toBe('0.9');
    expect(scoreText(5)).toBe('5.0');
  });

  it('labels the certainty: below 60 provisional, 60 to 80 fairly settled, above settled', () => {
    expect(certaintyLabel(0)).toBe('provisional');
    expect(certaintyLabel(59)).toBe('provisional');
    expect(certaintyLabel(60)).toBe('fairly settled');
    expect(certaintyLabel(80)).toBe('fairly settled');
    expect(certaintyLabel(81)).toBe('settled');
    expect(certaintyLabel(99)).toBe('settled');
    expect(certaintyText(78)).toBe('Certainty 78 % (fairly settled)');
  });

  it('the details of a ranked entry: score, certainty and the likely range, one line each', () => {
    expect(scoreDetails({ score: 7.4321, certainty: 78, scoreRange: { low: 6.912, high: 7.84 } })).toEqual([
      'Score 7.4',
      'Certainty 78 % (fairly settled)',
      'Likely between 6.9 and 7.8',
    ]);
  });

  it('no details without a score: unranked or no watch history', () => {
    expect(scoreDetails({ unranked: true })).toEqual([]);
    expect(scoreDetails({})).toEqual([]);
  });

  it('an entry takes part in the ranking when it has a score or is unranked', () => {
    expect(isRankable({ score: 0.2, certainty: 40, scoreRange: { low: 0.1, high: 0.4 } })).toBe(true);
    expect(isRankable({ unranked: true })).toBe(true);
    expect(isRankable({})).toBe(false);
  });
});
