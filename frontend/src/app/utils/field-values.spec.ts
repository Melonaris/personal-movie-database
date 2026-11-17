import { fullEntry, normalEntry } from '../testing/test-entries';
import { MISSING, UNKNOWN, fieldValueOf, fieldValuesOf, hasHiddenProperty, known, toEntryRequest } from './field-values';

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

  it('recognises full mode only from the hidden property', () => {
    expect(hasHiddenProperty(normalEntry('1', 'Heat'))).toBe(false);
    expect(hasHiddenProperty(fullEntry('1', 'Heat', false))).toBe(true);
  });
});
