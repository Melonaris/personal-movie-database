import { FieldDef } from '../models/field.model';
import { FilterNode } from '../models/search.model';
import { HIDDEN_FIELD } from '../testing/test-entries';
import { COPIES, DESCRIPTION, LAST_WATCHED, RELEASE_DATE, RUNTIME, STATUS, TAGS, TITLE } from '../testing/test-fields';
import {
  buildFilter,
  convertValue,
  splitSearchErrors,
  fieldLabel,
  fromFilter,
  incompleteCount,
  isComplete,
  newCondition,
  newGroup,
  operatorLabel,
  toFilter,
  valueShape,
  valuesFor,
  withChild,
} from './search-query';
import { COMPOSER, DIRECTOR } from '../testing/test-fields';

const FIELDS = new Map<string, FieldDef>(
  [TITLE, DESCRIPTION, RELEASE_DATE, RUNTIME, COPIES, STATUS, TAGS, LAST_WATCHED].map((f) => [f.key, f]),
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
    expect(toFilter(newCondition(COPIES, 'IN', ['7', '8']), FIELDS)).toEqual({
      field: 'copies',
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

  it('maps request paths to the conditions on screen, skipping what the request leaves out', () => {
    const incomplete = newCondition(TITLE, 'CONTAINS', ['']);
    const status = newCondition(STATUS, 'EQ', ['WATCHED']);
    const emptyGroup = newGroup('OR', [newCondition()]);
    const date = newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']);
    const runtime = newCondition(RUNTIME, 'GT', ['90']);
    const query = newGroup('AND', [incomplete, status, emptyGroup, newGroup('OR', [newCondition(), date, runtime])]);
    const built = buildFilter(query, FIELDS);
    expect(built.filter).toEqual(toFilter(query, FIELDS));
    expect(built.paths.get('filter.children[0]')).toBe(status.id);
    expect(built.paths.get('filter.children[1].children[0]')).toBe(date.id);
    expect(built.paths.get('filter.children[1].children[1]')).toBe(runtime.id);
    expect(built.paths.size).toBe(3);
    expect(buildFilter(newCondition(TITLE, 'CONTAINS', ['heat']), FIELDS).paths.get('filter')).toBeDefined();
  });

  it('splits backend errors into errors per condition and the rest', () => {
    const paths = new Map([
      ['filter.children[0]', 7],
      ['filter.children[1].children[0]', 9],
    ]);
    const split = splitSearchErrors(
      {
        'filter.children[0].value': 'must be a whole number',
        'filter.children[0].cmp': 'Runtime does not support CONTAINS',
        'filter.children[1].children[0].field': 'is not a known field',
        'filter.children[5].value': 'is required',
        'filter.children[1].op': 'must be AND or OR',
        'sort[0].field': 'is not a known field',
        filter: 'must have at most 100 conditions',
      },
      paths,
    );
    expect(split.byCondition).toEqual({
      7: 'must be a whole number; Runtime does not support CONTAINS',
      9: 'is not a known field',
    });
    expect(split.rest).toEqual({
      'filter.children[5].value': 'is required',
      'filter.children[1].op': 'must be AND or OR',
      'sort[0].field': 'is not a known field',
      filter: 'must have at most 100 conditions',
    });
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

  it('builds a title condition and replaces or removes children', () => {
    expect(toFilter(newCondition(TITLE, 'CONTAINS', ['  heat ']), FIELDS)).toEqual({ field: 'title', cmp: 'CONTAINS', value: 'heat' });
    const a = newCondition(TITLE);
    const b = newCondition(STATUS);
    const g = newGroup('AND', [a, b]);
    expect(withChild(g, 0, null).children).toEqual([b]);
    expect(withChild(g, 1, a).children).toEqual([a, a]);
    expect(g.children).toEqual([a, b]);
  });

  describe('fromFilter', () => {
    it('is the reverse of toFilter: values become the text of the inputs', () => {
      const filter: FilterNode = {
        op: 'OR',
        children: [
          { field: 'releaseDate', cmp: 'BETWEEN', value: ['2000-01-01', '2010-12-31'] },
          { field: 'tag', cmp: 'IN', value: ['a', 'b'] },
          { op: 'AND', children: [{ field: 'copies', cmp: 'GTE', value: 7 }, { field: 'description', cmp: 'IS_UNKNOWN' }] },
        ],
      };
      const query = fromFilter(filter);
      expect(query.op).toBe('OR');
      expect(query.children.map((c) => (c.kind === 'condition' ? c.values : 'group'))).toEqual([
        ['2000-01-01', '2010-12-31'],
        ['a', 'b'],
        'group',
      ]);
      expect(toFilter(query, FIELDS)).toEqual(filter);
    });

    it('wraps a lone condition, and no filter is an empty AND group', () => {
      const lone = fromFilter({ field: 'title', cmp: 'CONTAINS', value: 'heat' });
      expect(lone.op).toBe('AND');
      expect(lone.children.length).toBe(1);
      expect(fromFilter(undefined).op).toBe('AND');
      expect(fromFilter(undefined).children).toEqual([]);
    });

    it('keeps a field the list does not know, as an incomplete condition', () => {
      const query = fromFilter({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
      expect(incompleteCount(query, FIELDS)).toBe(1);
    });
  });
});

describe('operatorLabel: the composer (step 15)', () => {
  it('words the operators for one name', () => {
    expect(COMPOSER.operators.map((op) => operatorLabel(COMPOSER, op))).toEqual([
      'is',
      'is not',
      'is one of',
      'has one',
      'has none',
    ]);
  });
});

describe('operatorLabel: directors and creators (step 20)', () => {
  it('words the operators for a list of names', () => {
    expect(DIRECTOR.operators.map((op) => operatorLabel(DIRECTOR, op))).toEqual([
      'includes any of',
      'has any',
      'has none',
    ]);
  });
});
