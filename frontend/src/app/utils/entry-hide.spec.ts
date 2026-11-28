import { HttpErrorResponse } from '@angular/common/http';
import { FULL_BUILD } from '../testing/build-variant';
import { HideConflict, hideConflictLine, hideConflictOf } from './entry-hide';

const body = { errors: { hidden: 'is in collections that are not hidden' }, collections: [{ id: 'c1', name: 'Marvel' }] };
const refusal = (status: number, error: unknown = body) => new HttpErrorResponse({ status, error });

describe('entry-hide', () => {
  it.runIf(!FULL_BUILD)('the normal build finds no refusal, whatever the error', () => {
    expect(hideConflictOf(refusal(409))).toBeNull();
    expect(hideConflictLine('Heat', { collections: [], retry: {} })).toBe('');
  });

  describe.runIf(FULL_BUILD)('full build', () => {
    it('reads a 409 with its collections and the parameter that sends the change again', () => {
      expect(hideConflictOf(refusal(409))).toEqual({
        collections: [{ id: 'c1', name: 'Marvel' }],
        retry: { forceHidden: 'true' },
      });
    });

    it('is null for another status, another error or a body without the collections', () => {
      expect(hideConflictOf(refusal(400))).toBeNull();
      expect(hideConflictOf(new Error('x'))).toBeNull();
      expect(hideConflictOf(refusal(409, { errors: { name: 'is taken' } }))).toBeNull();
      expect(hideConflictOf(refusal(409, null))).toBeNull();
    });

    it('drops malformed collection entries', () => {
      const c = hideConflictOf(refusal(409, { collections: [{ id: 'c1', name: 'A' }, { id: 3 }, null] }));
      expect(c?.collections).toEqual([{ id: 'c1', name: 'A' }]);
    });

    it('the task line names the entry and the collections with their count', () => {
      const one: HideConflict = { collections: [{ id: 'c1', name: 'Marvel' }], retry: {} };
      expect(hideConflictLine('Thor', one)).toContain('"Thor" is in 1 collection that is not hidden: Marvel.');
      const two: HideConflict = { collections: [...one.collections, { id: 'c2', name: 'Phase 1' }], retry: {} };
      expect(hideConflictLine('Thor', two)).toContain('is in 2 collections that are not hidden: Marvel, Phase 1.');
    });
  });
});
