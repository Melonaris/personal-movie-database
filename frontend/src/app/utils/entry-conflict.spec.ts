import { HttpErrorResponse } from '@angular/common/http';
import { FULL_BUILD } from '../testing/build-variant';
import { SaveConflict, conflictLine, conflictOf } from './entry-conflict';

const body = { errors: { hidden: 'is in collections that are not hidden' }, collections: [{ id: 'c1', name: 'Marvel' }] };
const refusal = (status: number, error: unknown = body) => new HttpErrorResponse({ status, error });

describe('entry-conflict', () => {
  it.runIf(!FULL_BUILD)('the normal build finds no refusal, whatever the error', () => {
    expect(conflictOf(refusal(409))).toBeNull();
    expect(conflictLine('Heat', { collections: [], retry: {} })).toBe('');
  });

  describe.runIf(FULL_BUILD)('full build', () => {
    it('reads a 409 with its collections and the parameter that sends the change again', () => {
      expect(conflictOf(refusal(409))).toEqual({
        collections: [{ id: 'c1', name: 'Marvel' }],
        retry: { forceHidden: 'true' },
      });
    });

    it('is null for another status, another error or a body without the collections', () => {
      expect(conflictOf(refusal(400))).toBeNull();
      expect(conflictOf(new Error('x'))).toBeNull();
      expect(conflictOf(refusal(409, { errors: { name: 'is taken' } }))).toBeNull();
      expect(conflictOf(refusal(409, null))).toBeNull();
    });

    it('drops malformed collection entries', () => {
      const c = conflictOf(refusal(409, { collections: [{ id: 'c1', name: 'A' }, { id: 3 }, null] }));
      expect(c?.collections).toEqual([{ id: 'c1', name: 'A' }]);
    });

    it('the task line names the entry and the collections with their count', () => {
      const one: SaveConflict = { collections: [{ id: 'c1', name: 'Marvel' }], retry: {} };
      expect(conflictLine('Thor', one)).toContain('"Thor" is in 1 collection that is not hidden: Marvel.');
      const two: SaveConflict = { collections: [...one.collections, { id: 'c2', name: 'Phase 1' }], retry: {} };
      expect(conflictLine('Thor', two)).toContain('is in 2 collections that are not hidden: Marvel, Phase 1.');
    });
  });
});
