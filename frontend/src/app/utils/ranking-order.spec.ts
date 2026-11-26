import {
  Slots,
  canTie,
  clickEntry,
  dropEntry,
  emptySlots,
  isComplete,
  isTiedWithPrevious,
  moveDown,
  moveUp,
  placeOf,
  placesOf,
  slotPlaces,
  toggleTie,
} from './ranking-order';

const ALL = ['a', 'b', 'c', 'd', 'e'];

function clicks(...ids: string[]): Slots {
  return ids.reduce((s, id) => clickEntry(s, id), emptySlots());
}

describe('ranking-order', () => {
  it('clicking in order fills the places from the top', () => {
    const slots = clicks('c', 'a', 'e', 'b', 'd');
    expect(slots).toEqual([['c'], ['a'], ['e'], ['b'], ['d']]);
    expect(isComplete(slots, ALL)).toBe(true);
    expect(placesOf(slots)).toEqual([
      { entry: 'c', place: 1 },
      { entry: 'a', place: 2 },
      { entry: 'e', place: 3 },
      { entry: 'b', place: 4 },
      { entry: 'd', place: 5 },
    ]);
  });

  it('clicking a placed entry takes it out and the entries after it move up', () => {
    const slots = clickEntry(clicks('a', 'b', 'c'), 'a');
    expect(slots).toEqual([['b'], ['c'], [], [], []]);
    expect(placeOf(slots, 'a')).toBeNull();
    expect(isComplete(slots, ALL)).toBe(false);
    // the next click goes to the next free place
    expect(clickEntry(slots, 'a')).toEqual([['b'], ['c'], ['a'], [], []]);
  });

  it('dropping onto a taken place ties, with competition numbering 1, 2, 2, 4, 5', () => {
    let slots = clicks('a', 'b');
    slots = dropEntry(slots, 'c', 1);
    slots = clickEntry(slots, 'd');
    slots = clickEntry(slots, 'e');
    expect(slots).toEqual([['a'], ['b', 'c'], ['d'], ['e'], []]);
    expect(slotPlaces(slots)).toEqual([1, 2, 4, 5, null]);
    expect(placesOf(slots)).toEqual([
      { entry: 'a', place: 1 },
      { entry: 'b', place: 2 },
      { entry: 'c', place: 2 },
      { entry: 'd', place: 4 },
      { entry: 'e', place: 5 },
    ]);
    expect(isComplete(slots, ALL)).toBe(true);
  });

  it('dropping onto an empty slot gives that place, and only the order of the filled slots counts', () => {
    let slots = dropEntry(emptySlots(), 'e', 4);
    expect(slots).toEqual([[], [], [], [], ['e']]);
    expect(placeOf(slots, 'e')).toBe(1);
    for (const id of ['a', 'b', 'c', 'd']) slots = clickEntry(slots, id);
    expect(slots).toEqual([['a'], ['b'], ['c'], ['d'], ['e']]);
    expect(placeOf(slots, 'e')).toBe(5);
  });

  it('dragging moves between places, ties, unties and goes back without a place', () => {
    let slots = clicks('a', 'b', 'c', 'd', 'e');
    // a onto b's place: a tie, and a's old place closes
    slots = dropEntry(slots, 'a', 1);
    expect(slots).toEqual([['b', 'a'], ['c'], ['d'], ['e'], []]);
    expect(placesOf(slots).map((p) => p.place)).toEqual([1, 1, 3, 4, 5]);
    // untie by dragging it away onto the empty slot
    slots = dropEntry(slots, 'a', 4);
    expect(slots).toEqual([['b'], ['c'], ['d'], ['e'], ['a']]);
    // back to the entries without a place
    slots = dropEntry(slots, 'c', null);
    expect(slots).toEqual([['b'], ['d'], ['e'], ['a'], []]);
    // onto its own slot or out of range: nothing changes
    expect(dropEntry(slots, 'b', 0)).toBe(slots);
    expect(dropEntry(slots, 'b', 7)).toBe(slots);
    expect(dropEntry(slots, 'c', null)).toBe(slots);
  });

  it('"same place as previous" ties with the place above and unties again', () => {
    let slots = clicks('a', 'b', 'c', 'd', 'e');
    expect(canTie(slots, 'a')).toBe(false);
    expect(toggleTie(slots, 'a')).toBe(slots);
    expect(canTie(slots, 'c')).toBe(true);
    slots = toggleTie(slots, 'c');
    expect(slots).toEqual([['a'], ['b', 'c'], ['d'], ['e'], []]);
    expect(isTiedWithPrevious(slots, 'c')).toBe(true);
    expect(isTiedWithPrevious(slots, 'b')).toBe(false);
    expect(placesOf(slots).map((p) => p.place)).toEqual([1, 2, 2, 4, 5]);
    // and again: c gets a place of its own right below b
    slots = toggleTie(slots, 'c');
    expect(slots).toEqual([['a'], ['b'], ['c'], ['d'], ['e']]);
    // a tie of three, all tied: 1, 1, 1, 4, 4
    slots = toggleTie(toggleTie(slots, 'b'), 'c');
    slots = toggleTie(slots, 'e');
    expect(placesOf(slots)).toEqual([
      { entry: 'a', place: 1 },
      { entry: 'b', place: 1 },
      { entry: 'c', place: 1 },
      { entry: 'd', place: 4 },
      { entry: 'e', place: 4 },
    ]);
    // an entry without a place can't tie
    expect(canTie(emptySlots(), 'a')).toBe(false);
  });

  it('the arrow keys move a placed entry past the place next to it', () => {
    let slots = clicks('a', 'b', 'c', 'd', 'e');
    slots = moveUp(slots, 'c');
    expect(slots).toEqual([['a'], ['c'], ['b'], ['d'], ['e']]);
    slots = moveDown(slots, 'a');
    expect(slots).toEqual([['c'], ['a'], ['b'], ['d'], ['e']]);
    expect(moveUp(slots, 'c')).toBe(slots);
    expect(moveDown(slots, 'e')).toBe(slots);
    expect(moveUp(emptySlots(), 'a')).toEqual(emptySlots());
  });

  it('an arrow key takes a tied entry out of its tie, just above or below it', () => {
    const tied = dropEntry(clicks('a', 'b', 'd', 'e'), 'c', 1);
    expect(tied).toEqual([['a'], ['b', 'c'], ['d'], ['e'], []]);
    expect(moveUp(tied, 'c')).toEqual([['a'], ['c'], ['b'], ['d'], ['e']]);
    expect(moveDown(tied, 'c')).toEqual([['a'], ['b'], ['c'], ['d'], ['e']]);
    // a tied entry with a gap above it
    const gap: Slots = [[], ['a', 'b'], ['c'], ['d'], ['e']];
    expect(moveUp(gap, 'b')).toEqual([['b'], ['a'], ['c'], ['d'], ['e']]);
    // an alone entry swaps across a gap
    const apart: Slots = [['a'], [], ['b'], [], []];
    expect(moveUp(apart, 'b')).toEqual([['b'], [], ['a'], [], []]);
  });
});
