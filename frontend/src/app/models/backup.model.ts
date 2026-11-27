/** Mirrors the backend export and import DTOs (GET /api/export, POST /api/import/preview, POST /api/import). */
import { SimilarEntry } from './tmdb.model';

/**
 * An export file as the import takes it. The page never looks into the entries (they are in the backend's shape and
 * the session's mode); it only checks that the file has a list of them and sends it back as it is.
 */
export interface ExportFile {
  version?: number;
  /** The actors of a version 2 file (step 13); the roles in the entries refer to them. */
  people?: unknown[];
  /** The composers of a version 3 file (step 15); the entries' `composer` refers to them. */
  composers?: unknown[];
  /** The directors and creators of a version 5 file (step 20); the entries' `directors` / `creators` refer to them. */
  filmmakers?: unknown[];
  entries: unknown[];
  /** The ranking rounds of a version 7 file (step 23.6); they name the entries by their `id`. */
  rounds?: unknown[];
  /** The collections of a version 9 file (step 28); they name each other and the entries by their `id`. */
  collections?: unknown[];
}

/** The entry of the file at `index` and the existing entries it resembles (same TMDB id or similar title). */
export interface ImportDuplicate {
  index: number;
  title: string;
  matches: SimilarEntry[];
}

/** What an import would do: the counts of the file and its likely duplicates. */
export interface ImportPreview {
  entries: number;
  movies: number;
  series: number;
  watchEvents: number;
  watchthroughs: number;
  /** How many collections the import creates (step 28; those left without a member are not counted). */
  collections: number;
  duplicates: ImportDuplicate[];
}

export interface ImportResult {
  imported: number;
  skipped: number;
}
