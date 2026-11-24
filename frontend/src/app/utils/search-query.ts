import { FieldDef, Operator } from '../models/field.model';
import {
  FilterNode,
  GroupOp,
  QueryCondition,
  QueryGroup,
  QueryNode,
  SearchValue,
} from '../models/search.model';

/**
 * The editable query of the query builder and its conversion into the filter tree of POST /api/entries/search.
 * Pure functions; the fields come from /api/fields, so a new searchable field needs no change here.
 */

/**
 * Levels the query builder may use: the backend accepts 6 levels of the filter tree (the root group is level 1), and the
 * library page (step 17) puts the builder's group one level down, under its own AND root with the title, the quick
 * filter and the other fixed conditions.
 */
export const MAX_DEPTH = 5;

let nextId = 1;

export function newGroup(op: GroupOp = 'AND', children: QueryNode[] = []): QueryGroup {
  return { kind: 'group', id: nextId++, op, children };
}

export function newCondition(field: FieldDef | null = null, cmp: Operator | null = null, values: string[] = []): QueryCondition {
  return { kind: 'condition', id: nextId++, field: field?.key ?? null, cmp: cmp ?? field?.operators[0] ?? null, values };
}

/** How many values an operator takes: none (field states), one, two (BETWEEN) or a list (IN). */
export type ValueShape = 'none' | 'single' | 'range' | 'list';

export function valueShape(op: Operator | null): ValueShape {
  switch (op) {
    case null:
    case 'HAS_VALUE':
    case 'IS_UNKNOWN':
    case 'IS_MISSING':
      return 'none';
    case 'BETWEEN':
      return 'range';
    case 'IN':
      return 'list';
    default:
      return 'single';
  }
}

/** The operator as the builder shows it, worded for the field's value type. */
export function operatorLabel(field: FieldDef, op: Operator): string {
  const type = field.valueType;
  if (type === 'MULTI') {
    const labels: Partial<Record<Operator, string>> = {
      EQ: 'has',
      NEQ: "doesn't have",
      IN: 'has any of',
      HAS_VALUE: 'has any',
      IS_MISSING: 'has none',
    };
    return labels[op] ?? op;
  }
  if (type === 'REFERENCE_LIST') {
    // step 20: a movie's directors, a series' creators
    const labels: Partial<Record<Operator, string>> = {
      IN: 'includes any of',
      HAS_VALUE: 'has any',
      IS_MISSING: 'has none',
    };
    return labels[op] ?? op;
  }
  if (type === 'REFERENCE') {
    const labels: Partial<Record<Operator, string>> = {
      EQ: 'is',
      NEQ: 'is not',
      IN: 'is one of',
      HAS_VALUE: 'has one',
      IS_MISSING: 'has none',
    };
    return labels[op] ?? op;
  }
  const dated = type === 'DATE';
  const labels: Record<Operator, string> = {
    EQ: 'is',
    NEQ: 'is not',
    LT: dated ? 'before' : 'less than',
    LTE: dated ? 'on or before' : 'at most',
    GT: dated ? 'after' : 'more than',
    GTE: dated ? 'on or after' : 'at least',
    BETWEEN: 'between',
    CONTAINS: 'contains',
    IN: 'is one of',
    HAS_VALUE: 'has a value',
    IS_UNKNOWN: 'is unknown',
    IS_MISSING: 'needs input',
  };
  return labels[op];
}

/** The field's label, with the entry type for fields that only apply to movies or series. */
export function fieldLabel(field: FieldDef): string {
  if (field.appliesTo === 'MOVIE') return `${field.label} (movies)`;
  if (field.appliesTo === 'SERIES') return `${field.label} (series)`;
  return field.label;
}

/** Keeps the values that still fit after the operator changed (e.g. the first value when switching to EQ). */
export function valuesFor(op: Operator | null, values: string[]): string[] {
  switch (valueShape(op)) {
    case 'none':
      return [];
    case 'single':
      return values.slice(0, 1);
    case 'range':
      return [values[0] ?? '', values[1] ?? ''];
    case 'list':
      return values.filter((v) => v.trim() !== '');
  }
}

/** One input text in the field's value type, or undefined if it isn't a valid value. */
export function convertValue(field: FieldDef, raw: string): string | number | boolean | undefined {
  const text = raw.trim();
  if (text === '') return undefined;
  switch (field.valueType) {
    case 'NUMBER':
    case 'DURATION': {
      const n = Number(text);
      return Number.isInteger(n) ? n : undefined;
    }
    case 'BOOLEAN':
      return text === 'true' ? true : text === 'false' ? false : undefined;
    case 'DATE':
      return /^\d{4}-\d{2}-\d{2}$/.test(text) ? text : undefined;
    case 'ENUM':
      return field.options.some((o) => o.value === text) ? text : undefined;
    default:
      return text;
  }
}

