/** The two kinds of company the Studios & Networks page lists: TMDB's production companies and a series' networks. */
export type CompanyKind = 'studio' | 'network';

/** A studio or network as the page lists it (and the library filters by it). */
export interface CompanyRef {
  id: string;
  name: string;
}

/**
 * One row of the Studios & Networks page: the studio or network and the number of live entries the session can see
 * that carry it. Full-build responses carry more on the label; the shared code never reads it (see
 * utils/company-options).
 */
export interface CompanyListItem {
  label: CompanyRef;
  entryCount: number;
}

/** The page's sort orders: the name (default) or the entry count. */
export type CompanySort = 'name' | 'entries';

/** The request of the page: the name text (blank = none) and the sort (name by default). */
export interface CompaniesRequest {
  q?: string;
  sort?: CompanySort;
}
