import { fullDate, localDate, localDay } from './dates';

describe('localDate', () => {
  afterEach(() => vi.useRealTimers());

  // Local midnight + 30 minutes and 23:30 local: in any zone other than UTC, one of them falls on another UTC day.
  const justAfterMidnight = new Date(2026, 0, 2, 0, 30);
  const justBeforeMidnight = new Date(2026, 0, 2, 23, 30);

  it("is the user's calendar day, not the UTC day", () => {
    expect(localDate(justAfterMidnight)).toBe('2026-01-02');
    expect(localDate(justBeforeMidnight)).toBe('2026-01-02');
    expect(localDate(new Date(2026, 8, 9, 12))).toBe('2026-09-09');
  });

  it('defaults to now', () => {
    vi.setSystemTime(justAfterMidnight);
    expect(localDate()).toBe('2026-01-02');
  });
});

describe('localDay', () => {
  it('is the local calendar day of an instant', () => {
    expect(localDay(new Date(2026, 0, 2, 0, 30).toISOString())).toBe('2026-01-02');
    expect(localDay(new Date(2026, 0, 2, 23, 30).toISOString())).toBe('2026-01-02');
  });

  it('is empty without an instant', () => {
    expect(localDay(undefined)).toBe('');
    expect(localDay('')).toBe('');
  });
});

describe('fullDate', () => {
  it('writes the day in full, without moving it', () => {
    expect(fullDate('1995-12-15')).toBe('15 December 1995');
    expect(fullDate('2008-01-01')).toBe('1 January 2008');
  });

  it('leaves anything else as it is', () => {
    expect(fullDate('1995')).toBe('1995');
    expect(fullDate('1995-13-01')).toBe('1995-13-01');
  });
});
