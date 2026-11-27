import { CompaniesRequest, CompanyKind, CompanySort } from '../models/company.model';
import { DEFAULT_STATE, ParamSource, toLibraryParams } from './library-query';

/**
 * The Studios & Networks page's state: which list (studios or networks), the name text and the sort, both ways between
 * the URL's query parameters and the state, and the request. Pure functions, like `utils/genres-query.ts`.
 *
 * URL: `/studios?kind=networks&q=&sort=entries`; defaults (studios, no text, `sort=name`) are not written.
 */
export interface CompaniesState {
  kind: CompanyKind;
  /** The name text as typed. */
  q: string;
  sort: CompanySort;
}

export const DEFAULT_COMPANIES_STATE: CompaniesState = { kind: 'studio', q: '', sort: 'name' };

/** The longest name text sent (like the library's title). */
export const MAX_COMPANY_TEXT = 200;

/** The state of the URL's query parameters; an unreadable kind or sort is the default. */
export function parseCompaniesParams(params: ParamSource): CompaniesState {
  const q = params.get('q');
  return {
    kind: params.get('kind') === 'networks' ? 'network' : 'studio',
    q: q !== null && q.trim() !== '' ? q : '',
    sort: params.get('sort') === 'entries' ? 'entries' : 'name',
  };
}

/** The query parameters for a state: defaults are left out. */
export function toCompaniesParams(state: CompaniesState): Record<string, string> {
  const params: Record<string, string> = {};
  if (state.kind === 'network') params['kind'] = 'networks';
  const q = state.q.trim();
  if (q) params['q'] = q;
  if (state.sort !== 'name') params['sort'] = state.sort;
  return params;
}

/** The request of a state (the kind picks the endpoint, see `CompanyService`). */
export function companiesRequest(state: CompaniesState): CompaniesRequest {
  const q = state.q.trim().slice(0, MAX_COMPANY_TEXT);
  return { ...(q ? { q } : {}), ...(state.sort !== 'name' ? { sort: state.sort } : {}) };
}

/** "23 studios", "1 network". */
export function companyCountText(kind: CompanyKind, count: number): string {
  return count === 1 ? `1 ${kind}` : `${count} ${kind}s`;
}

/** "12 entries", "1 entry" (the card's count). */
export function companyEntriesText(count: number): string {
  return count === 1 ? '1 entry' : `${count} entries`;
}

/** The library's query parameters for "entries with this studio (or network)": the `studio` / `network` IN [name] filter. */
export function companyLibraryParams(kind: CompanyKind, name: string): Record<string, string> {
  return toLibraryParams({ ...DEFAULT_STATE, adv: { field: kind, cmp: 'IN', value: [name] } });
}
