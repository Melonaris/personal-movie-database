/** A section of a version (`Added`, `Changed`, `Fixed`, ...) with its entries. */
export interface ChangelogSection {
  title: string;
  items: string[];
}

/** One released version of `GET /api/changelog` (`1.4.0`); `date` is empty when the changelog names none. */
export interface ChangelogVersion {
  version: string;
  date: string;
  sections: ChangelogSection[];
}
