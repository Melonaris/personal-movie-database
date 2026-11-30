import { certaintyLabel, certaintyText, isRankable, scoreDetails, scoreText } from './score-format';

describe('score-format', () => {
  it('shows a score with one decimal', () => {
    expect(scoreText(7.43)).toBe('7.4');
    expect(scoreText(9.07)).toBe('9.1');
    expect(scoreText(3.08)).toBe('3.1');
    expect(scoreText(6.5)).toBe('6.5');
    expect(scoreText(5)).toBe('5.0');
  });

  it('never shows 1.0 or 10.0: the score lies between 1 and 10 and never reaches either end', () => {
    expect(scoreText(9.9499)).toBe('9.9');
    expect(scoreText(9.95)).toBe('9.9');
    expect(scoreText(9.96)).toBe('9.9');
    expect(scoreText(9.9991)).toBe('9.9');
    expect(scoreText(1.0021)).toBe('1.1');
    expect(scoreText(1.049)).toBe('1.1');
    expect(scoreText(1.05)).toBe('1.1');
    expect(scoreText(1.15)).toBe('1.1');
    expect(scoreText(1.53)).toBe('1.5');
    expect(scoreText(9.78)).toBe('9.8');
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
    // the likely range's ends keep to 1.1 to 9.9 like the score
    expect(scoreDetails({ score: 9.93, certainty: 45, scoreRange: { low: 9.71, high: 9.998 } })).toEqual([
      'Score 9.9',
      'Certainty 45 % (provisional)',
      'Likely between 9.7 and 9.9',
    ]);
  });

  it('no details without a score: unranked or no watch history', () => {
    expect(scoreDetails({ unranked: true })).toEqual([]);
    expect(scoreDetails({})).toEqual([]);
  });

  it('an entry takes part in the ranking when it has a score or is unranked', () => {
    expect(isRankable({ score: 1.2, certainty: 40, scoreRange: { low: 1.1, high: 1.4 } })).toBe(true);
    expect(isRankable({ unranked: true })).toBe(true);
    expect(isRankable({})).toBe(false);
  });
});
