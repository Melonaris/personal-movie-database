/**
 * What the shorts dialog plays next (step 30, plan.md → Feature 22 "Playing"), as pure functions over the index of
 * the current short and the number of shorts.
 */

/** What happens when a YouTube video ends: play it again, play another, or stop. */
export type AfterEnd = { kind: 'replay' } | { kind: 'play'; index: number } | { kind: 'stop' };

/** Repeat on plays it again; repeat off plays the next and stops after the last. */
export function afterEnd(index: number, count: number, repeat: boolean): AfterEnd {
  if (repeat) {
    return { kind: 'replay' };
  }
  return index + 1 < count ? { kind: 'play', index: index + 1 } : { kind: 'stop' };
}

/** Up (-1) and down (+1), wrapping around; 0 for an empty list. */
export function step(index: number, count: number, delta: -1 | 1): number {
  if (count <= 0) {
    return 0;
  }
  return (((index + delta) % count) + count) % count;
}

/**
 * The current index after the short at `removed` was taken out (`count` is the new length): a short before the
 * current one moves it up; removing the current one plays the one that takes its place (the last when it was last).
 */
export function indexAfterRemove(current: number, removed: number, count: number): number {
  if (count <= 0) {
    return 0;
  }
  if (removed < current) {
    return current - 1;
  }
  return Math.min(current, count - 1);
}

/** The list with the item at `from` moved to `to` (both clamped). */
export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  const copy = [...list];
  if (from < 0 || from >= copy.length) {
    return copy;
  }
  const target = Math.max(0, Math.min(copy.length - 1, to));
  const [item] = copy.splice(from, 1);
  copy.splice(target, 0, item);
  return copy;
}

/** The current index after a move: it follows the current short. */
export function indexAfterMove(current: number, from: number, to: number): number {
  if (current === from) {
    return to;
  }
  if (from < current && to >= current) {
    return current - 1;
  }
  if (from > current && to <= current) {
    return current + 1;
  }
  return current;
}
