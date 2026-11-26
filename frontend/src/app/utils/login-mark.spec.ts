import { LOGIN_MARK_KEY, markLogin, takeLoginMark } from './login-mark';

describe('login-mark', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  it('a marked login is taken once', () => {
    expect(takeLoginMark()).toBe(false);
    markLogin();
    expect(sessionStorage.getItem(LOGIN_MARK_KEY)).toBe('1');
    expect(takeLoginMark()).toBe(true);
    expect(takeLoginMark()).toBe(false);
  });

  it('a storage that cannot be used means no mark', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    expect(() => markLogin()).not.toThrow();
    expect(takeLoginMark()).toBe(false);
  });
});
