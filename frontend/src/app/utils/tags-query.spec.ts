import {
  DEFAULT_TAGS_STATE,
  tagCountText,
  tagEntriesText,
  tagLibraryParams,
  tagsRequest,
  parseTagsParams,
  toTagsParams,
} from './tags-query';

const params = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });

describe('tags query', () => {
  it('reads the URL, with the defaults for anything missing or unreadable', () => {
    expect(parseTagsParams(params({}))).toEqual(DEFAULT_TAGS_STATE);
    expect(parseTagsParams(params({ q: '  ', sort: 'sideways' }))).toEqual({ q: '', sort: 'name' });
    expect(parseTagsParams(params({ q: 'dra', sort: 'entries' }))).toEqual({ q: 'dra', sort: 'entries' });
  });

  it('writes only what is not the default', () => {
    expect(toTagsParams(DEFAULT_TAGS_STATE)).toEqual({});
    expect(toTagsParams({ q: ' dra ', sort: 'entries' })).toEqual({ q: 'dra', sort: 'entries' });
  });

  it('builds the request: trimmed text, blank text is no filter', () => {
    expect(tagsRequest({ q: '   ', sort: 'name' })).toEqual({});
    expect(tagsRequest({ q: ' Dra ', sort: 'entries' })).toEqual({ q: 'Dra', sort: 'entries' });
  });

  it('says the counts in words', () => {
    expect(tagCountText(1)).toBe('1 tag');
    expect(tagCountText(0)).toBe('0 tags');
    expect(tagCountText(23)).toBe('23 tags');
    expect(tagEntriesText(1)).toBe('1 entry');
    expect(tagEntriesText(12)).toBe('12 entries');
  });

  it('links to the library with the same tag filter the entry page uses', () => {
    expect(tagLibraryParams('Drama')).toEqual({
      adv: JSON.stringify({ field: 'tag', cmp: 'IN', value: ['Drama'] }),
    });
  });
});
