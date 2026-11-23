import { normalEntry } from '../testing/test-entries';
import { MISSING, UNKNOWN, UNKNOWN_WHEN_EMPTY, fieldValueOf, fieldValuesOf, known, toEntryRequest, unknownWhenEmpty } from './field-values';

describe('field values', () => {
  it('reads typed properties and field states as form values', () => {
    const e = normalEntry('1', 'Heat');
    expect(fieldValueOf(e, 'runtimeMinutes')).toEqual(known(170));
    expect(fieldValueOf(e, 'originalTitle')).toEqual(UNKNOWN);
    expect(fieldValueOf(e, 'description')).toEqual(MISSING);
    expect(fieldValueOf(e, 'tag')).toEqual(known(['crime']));
    // a field that doesn't apply to the type has no state at all
    expect(fieldValueOf(e, 'seriesStatus')).toBeUndefined();
    expect(Object.keys(fieldValuesOf(e))).toContain('lastWatched');
  });

  it('builds a request that mentions only the given fields', () => {
    expect(
      toEntryRequest({ title: known('Heat'), description: MISSING, releaseDate: UNKNOWN, tag: known(['crime']) }),
    ).toEqual({ title: 'Heat', description: null, tags: ['crime'], unknownFields: ['releaseDate'] });
    expect(toEntryRequest({})).toEqual({});
  });
});

describe('unknownWhenEmpty (decision U8)', () => {
  it('is the rating only', () => {
    expect(UNKNOWN_WHEN_EMPTY).toEqual(['rating']);
    expect(unknownWhenEmpty('rating')).toBe(true);
    for (const key of ['tag', 'composer', 'description', 'trailer']) {
      expect(unknownWhenEmpty(key)).toBe(false);
    }
  });
});
