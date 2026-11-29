import { afterEnd, indexAfterMove, indexAfterRemove, moveItem, step } from './shorts-queue';

describe('shorts queue', () => {
  it('after a video ends: repeat plays it again, else the next, and stops after the last', () => {
    expect(afterEnd(0, 3, true)).toEqual({ kind: 'replay' });
    expect(afterEnd(2, 3, true)).toEqual({ kind: 'replay' });
    expect(afterEnd(0, 3, false)).toEqual({ kind: 'play', index: 1 });
    expect(afterEnd(1, 3, false)).toEqual({ kind: 'play', index: 2 });
    expect(afterEnd(2, 3, false)).toEqual({ kind: 'stop' });
    expect(afterEnd(0, 1, false)).toEqual({ kind: 'stop' });
  });

  it('up and down wrap around', () => {
    expect(step(0, 3, 1)).toBe(1);
    expect(step(2, 3, 1)).toBe(0);
    expect(step(0, 3, -1)).toBe(2);
    expect(step(1, 3, -1)).toBe(0);
    expect(step(0, 1, 1)).toBe(0);
    expect(step(0, 0, 1)).toBe(0);
  });

  it('removing a short keeps the current one, or plays the one taking its place', () => {
    // removed before the current one
    expect(indexAfterRemove(2, 0, 3)).toBe(1);
    // the current one: the next takes its place
    expect(indexAfterRemove(1, 1, 3)).toBe(1);
    // the current last one: the new last
    expect(indexAfterRemove(3, 3, 3)).toBe(2);
    // after the current one
    expect(indexAfterRemove(1, 2, 3)).toBe(1);
    expect(indexAfterRemove(0, 0, 0)).toBe(0);
  });

  it('moves an item and follows the current one', () => {
    expect(moveItem(['a', 'b', 'c'], 0, 1)).toEqual(['b', 'a', 'c']);
    expect(moveItem(['a', 'b', 'c'], 2, 0)).toEqual(['c', 'a', 'b']);
    expect(moveItem(['a', 'b', 'c'], 2, 9)).toEqual(['a', 'b', 'c']);
    expect(moveItem(['a', 'b', 'c'], 5, 0)).toEqual(['a', 'b', 'c']);
    expect(indexAfterMove(1, 1, 0)).toBe(0);
    expect(indexAfterMove(1, 0, 1)).toBe(0);
    expect(indexAfterMove(1, 2, 0)).toBe(2);
    expect(indexAfterMove(1, 2, 1)).toBe(2);
    expect(indexAfterMove(0, 1, 2)).toBe(0);
  });
});
