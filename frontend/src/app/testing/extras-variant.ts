/**
 * Whether the specs run with the extras slots filled: `ng test` and `ng test --configuration full` use the stand-ins,
 * the third spec variant replaces this file (and every other file of those slots). Specs only; see
 * docs/architecture.md → "Frontend", the slots.
 */
export const EXTRAS_BUILD = false;
