import { highlightParts } from './highlight';

describe('highlightParts', () => {
  it('gives the whole text as one plain part for a blank search', () => {
    expect(highlightParts('Val Kilmer', '')).toEqual([{ text: 'Val Kilmer', mark: false }]);
    expect(highlightParts('Val Kilmer', '  ')).toEqual([{ text: 'Val Kilmer', mark: false }]);
  });

  it('marks every match of the trimmed search text, ignoring case', () => {
    expect(highlightParts('Val Kilmer', ' KIL ')).toEqual([
      { text: 'Val ', mark: false },
      { text: 'Kil', mark: true },
      { text: 'mer', mark: false },
    ]);
    expect(highlightParts('Anna Ana', 'an')).toEqual([
      { text: 'An', mark: true },
      { text: 'na ', mark: false },
      { text: 'An', mark: true },
      { text: 'a', mark: false },
    ]);
    expect(highlightParts('Val', 'val')).toEqual([{ text: 'Val', mark: true }]);
  });

  it('marks nothing without a match', () => {
    expect(highlightParts('Val', 'x')).toEqual([{ text: 'Val', mark: false }]);
  });
});
