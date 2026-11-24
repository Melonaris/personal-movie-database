import { normalEntry } from '../testing/test-entries';
import { MISSING, UNKNOWN, UNKNOWN_WHEN_EMPTY, fieldValueOf, fieldValuesOf, known, requestProperty, toEntryRequest, unknownWhenEmpty } from './field-values';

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

describe('directors and creators (step 20)', () => {
  it('read the names in order and are sent as directors / creators', () => {
    const movie = {
      ...normalEntry('m', 'The Matrix'),
      directors: ['Lana Wachowski', 'Lilly Wachowski'],
      fieldStates: { director: 'KNOWN' as const },
    };
    expect(fieldValueOf(movie, 'director')).toEqual(known(['Lana Wachowski', 'Lilly Wachowski']));
    expect(fieldValueOf({ ...movie, fieldStates: { director: 'MISSING' as const } }, 'director')).toEqual(MISSING);
    expect(toEntryRequest({ director: known(['A']), creator: MISSING })).toEqual({ directors: ['A'], creators: null });
    expect(requestProperty('director')).toBe('directors');
    expect(requestProperty('constructor')).toBe('constructor');
  });
});

describe('studios and networks (step 21)', () => {
  it('read the label names and are sent as studios / networks', () => {
    const series = {
      ...normalEntry('s', 'Breaking Bad'),
      type: 'SERIES' as const,
      studios: [{ id: 's1', name: 'Sony Pictures Television' }],
      networks: [{ id: 'n1', name: 'AMC' }],
      fieldStates: { studio: 'KNOWN' as const, network: 'KNOWN' as const },
    };
    expect(fieldValueOf(series, 'studio')).toEqual(known(['Sony Pictures Television']));
    expect(fieldValueOf(series, 'network')).toEqual(known(['AMC']));
    expect(toEntryRequest({ studio: known(['A24']), network: MISSING })).toEqual({ studios: ['A24'], networks: null });
    expect(requestProperty('studio')).toBe('studios');
    expect(requestProperty('network')).toBe('networks');
  });
});
