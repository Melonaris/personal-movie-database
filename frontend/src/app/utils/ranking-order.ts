import { RoundPlace } from '../models/ranking.model';

/**
 * The order of a ranking round on screen (step 23.7, ranking-spec 16.2): five place slots, best first. A slot holds the
 * ids put there, more than one being a tie, side by side in the order they came. Slots may stay empty in between (an
 * entry dragged straight onto the last place); only the order of the filled slots counts. Pure functions on immutable
 * arrays; every change returns new slots.
 */
export type Slots = readonly (readonly string[])[];

export const SLOT_COUNT = 5;

export function emptySlots(): Slots {
  return Array.from({ length: SLOT_COUNT }, () => []);
}

/** The slot holding `id`, or -1 when it has no place yet. */
export function slotOf(slots: Slots, id: string): number {
  return slots.findIndex((s) => s.includes(id));
}

/**
 * The place of each slot in competition numbering (ranking-spec 6.1): a filled slot's place is one more than the
 * number of entries in the filled slots above it (1, 2, 2, 4, 5); an empty slot has none.
 */
export function slotPlaces(slots: Slots): (number | null)[] {
  let next = 1;
  return slots.map((s) => {
    if (s.length === 0) return null;
    const place = next;
    next += s.length;
    return place;
  });
}

/** The place of `id`, or `null` when it has none. */
export function placeOf(slots: Slots, id: string): number | null {
  const slot = slotOf(slots, id);
  return slot < 0 ? null : slotPlaces(slots)[slot];
}

/** Every one of `ids` has a place. */
export function isComplete(slots: Slots, ids: readonly string[]): boolean {
  return ids.length > 0 && ids.every((id) => slotOf(slots, id) >= 0);
}

/** The places to send, best first. */
export function placesOf(slots: Slots): RoundPlace[] {
  const places = slotPlaces(slots);
  return slots.flatMap((s, i) => s.map((entry) => ({ entry, place: places[i] as number })));
}

/** `id` shares its slot with an entry before it (its "same place as previous" is on). */
export function isTiedWithPrevious(slots: Slots, id: string): boolean {
  const slot = slotOf(slots, id);
  return slot >= 0 && slots[slot].indexOf(id) > 0;
}

/** "Same place as previous" does something for `id`: it is tied (untie), or a filled slot is above it (tie). */
export function canTie(slots: Slots, id: string): boolean {
  const slot = slotOf(slots, id);
  return slot >= 0 && (isTiedWithPrevious(slots, id) || filledAbove(slots, slot) >= 0);
}

/**
 * Click in order: an entry without a place goes to the first empty slot (the next free place); an entry with a place
 * is taken back out, and when that empties its slot, the slots after it move up.
 */
export function clickEntry(slots: Slots, id: string): Slots {
  if (slotOf(slots, id) >= 0) return takeOut(slots, id);
  const free = slots.findIndex((s) => s.length === 0);
  return free < 0 ? slots : withSlot(slots, free, [id]);
}

/**
 * Drag and drop: `target` is a slot index, or `null` for the entries without a place. Dropping onto a taken slot puts
 * the entry next to the ones there (a tie); onto an empty slot gives it that place. When the move empties the slot it
 * came from, the slots after that one move up.
 */
export function dropEntry(slots: Slots, id: string, target: number | null): Slots {
  const from = slotOf(slots, id);
  if (target === null) return from < 0 ? slots : takeOut(slots, id);
  if (from === target || target < 0 || target >= slots.length) return slots;
  const moved = slots.map((s, i) =>
    i === from ? s.filter((x) => x !== id) : i === target ? [...s, id] : s,
  );
  return from >= 0 && moved[from].length === 0 ? closeGap(moved, from) : moved;
}

/**
 * "Same place as previous", a toggle. Off: the entry joins the nearest filled slot above it (when that empties its
 * own slot, the slots after it move up). On: it leaves its tie for a place of its own right below.
 */
export function toggleTie(slots: Slots, id: string): Slots {
  const slot = slotOf(slots, id);
  if (slot < 0) return slots;
  if (isTiedWithPrevious(slots, id)) return splitOff(slots, id, slot + 1);
  const above = filledAbove(slots, slot);
  return above < 0 ? slots : dropEntry(slots, id, above);
}

/**
 * The keyboard's up arrow: a tied entry leaves its tie for a place of its own just above it; an entry alone on its
 * place swaps with the nearest filled slot above it. Nothing happens at the top or without a place.
 */
export function moveUp(slots: Slots, id: string): Slots {
  const slot = slotOf(slots, id);
  if (slot < 0) return slots;
  if (slots[slot].length > 1) return splitOff(slots, id, slot);
  const above = filledAbove(slots, slot);
  return above < 0 ? slots : swap(slots, above, slot);
}

/** The keyboard's down arrow, the mirror of `moveUp`. */
export function moveDown(slots: Slots, id: string): Slots {
  const slot = slotOf(slots, id);
  if (slot < 0) return slots;
  if (slots[slot].length > 1) return splitOff(slots, id, slot + 1);
  const below = slots.findIndex((s, i) => i > slot && s.length > 0);
  return below < 0 ? slots : swap(slots, slot, below);
}

function filledAbove(slots: Slots, slot: number): number {
  for (let i = slot - 1; i >= 0; i--) {
    if (slots[i].length > 0) return i;
  }
  return -1;
}

function withSlot(slots: Slots, index: number, ids: readonly string[]): Slots {
  return slots.map((s, i) => (i === index ? ids : s));
}

function swap(slots: Slots, a: number, b: number): Slots {
  return slots.map((s, i) => (i === a ? slots[b] : i === b ? slots[a] : s));
}

function takeOut(slots: Slots, id: string): Slots {
  const slot = slotOf(slots, id);
  const left = slots[slot].filter((x) => x !== id);
  return left.length === 0 ? closeGap(slots, slot) : withSlot(slots, slot, left);
}

/** Removes the empty slot `index`; the slots after it move up and an empty one is added at the end. */
function closeGap(slots: Slots, index: number): Slots {
  return [...slots.slice(0, index), ...slots.slice(index + 1), []];
}

/**
 * Takes `id` out of its tie into a new slot at `index` (before the others or right after them), then drops the last
 * empty slot so there are five again. A tie leaves at least one slot empty, so there always is one.
 */
function splitOff(slots: Slots, id: string, index: number): Slots {
  const without = slots.map((s) => s.filter((x) => x !== id));
  const inserted = [...without.slice(0, index), [id], ...without.slice(index)];
  const lastEmpty = inserted.map((s) => s.length).lastIndexOf(0);
  return inserted.filter((_, i) => i !== lastEmpty);
}
