import { apiErrorLines, parseExportFile } from './import-file';

describe('parseExportFile', () => {
  it('accepts a file with a list of entries and keeps the version', () => {
    expect(parseExportFile('{"version":1,"exportedAt":"x","entries":[{"title":"A"}]}')).toEqual({
      file: { version: 1, entries: [{ title: 'A' }] },
    });
  });

  it('accepts a file without a version', () => {
    expect(parseExportFile('{"entries":[]}')).toEqual({ file: { entries: [] } });
  });

  it('rejects text that is not JSON', () => {
    expect(parseExportFile('nope')).toEqual({ error: 'This file is not valid JSON.' });
  });

  it('rejects JSON that is not an export file', () => {
    for (const text of ['[]', 'null', '42', '{}', '{"entries":"x"}']) {
      expect(parseExportFile(text)).toEqual({ error: 'This file is not an export file: it has no list of entries.' });
    }
  });
});

describe('apiErrorLines', () => {
  it('lists the messages of the API error format', () => {
    expect(apiErrorLines({ error: { errors: { 'entries[1].title': 'Title is required', skip: 'bad' } } })).toEqual([
      'entries[1].title: Title is required',
      'skip: bad',
    ]);
  });

  it('cuts a long list', () => {
    const errors = Object.fromEntries(Array.from({ length: 12 }, (_, i) => [`k${i}`, 'm']));
    const lines = apiErrorLines({ error: { errors } }, 3);
    expect(lines).toHaveLength(4);
    expect(lines[3]).toBe('and 9 more');
  });

  it('has no lines for anything else', () => {
    expect(apiErrorLines(null)).toEqual([]);
    expect(apiErrorLines({ error: 'x' })).toEqual([]);
    expect(apiErrorLines({ status: 500 })).toEqual([]);
  });
});