/** The condition's JSON value, or undefined if the condition is incomplete. */
function conditionValue(field: FieldDef, c: QueryCondition): SearchValue | null | undefined {
  const shape = valueShape(c.cmp);
  if (shape === 'none') return null;
  const converted = c.values.map((v) => convertValue(field, v));
  if (converted.some((v) => v === undefined)) return undefined;
  const values = converted as (string | number | boolean)[];
  if (shape === 'single') return values.length === 1 ? values[0] : undefined;
  if (shape === 'range') return values.length === 2 ? values : undefined;
  return values.length > 0 ? [...new Set(values)] : undefined;
}

/** Whether the condition has a field, an operator the field offers and every value it needs. */
export function isComplete(c: QueryCondition, fields: Map<string, FieldDef>): boolean {
  const field = c.field ? fields.get(c.field) : undefined;
  return !!field && !!c.cmp && field.operators.includes(c.cmp) && conditionValue(field, c) !== undefined;
}

/**
 * The filter tree for the request. Incomplete conditions and empty groups are left out (the backend treats empty
 * groups as no restriction anyway); null if nothing is left.
 */
export function toFilter(node: QueryNode, fields: Map<string, FieldDef>): FilterNode | null {
  return buildFilter(node, fields).filter;
}

/**
 * The filter tree plus, for every condition in it, its position in the request (`filter.children[1]`, as the backend
 * keys its errors) → the id of the condition on screen. The positions differ from the screen, because incomplete
 * conditions and empty groups are left out of the request.
 */
export interface BuiltFilter {
  filter: FilterNode | null;
  paths: Map<string, number>;
}

export function buildFilter(node: QueryNode, fields: Map<string, FieldDef>, rootPath = 'filter'): BuiltFilter {
  const paths = new Map<string, number>();
  return { filter: convert(node, fields, rootPath, paths), paths };
}

/** Registers a path only for a node that ends up in the request, so a left-out node never takes a position. */
function convert(node: QueryNode, fields: Map<string, FieldDef>, path: string, paths: Map<string, number>): FilterNode | null {
  if (node.kind === 'condition') {
    const field = node.field ? fields.get(node.field) : undefined;
    if (!field || !node.cmp || !field.operators.includes(node.cmp)) return null;
    const value = conditionValue(field, node);
    if (value === undefined) return null;
    paths.set(path, node.id);
    return value === null ? { field: field.key, cmp: node.cmp } : { field: field.key, cmp: node.cmp, value };
  }
  const children: FilterNode[] = [];
  for (const child of node.children) {
    const converted = convert(child, fields, `${path}.children[${children.length}]`, paths);
    if (converted !== null) children.push(converted);
  }
  return children.length === 0 ? null : { op: node.op, children };
}

/**
 * Splits the errors of a rejected search: `<path>.field|cmp|value` of a condition in `paths` goes to that condition's
 * id (several messages joined), everything else (sort orders, limits, a group's operator) stays as it is.
 */
export function splitSearchErrors(
  errors: Record<string, string>,
  paths: Map<string, number>,
): { byCondition: Record<number, string>; rest: Record<string, string> } {
  const byCondition: Record<number, string> = {};
  const rest: Record<string, string> = {};
  for (const [key, message] of Object.entries(errors)) {
    const match = /^(.*)\.(field|cmp|value)$/.exec(key);
    const id = match ? paths.get(match[1]) : undefined;
    if (id === undefined) {
      rest[key] = message;
    } else {
      byCondition[id] = byCondition[id] ? `${byCondition[id]}; ${message}` : message;
    }
  }
  return { byCondition, rest };
}

/** The number of incomplete conditions in the tree (shown as a hint; they are left out of the search). */
export function incompleteCount(node: QueryNode, fields: Map<string, FieldDef>): number {
  if (node.kind === 'condition') return isComplete(node, fields) ? 0 : 1;
  return node.children.reduce((n, c) => n + incompleteCount(c, fields), 0);
}

/** A copy of the group with the child at `index` replaced (or removed when `child` is null). */
export function withChild(group: QueryGroup, index: number, child: QueryNode | null): QueryGroup {
  const children = [...group.children];
  if (child === null) {
    children.splice(index, 1);
  } else {
    children[index] = child;
  }
  return { ...group, children };
}

/**
 * The editable query for a saved filter: the reverse of `toFilter`. A lone condition (or no filter) gets a top-level
 * group. Values become the text of the inputs; a field the session's list doesn't know stays in the condition and
 * shows up as incomplete.
 */
export function fromFilter(filter: FilterNode | undefined): QueryGroup {
  if (!filter) return newGroup('AND');
  const node = toQueryNode(filter);
  return node.kind === 'group' ? node : newGroup('AND', [node]);
}

function toQueryNode(node: FilterNode): QueryNode {
  if ('op' in node) return newGroup(node.op, node.children.map(toQueryNode));
  const raw = node.value;
  const values = raw === undefined ? [] : (Array.isArray(raw) ? raw : [raw]).map(String);
  return { kind: 'condition', id: nextId++, field: node.field, cmp: node.cmp, values };
}
