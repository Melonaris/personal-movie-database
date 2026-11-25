/** One piece of a text for a search highlight: `mark` is a match of the search text (ignoring case). */
export interface TextPart {
  text: string;
  mark: boolean;
}

/**
 * The text cut into the matches of the search text (ignoring case, every match) and the rest, in order, so a template
 * can wrap the matches in `<mark>` (step 22: the Actors page's names). A blank search gives the whole text as one plain
 * part.
 */
export function highlightParts(text: string, search: string): TextPart[] {
  const needle = search.trim().toLowerCase();
  if (!needle) return [{ text, mark: false }];
  const lower = text.toLowerCase();
  // a letter whose lower case is longer ("İ") would shift the positions: no highlight then
  if (lower.length !== text.length) return [{ text, mark: false }];
  const parts: TextPart[] = [];
  let from = 0;
  for (let at = lower.indexOf(needle); at >= 0; at = lower.indexOf(needle, from)) {
    if (at > from) parts.push({ text: text.slice(from, at), mark: false });
    parts.push({ text: text.slice(at, at + needle.length), mark: true });
    from = at + needle.length;
  }
  if (from < text.length) parts.push({ text: text.slice(from), mark: false });
  return parts.length ? parts : [{ text, mark: false }];
}
