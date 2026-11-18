import { FieldDef } from '../models/field.model';
import { HIDDEN_FIELD } from '../testing/test-entries';
import { DESCRIPTION, LAST_WATCHED, RATING, RELEASE_DATE, RUNTIME, STATUS, TAGS, TITLE } from '../testing/test-fields';
import {
  convertValue,
  fieldLabel,
  incompleteCount,
  isComplete,
  newCondition,
  newGroup,
  operatorLabel,
  titleContains,
  toFilter,
  valueShape,
  valuesFor,
  withChild,
} from './search-query';

const FIELDS = new Map<string, FieldDef>(
  [TITLE, DESCRIPTION, RELEASE_DATE, RUNTIME, RATING, STATUS, TAGS, LAST_WATCHED].map((f) => [f.key, f]),
);

describe('search-query', () => {
  it('turns the plan-style tree into the request JSON', () => {
    const query = newGroup('AND', [
      newCondition(STATUS, 'EQ', ['WATCHED']),
      newGroup('OR', [
        newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']),
        newCondition(TAGS, 'IN', ['Sci-Fi', 'Drama', 'Drama']),
      ]),
      newCondition(LAST_WATCHED, 'HAS_VALUE'),
    ]);
    expect(toFilter(query, FIELDS)).toEqual({
      op: 'AND',
      children: [
        { field: 'status', cmp: 'EQ', value: 'WATCHED' },
        {
          op: 'OR',
          children: [
            { field: 'releaseDate', cmp: 'GTE', value: '2015-01-01' },
            { field: 'tag', cmp: 'IN', value: ['Sci-Fi', 'Drama'] },
          ],
        },
        { field: 'lastWatched', cmp: 'HAS_VALUE' },
      ],
    });
  });

  it('converts values to the field type', () => {
    expect(toFilter(newCondition(RUNTIME, 'BETWEEN', ['90', ' 120 ']), FIELDS)).toEqual({
      field: 'runtimeMinutes',
      cmp: 'BETWEEN',
      value: [90, 120],
    });
    expect(toFilter(newCondition(RATING, 'IN', ['7', '8']), FIELDS)).toEqual({
      field: 'rating',
      cmp: 'IN',
      value: [7, 8],
    });
    expect(convertValue(HIDDEN_FIELD, 'true')).toBe(true);
    expect(convertValue(HIDDEN_FIELD, 'false')).toBe(false);
    expect(convertValue(RUNTIME, '1.5')).toBeUndefined();
    expect(convertValue(RELEASE_DATE, 'soon')).toBeUndefined();
    expect(convertValue(STATUS, 'MAYBE')).toBeUndefined();
    expect(convertValue(TITLE, '  heat ')).toBe('heat');
  });

  it('leaves out incomplete conditions and empty groups, and counts them', () => {
    const query = newGroup('AND', [
      newCondition(), // no field
      newCondition(TITLE, 'CONTAINS', ['']), // no value
      newCondition(RELEASE_DATE, 'BETWEEN', ['2000-01-01', '']), // half a range
      newCondition(RUNTIME, 'GT', ['abc']), // not a number
      newCondition(TITLE, 'IS_MISSING'), // operator the field doesn't offer
      newGroup('OR', [newGroup('AND')]), // empty groups
      newCondition(DESCRIPTION, 'IS_UNKNOWN'),
    ]);
    expect(toFilter(query, FIELDS)).toEqual({ op: 'AND', children: [{ field: 'description', cmp: 'IS_UNKNOWN' }] });
    expect(incompleteCount(query, FIELDS)).toBe(5);
    expect(toFilter(newGroup('AND'), FIELDS)).toBeNull();
    expect(toFilter(newGroup('AND', [newCondition()]), FIELDS)).toBeNull();
  });

  it('a field the session does not know is incomplete (normal mode has no hidden field)', () => {
    const c = newCondition(HIDDEN_FIELD, 'EQ', ['true']);
    expect(isComplete(c, FIELDS)).toBe(false);
    expect(toFilter(c, FIELDS)).toBeNull();
    expect(isComplete(c, new Map([...FIELDS, ['hidden', HIDDEN_FIELD]]))).toBe(true);
  });

  it('value shapes and keeping values when the operator changes', () => {
    expect(valueShape('IS_UNKNOWN')).toBe('none');
    expect(valueShape('BETWEEN')).toBe('range');
    expect(valueShape('IN')).toBe('list');
    expect(valueShape('LT')).toBe('single');
    expect(valuesFor('EQ', ['a', 'b'])).toEqual(['a']);
    expect(valuesFor('BETWEEN', ['a'])).toEqual(['a', '']);
    expect(valuesFor('IN', ['a', ''])).toEqual(['a']);
    expect(valuesFor('HAS_VALUE', ['a'])).toEqual([]);
  });

  it('labels operators and fields for their type', () => {
    expect(operatorLabel(TAGS, 'EQ')).toBe('has');
    expect(operatorLabel(TAGS, 'IS_MISSING')).toBe('has none');
    expect(operatorLabel(RELEASE_DATE, 'LT')).toBe('before');
    expect(operatorLabel(RUNTIME, 'LT')).toBe('less than');
    expect(operatorLabel(TITLE, 'CONTAINS')).toBe('contains');
    expect(fieldLabel(RUNTIME)).toBe('Runtime (movies)');
    expect(fieldLabel(TITLE)).toBe('Title');
  });

  it('builds the quick title condition and replaces or removes children', () => {
    expect(toFilter(titleContains('  heat '), FIELDS)).toEqual({ field: 'title', cmp: 'CONTAINS', value: 'heat' });
    const a = newCondition(TITLE);
    const b = newCondition(STATUS);
    const g = newGroup('AND', [a, b]);
    expect(withChild(g, 0, null).children).toEqual([b]);
    expect(withChild(g, 1, a).children).toEqual([a, a]);
    expect(g.children).toEqual([a, b]);
  });
});
