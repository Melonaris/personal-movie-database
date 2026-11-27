import { FULL_BUILD } from '../testing/build-variant';
import { FULL_FIELDS, HIDDEN_FIELD, NORMAL_FIELDS, fullEntry, normalEntry } from '../testing/test-entries';
import { ALL_FIELDS } from '../testing/test-fields';
import { entryMenuOptions, isEntryOption } from './entry-options';

describe('isEntryOption', () => {
  it('no normal-mode field is an entry option', () => {
    expect(ALL_FIELDS.filter(isEntryOption)).toEqual([]);
  });

  it('the full-mode-only field is one in the full build only', () => {
    expect(isEntryOption(HIDDEN_FIELD)).toBe(FULL_BUILD);
  });
});

describe('entryMenuOptions (step 26)', () => {
  it('a normal session gets no extra menu item', () => {
    expect(entryMenuOptions(NORMAL_FIELDS, normalEntry('e1', 'Heat'))).toEqual([]);
  });

  it.runIf(!FULL_BUILD)('the normal build offers none, even for full-mode data', () => {
    expect(entryMenuOptions(FULL_FIELDS, fullEntry('e1', 'Heat', true))).toEqual([]);
  });

  it.runIf(FULL_BUILD)('the full build offers the Hidden item, starting from the entry, saving the other value', () => {
    expect(entryMenuOptions(FULL_FIELDS, fullEntry('e1', 'Heat', true))).toEqual([
      { label: 'Hidden', checked: true, change: { hidden: false } },
    ]);
    expect(entryMenuOptions(FULL_FIELDS, fullEntry('e1', 'Heat', false))).toEqual([
      { label: 'Hidden', checked: false, change: { hidden: true } },
    ]);
  });
});
