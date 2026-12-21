import { LAST_VISIT_KEY, takeFirstVisitToday } from './daily-visit';

describe('daily-visit', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('is true once a day', () => {
    expect(takeFirstVisitToday('2026-12-21')).toBe(true);
    expect(localStorage.getItem(LAST_VISIT_KEY)).toBe('2026-12-21');
    expect(takeFirstVisitToday('2026-12-21')).toBe(false);
    expect(takeFirstVisitToday('2026-12-22')).toBe(true);
    expect(takeFirstVisitToday('2026-12-22')).toBe(false);
  });

  it('a storage that cannot be read or written means no first visit', () => {
    const blocked = () => {
      throw new Error('blocked');
    };
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(blocked);
    expect(takeFirstVisitToday()).toBe(false);
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(blocked);
    expect(takeFirstVisitToday()).toBe(false);
  });
});
