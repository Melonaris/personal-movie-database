import { POSTER_TONES, posterInitials, posterTone } from './poster-placeholder';

describe('posterInitials', () => {
  it('takes the first letter of the first two words, upper case', () => {
    expect(posterInitials('The Godfather: Part II')).toBe('TG');
    expect(posterInitials('breaking bad')).toBe('BB');
    expect(posterInitials('Heat')).toBe('H');
  });

  it('counts letters and digits only, in any script', () => {
    expect(posterInitials('12 Angry Men')).toBe('1A');
    expect(posterInitials('"Weird" (Al) Story')).toBe('WA');
    expect(posterInitials('– Été –  à Paris')).toBe('ÉÀ');
    expect(posterInitials('  spaced   out  ')).toBe('SO');
  });

  it('is "?" when there is no letter or digit', () => {
    expect(posterInitials('')).toBe('?');
    expect(posterInitials('  ')).toBe('?');
    expect(posterInitials('!!! ...')).toBe('?');
    expect(posterInitials(null)).toBe('?');
    expect(posterInitials(undefined)).toBe('?');
  });
});

describe('posterTone', () => {
  const titles = ['Heat', 'The Wire', 'Amélie', 'Alien', 'Aliens', 'Dark', '1917', 'Fargo', 'Mad Men', 'Up', 'M', ''];

  it('is one of the eight pairs', () => {
    for (const t of titles) {
      const tone = posterTone(t);
      expect(Number.isInteger(tone)).toBe(true);
      expect(tone).toBeGreaterThanOrEqual(1);
      expect(tone).toBeLessThanOrEqual(POSTER_TONES);
    }
  });

  it('is stable: the same title always gets the same pair, ignoring case and outer spaces', () => {
    expect(titles.map(posterTone)).toEqual(titles.map(posterTone));
    expect(posterTone('  The Wire ')).toBe(posterTone('the wire'));
    expect(posterTone('HEAT')).toBe(posterTone('heat'));
    expect(posterTone(null)).toBe(posterTone(''));
  });

  it('pins the hash (a changed hash would recolour every placeholder)', () => {
    expect(['Heat', 'The Wire', 'Alien', 'Aliens', '1917', ''].map(posterTone)).toEqual([4, 2, 5, 6, 8, 6]);
  });

  it('spreads titles over the pairs', () => {
    const tones = new Set(Array.from({ length: 200 }, (_, i) => posterTone(`Title ${i}`)));
    expect(tones.size).toBe(POSTER_TONES);
  });
});
