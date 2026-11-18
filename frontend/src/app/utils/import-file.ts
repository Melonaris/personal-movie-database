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

/** The messages of an API error body `{ errors: { key: message } }`, as "key: message" lines (none if it has none). */
export function apiErrorLines(error: unknown, limit = 10): string[] {
  const errors = (error as { error?: { errors?: Record<string, string> } } | null)?.error?.errors;
  if (!errors || typeof errors !== 'object') return [];
  const lines = Object.entries(errors).map(([key, message]) => `${key}: ${message}`);
  return lines.length > limit ? [...lines.slice(0, limit), `and ${lines.length - limit} more`] : lines;
}
