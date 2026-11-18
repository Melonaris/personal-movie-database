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
  const { version, entries } = parsed as { version?: unknown; entries: unknown[] };
  return { file: typeof version === 'number' ? { version, entries } : { entries } };
}
