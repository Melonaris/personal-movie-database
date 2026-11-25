import { readView, writeView } from './view-storage';

describe('view-storage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('writes and reads the list / card choice under the given key', () => {
    expect(readView('k')).toBeNull();
    writeView('k', 'cards');
    expect(localStorage.getItem('k')).toBe('cards');
    expect(readView('k')).toBe('cards');
    expect(readView('other')).toBeNull();
  });

  it('ignores any other stored value', () => {
    localStorage.setItem('k', 'grid');
    expect(readView('k')).toBeNull();
  });

  it('survives a storage that cannot be read or written', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('full');
    });
    expect(readView('k')).toBeNull();
    expect(() => writeView('k', 'list')).not.toThrow();
  });
});
