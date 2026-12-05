import { DEV_VERSION, versionLabel } from './app-info';

describe('versionLabel', () => {
  it('puts a "v" before a number only', () => {
    expect(versionLabel('1.4.0')).toBe('v1.4.0');
    expect(versionLabel(DEV_VERSION)).toBe('development-SNAPSHOT');
  });
});
