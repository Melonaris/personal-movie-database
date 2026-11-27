/**
 * Fuzzy matching for the entry page's tag adder (step 26, plan.md → Feature 18 "Tags"): the query's letters must
 * appear in the text in order (a subsequence, ignoring case); the best placement is scored by consecutive letters and
 * letters at the start of the text or of a word, so "sf" finds "sci-fi" and "com" ranks "Comedy" before "sitcom".
 */

/** A match: its score (higher is better) and the positions of the matched letters in the text, ascending. */
export interface FuzzyMatch {
  score: number;
  indices: number[];
}

/** Every matched letter. */
const LETTER = 1;
/** A letter right after the previous matched one. */
const CONSECUTIVE = 5;
/** The text's first letter. */
const TEXT_START = 8;
/** The first letter of a word (after a space, a hyphen or another non-letter). */
const WORD_START = 4;

/**
 * Matches `query` against `text`, ignoring case and the query's surrounding spaces; null when the query's letters are
 * not all in the text in order. An empty query matches everything with score 0 and nothing highlighted. Of all
 * placements of the letters the one with the highest score wins (a small dynamic programme: tags are short).
 */
export function fuzzyMatch(query: string, text: string): FuzzyMatch | null {
  // lower case per character, so the positions stay those of `text` (some letters grow when lowered)
  const q = query.trim().split('').map((c) => c.toLowerCase());
  const t = text.split('').map((c) => c.toLowerCase());
  if (q.length === 0) return { score: 0, indices: [] };
  if (q.length > t.length) return null;
  const n = t.length;
  // best[i][j]: the best score of q[0..i] with q[i] placed on t[j]; from[i][j]: where q[i - 1] was then
  let best: number[] = new Array<number>(n).fill(-Infinity);
  const from: number[][] = [];
  for (let j = 0; j < n; j++) {
    if (t[j] === q[0]) best[j] = letterScore(t, j);
  }
  from.push(new Array<number>(n).fill(-1));
  for (let i = 1; i < q.length; i++) {
    const next = new Array<number>(n).fill(-Infinity);
    const back = new Array<number>(n).fill(-1);
    // the best earlier placement that is not directly before j (a gap), carried along as j grows
    let gapBest = -Infinity;
    let gapAt = -1;
    for (let j = 1; j < n; j++) {
      if (j >= 2 && best[j - 2] > gapBest) {
        gapBest = best[j - 2];
        gapAt = j - 2;
      }
      if (t[j] !== q[i]) continue;
      const adjacent = best[j - 1] + CONSECUTIVE;
      const score = letterScore(t, j);
      if (adjacent >= gapBest && best[j - 1] > -Infinity) {
        next[j] = adjacent + score;
        back[j] = j - 1;
      } else if (gapBest > -Infinity) {
        next[j] = gapBest + score;
        back[j] = gapAt;
      }
    }
    best = next;
    from.push(back);
  }
  let end = -1;
  for (let j = 0; j < n; j++) {
    if (best[j] > -Infinity && (end < 0 || best[j] > best[end])) end = j;
  }
  if (end < 0) return null;
  const indices: number[] = [];
  for (let i = q.length - 1, j = end; i >= 0; i--) {
    indices.unshift(j);
    j = from[i][j];
  }
  return { score: best[end], indices };
}

function letterScore(t: readonly string[], j: number): number {
  if (j === 0) return LETTER + TEXT_START;
  return /[\p{L}\p{N}]/u.test(t[j - 1]) ? LETTER : LETTER + WORD_START;
}

/** An item that matched, with its match. */
export interface FuzzyResult<T> {
  item: T;
  match: FuzzyMatch;
}

/**
 * The items whose name matches `query`, best first (then the shorter name, then by name), at most `limit`. With an
 * empty query, the first `limit` items in their order.
 */
export function fuzzyFilter<T>(query: string, items: readonly T[], name: (item: T) => string, limit: number): FuzzyResult<T>[] {
  const results: FuzzyResult<T>[] = [];
  for (const item of items) {
    const match = fuzzyMatch(query, name(item));
    if (match) results.push({ item, match });
  }
  if (query.trim() !== '') {
    results.sort(
      (a, b) =>
        b.match.score - a.match.score ||
        name(a.item).length - name(b.item).length ||
        name(a.item).localeCompare(name(b.item)),
    );
  }
  return results.slice(0, Math.max(0, limit));
}

/** A piece of a text for highlighting: plain, or matched letters. */
export interface TextPart {
  text: string;
  matched: boolean;
}

/** Splits `text` into runs of matched and plain letters (`indices` as {@link FuzzyMatch} gives them). */
export function highlightParts(text: string, indices: readonly number[]): TextPart[] {
  const hit = new Set(indices);
  const parts: TextPart[] = [];
  for (let j = 0; j < text.length; j++) {
    const matched = hit.has(j);
    const last = parts[parts.length - 1];
    if (last && last.matched === matched) last.text += text[j];
    else parts.push({ text: text[j], matched });
  }
  return parts;
}
