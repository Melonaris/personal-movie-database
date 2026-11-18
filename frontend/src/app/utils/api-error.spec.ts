import { HttpErrorResponse } from '@angular/common/http';
import { causeOf, failureMessage, fieldErrorsOf, positionLabel, readableErrors } from './api-error';

const http = (status: number, error: unknown = null) => new HttpErrorResponse({ status, error });

describe('api-error', () => {
  describe('causeOf / failureMessage', () => {
    it('words the bare statuses of the API', () => {
      expect(causeOf(http(0))).toContain('cannot be reached');
      expect(causeOf(http(401))).toContain('Log in again');
      expect(causeOf(http(404))).toContain('no longer exists');
      expect(causeOf(http(429))).toContain('Too many attempts');
      expect(causeOf(http(500))).toContain('server had a problem');
      expect(causeOf(http(503))).toContain('server had a problem');
    });

    it('uses the message of a TMDB failure', () => {
      expect(causeOf(http(503, { errors: { tmdb: 'TMDB is not configured' } }))).toBe('TMDB is not configured');
    });

    it('says nothing for a 400 or something that is not an HTTP error', () => {
      expect(causeOf(http(400, { errors: { title: 'is required' } }))).toBeNull();
      expect(causeOf(new Error('x'))).toBeNull();
      expect(causeOf(null)).toBeNull();
    });

    it('appends the cause to the fallback', () => {
      expect(failureMessage(http(429), 'Could not load the list.')).toBe(
        'Could not load the list. Too many attempts. Wait a minute and try again.',
      );
      expect(failureMessage(http(400), 'Saving failed.')).toBe('Saving failed.');
    });
  });

  describe('fieldErrorsOf', () => {
    it('returns the errors of a 400 only', () => {
      expect(fieldErrorsOf(http(400, { errors: { a: 'b' } }))).toEqual({ a: 'b' });
      expect(fieldErrorsOf(http(400))).toBeNull();
      expect(fieldErrorsOf(http(404, { errors: { a: 'b' } }))).toBeNull();
    });
  });

  describe('positionLabel', () => {
    it('words a request position, counting from 1', () => {
      expect(positionLabel('filter.children[1].value')).toBe('Condition 2 value');
      expect(positionLabel('entries[3].title')).toBe('Entry 4 title');
      expect(positionLabel('entries[1].watchthroughs[0].currentEpisode')).toBe(
        'Entry 2 watchthrough 1 current episode',
      );
      expect(positionLabel('sort[0].field')).toBe('Sort 1 field');
    });

    it('words a plain key; a lone filter stays', () => {
      expect(positionLabel('releaseDate')).toBe('Release date');
      expect(positionLabel('filter')).toBe('Filter');
    });
  });

  describe('readableErrors', () => {
    it('continues the subject with a lower-case message and leaves a sentence alone', () => {
      const labels: Record<string, string> = { releaseDate: 'Release date' };
      expect(
        readableErrors(
          { releaseDate: 'must be a date (YYYY-MM-DD)', title: 'Title is required', 'sort[0].field': 'is not a known field' },
          (key) => labels[key],
        ),
      ).toEqual(['Release date must be a date (YYYY-MM-DD)', 'Title is required', 'Sort 1 field is not a known field']);
    });

    it('shows request and body errors on their own', () => {
      expect(readableErrors({ request: 'Saving failed.', body: 'is not valid JSON' })).toEqual([
        'Saving failed.',
        'The request is not valid JSON.',
      ]);
    });

    it('cuts a long list', () => {
      const errors = Object.fromEntries(Array.from({ length: 12 }, (_, i) => [`k${i}`, 'is wrong']));
      const lines = readableErrors(errors, () => undefined, 3);
      expect(lines).toHaveLength(4);
      expect(lines[3]).toBe('and 9 more');
    });
  });
});
