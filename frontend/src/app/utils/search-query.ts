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

/** Levels of the filter tree the backend accepts (the root group is level 1). */
export const MAX_DEPTH = 6;

let nextId = 1;

export function newGroup(op: GroupOp = 'AND', children: QueryNode[] = []): QueryGroup {
  return { kind: 'group', id: nextId++, op, children };
}

export function newCondition(field: FieldDef | null = null, cmp: Operator | null = null, values: string[] = []): QueryCondition {
  return { kind: 'condition', id: nextId++, field: field?.key ?? null, cmp: cmp ?? field?.operators[0] ?? null, values };
}

/** The quick title search: a case-insensitive "title contains" condition. */
export function titleContains(text: string): QueryCondition {
  return { kind: 'condition', id: nextId++, field: 'title', cmp: 'CONTAINS', values: [text.trim()] };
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
  if (node.kind === 'condition') {
    const field = node.field ? fields.get(node.field) : undefined;
    if (!field || !node.cmp || !field.operators.includes(node.cmp)) return null;
    const value = conditionValue(field, node);
    if (value === undefined) return null;
    return value === null ? { field: field.key, cmp: node.cmp } : { field: field.key, cmp: node.cmp, value };
  }
  const children = node.children.map((c) => toFilter(c, fields)).filter((c): c is FilterNode => c !== null);
  return children.length === 0 ? null : { op: node.op, children };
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
