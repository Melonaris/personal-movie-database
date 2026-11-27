import { ExportFile } from '../models/backup.model';

/**
 * Reads the text of an export file. The result is `{ file }` when it is JSON with a list of `entries`, else
 * `{ error }` with a message for the user. The entries themselves are not looked at: the backend checks them.
 */
export function parseExportFile(text: string): { file: ExportFile } | { error: string } {
  let parsed: unknown;
  try {
    parsed = JSON.parse(text);
  } catch {
    return { error: 'This file is not valid JSON.' };
  }
  if (typeof parsed !== 'object' || parsed === null || !Array.isArray((parsed as { entries?: unknown }).entries)) {
    return { error: 'This file is not an export file: it has no list of entries.' };
  }
  const { version, people, composers, filmmakers, entries, rounds, collections } = parsed as {
    version?: unknown;
    people?: unknown;
    composers?: unknown;
    filmmakers?: unknown;
    entries: unknown[];
    rounds?: unknown;
    collections?: unknown;
  };
  const file: ExportFile = { entries };
  if (typeof version === 'number') {
    file.version = version;
  }
  // the actors of a version 2 file (step 13), sent back as they are
  if (Array.isArray(people)) {
    file.people = people;
  }
  // the composers of a version 3 file (step 15), sent back as they are
  if (Array.isArray(composers)) {
    file.composers = composers;
  }
  // the directors and creators of a version 5 file (step 20), sent back as they are
  if (Array.isArray(filmmakers)) {
    file.filmmakers = filmmakers;
  }
  // the ranking rounds of a version 7 file (step 23.6), sent back as they are
  if (Array.isArray(rounds)) {
    file.rounds = rounds;
  }
  // the collections of a version 9 file (step 28), sent back as they are
  if (Array.isArray(collections)) {
    file.collections = collections;
  }
  return { file };
}
