import { parseExportFile } from './import-file';

describe('parseExportFile', () => {
  it('accepts a file with a list of entries and keeps the version', () => {
    expect(parseExportFile('{"version":1,"exportedAt":"x","entries":[{"title":"A"}]}')).toEqual({
      file: { version: 1, entries: [{ title: 'A' }] },
    });
  });

  it("keeps a version 2 file's actors (step 13)", () => {
    expect(parseExportFile('{"version":2,"people":[{"id":"p","name":"A"}],"entries":[{"cast":[{"person":"p"}]}]}')).toEqual({
      file: { version: 2, people: [{ id: 'p', name: 'A' }], entries: [{ cast: [{ person: 'p' }] }] },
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

describe('parseExportFile: version 3 (step 15)', () => {
  it('sends the composers back as they are', () => {
    const text = JSON.stringify({ version: 3, people: [], composers: [{ id: 'c', name: 'A' }], entries: [{ composer: 'c' }] });
    expect(parseExportFile(text)).toEqual({
      file: { version: 3, people: [], composers: [{ id: 'c', name: 'A' }], entries: [{ composer: 'c' }] },
    });
  });
});

describe('parseExportFile: version 5 (step 20)', () => {
  it('sends the filmmakers back as they are', () => {
    const file = { version: 5, people: [], composers: [], filmmakers: [{ id: 'f', name: 'A' }], entries: [{ directors: ['f'] }] };
    expect(parseExportFile(JSON.stringify(file))).toEqual({ file });
  });
});

describe('parseExportFile: version 7 (step 23.6)', () => {
  it('sends the ranking rounds back as they are', () => {
    const file = {
      version: 7,
      people: [],
      composers: [],
      filmmakers: [],
      entries: [{ id: 'e1' }],
      rounds: [{ id: 'r', submittedAt: '2026-01-01T00:00:00Z', places: [{ entry: 'e1', place: 1 }] }],
    };
    expect(parseExportFile(JSON.stringify(file))).toEqual({ file });
  });

  it('leaves out rounds that are not a list', () => {
    expect(parseExportFile('{"version":7,"entries":[],"rounds":"x"}')).toEqual({ file: { version: 7, entries: [] } });
  });
});

describe('parseExportFile: version 9 (step 28)', () => {
  it('sends the collections back as they are', () => {
    const file = {
      version: 9,
      entries: [{ id: 'e1' }],
      collections: [
        { id: 'c1', name: 'Saga', entries: ['e1'] },
        { id: 'c2', name: 'Phase One', parents: ['c1'], entries: ['e1'] },
      ],
    };
    expect(parseExportFile(JSON.stringify(file))).toEqual({ file });
  });

  it('leaves out collections that are not a list', () => {
    expect(parseExportFile('{"version":9,"entries":[],"collections":{}}')).toEqual({ file: { version: 9, entries: [] } });
  });
});
