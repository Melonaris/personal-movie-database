import { prefersReducedMotion } from './motion';

describe('prefersReducedMotion', () => {
  const windowWith = (matches: boolean) => ({ matchMedia: () => ({ matches }) }) as unknown as Window;

  it('follows the media query of the given window', () => {
    expect(prefersReducedMotion(windowWith(true))).toBe(true);
    expect(prefersReducedMotion(windowWith(false))).toBe(false);
  });

  it('is false where the browser cannot tell', () => {
    expect(prefersReducedMotion(null)).toBe(false);
    expect(prefersReducedMotion({} as Window)).toBe(false);
  });
});
