/** Mirrors the backend's search DTOs (SearchRequest, FilterNode, SavedSearch), plus the editable query of the query builder. */
import { Operator } from './field.model';

export type GroupOp = 'AND' | 'OR';
export type SortDir = 'ASC' | 'DESC';

/** A JSON value of a condition: one value, `[from, to]` for BETWEEN, a list for IN. */
export type SearchValue = string | number | boolean | (string | number | boolean)[];

export interface FilterGroup {
  op: GroupOp;
  children: FilterNode[];
}

/** `value` is left out for HAS_VALUE / IS_UNKNOWN / IS_MISSING. */
export interface FilterCondition {
  field: string;
  cmp: Operator;
  value?: SearchValue;
}

/** One node of the filter tree; the backend tells them apart by their properties. */
export type FilterNode = FilterGroup | FilterCondition;

export interface SearchSort {
  field: string;
  dir: SortDir;
}

/** Body of POST /api/entries/search; every property is optional. */
export interface SearchRequest {
  filter?: FilterNode;
  sort?: SearchSort[];
  page?: number;
  size?: number;
}

/**
 * A condition as the query builder edits it. Values are kept as the text of the inputs (`values`: one for a single
 * value, two for BETWEEN, any number for IN) and converted to the field's type when the request is built
 * (utils/search-query.ts). A condition without field, operator or the values it needs is incomplete and left out.
 */
export interface QueryCondition {
  kind: 'condition';
  id: number;
  field: string | null;
  cmp: Operator | null;
  values: string[];
}

export interface QueryGroup {
  kind: 'group';
  id: number;
  op: GroupOp;
  children: QueryNode[];
}

export type QueryNode = QueryGroup | QueryCondition;

/** A saved search (GET /api/saved-searches): a name and the filter and sort to send to the search. */
export interface SavedSearch {
  id: string;
  name: string;
  filter?: FilterNode;
  sort?: SearchSort[];
}

/** Body of POST /api/saved-searches. */
export interface SavedSearchRequest {
  name: string;
  filter?: FilterNode;
  sort?: SearchSort[];
}
