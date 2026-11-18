import { parseExportFile } from './import-file';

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
