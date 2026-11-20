import { FULL_BUILD } from '../testing/build-variant';
import { HIDDEN_FIELD } from '../testing/test-entries';
import { ALL_FIELDS } from '../testing/test-fields';
import { isEntryOption } from './entry-options';

describe('isEntryOption', () => {
  it('no normal-mode field is an entry option', () => {
    expect(ALL_FIELDS.filter(isEntryOption)).toEqual([]);
  });

  it('the full-mode-only field is one in the full build only', () => {
    expect(isEntryOption(HIDDEN_FIELD)).toBe(FULL_BUILD);
  });
});
