/**
 * Which build the specs run against: `ng test` uses the normal stand-ins, `ng test --configuration full` replaces this
 * file (and every other `.full` file) by its full version. Specs only; see docs/architecture.md → "Normal and full
 * build".
 */
export const FULL_BUILD = false;
