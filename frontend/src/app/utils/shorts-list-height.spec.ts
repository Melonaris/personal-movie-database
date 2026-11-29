import {
  LIST_FIRST_HEIGHT,
  LIST_MIN_HEIGHT,
  SHORTS_LIST_HEIGHT_KEY,
  clampListHeight,
  readListHeight,
  writeListHeight,
} from './shorts-list-height';

describe('shorts-list-height', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('writes and reads one height for all entries', () => {
    expect(readListHeight()).toBeNull();
    writeListHeight(333.4);
    expect(localStorage.getItem(SHORTS_LIST_HEIGHT_KEY)).toBe('333');
    expect(readListHeight()).toBe(333);
  });

  it('ignores a stored value that is no height', () => {
    for (const bad of ['', 'tall', '-5', '0', 'NaN', 'Infinity']) {
      localStorage.setItem(SHORTS_LIST_HEIGHT_KEY, bad);
      expect(readListHeight()).toBeNull();
    }
  });

  it('survives a storage that cannot be read or written', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('full');
    });
    expect(readListHeight()).toBeNull();
    expect(() => writeListHeight(300)).not.toThrow();
  });

  it('clamps to at least 240 and at most just below the head', () => {
    expect(LIST_FIRST_HEIGHT).toBe(300);
    expect(clampListHeight(100, 518)).toBe(LIST_MIN_HEIGHT);
    expect(clampListHeight(300, 518)).toBe(300);
    expect(clampListHeight(900, 518)).toBe(518);
    // a dialog too small for the minimum still gets the minimum
    expect(clampListHeight(300, 200)).toBe(240);
  });
});
