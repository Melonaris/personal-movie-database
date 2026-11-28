import {
  formatDuration,
  formatFieldValue,
  inputText,
  NEEDS_INPUT,
  parseInput,
  typeYearText,
  validateFieldValue,
} from './field-format';
import { MISSING, UNKNOWN, known } from './field-values';
import {
  COPIES,
  DIRECTOR,
  DESCRIPTION,
  FAVORITE,
  LAST_WATCHED,
  POSTER,
  RELEASE_DATE,
  RUNTIME,
  STATUS,
  TAGS,
  TITLE,
  TRAILER,
} from '../testing/test-fields';

describe('formatFieldValue', () => {
  it('uses the per-type unknown display for UNKNOWN', () => {
    expect(formatFieldValue(DESCRIPTION, UNKNOWN)).toBe('unknown');
    expect(formatFieldValue(RELEASE_DATE, UNKNOWN)).toBe('–');
    expect(formatFieldValue(RUNTIME, UNKNOWN)).toBe('–');
  });

  it('shows "needs input" for MISSING only where an empty value creates a task', () => {
    expect(formatFieldValue(DESCRIPTION, MISSING)).toBe(NEEDS_INPUT);
    expect(formatFieldValue(POSTER, MISSING)).toBe('');
    expect(formatFieldValue(TAGS, MISSING)).toBe('');
    expect(formatFieldValue(DESCRIPTION, undefined)).toBe(NEEDS_INPUT);
  });

  it('formats known values by type', () => {
    expect(formatFieldValue(RELEASE_DATE, known('1998-05-01'))).toBe('1998-05-01');
    expect(formatFieldValue(RUNTIME, known(170))).toBe('2 h 50 min');
    expect(formatFieldValue(STATUS, known('WANT_TO_WATCH'))).toBe('Want to watch');
    expect(formatFieldValue(FAVORITE, known(false))).toBe('No');
    expect(formatFieldValue(TAGS, known(['comfort watch', 'rainy day']))).toBe(
      'comfort watch, rainy day',
    );
    expect(formatFieldValue(LAST_WATCHED, known('2024-01-02'))).toBe('2024-01-02');
  });

  it('formats durations', () => {
    expect(formatDuration(45)).toBe('45 min');
    expect(formatDuration(120)).toBe('2 h');
    expect(formatDuration(61)).toBe('1 h 1 min');
  });
});

describe('parseInput / inputText', () => {
  it('turns empty input into MISSING', () => {
    expect(parseInput(DESCRIPTION, '')).toEqual(MISSING);
    expect(parseInput(COPIES, '   ')).toEqual(MISSING);
  });

  it('converts to the field type', () => {
    expect(parseInput(COPIES, '7')).toEqual(known(7));
    expect(parseInput(COPIES, '7.5')).toEqual(known('7.5'));
    expect(parseInput(FAVORITE, 'true')).toEqual(known(true));
    expect(parseInput(FAVORITE, 'false')).toEqual(known(false));
    expect(parseInput(TAGS, 'a, b ,,c')).toEqual(known(['a', 'b', 'c']));
    expect(parseInput(RELEASE_DATE, '1998-05-01')).toEqual(known('1998-05-01'));
  });

  it('round-trips through inputText', () => {
    expect(inputText(COPIES, known(7))).toBe('7');
    expect(inputText(TAGS, known(['a', 'b']))).toBe('a, b');
    expect(inputText(COPIES, UNKNOWN)).toBe('');
    expect(inputText(COPIES, MISSING)).toBe('');
  });
});

describe('validateFieldValue', () => {
  it('checks min and max', () => {
    expect(validateFieldValue(COPIES, known(0))).toBe('Copies must be at least 1');
    expect(validateFieldValue(COPIES, known(11))).toBe('Copies must be at most 10');
    expect(validateFieldValue(COPIES, known(10))).toBeNull();
    expect(validateFieldValue(COPIES, known('7.5'))).toBe('Copies must be a whole number');
  });

  it('checks dates and allowed enum values', () => {
    expect(validateFieldValue(RELEASE_DATE, known('1998-05-01'))).toBeNull();
    expect(validateFieldValue(RELEASE_DATE, known('01.05.1998'))).toContain('must be a date');
    expect(validateFieldValue(STATUS, known('WATCHING'))).toContain(
      'must be one of Want to watch, Watched',
    );
  });

  it('requires a value for required fields', () => {
    expect(validateFieldValue(TITLE, MISSING)).toBe('Title is required');
    expect(validateFieldValue(TITLE, UNKNOWN)).toBe('Title is required');
    expect(validateFieldValue(TITLE, known('Heat'))).toBeNull();
  });

  it('accepts UNKNOWN and MISSING for normal fields, but UNKNOWN only where supported', () => {
    expect(validateFieldValue(DESCRIPTION, UNKNOWN)).toBeNull();
    expect(validateFieldValue(DESCRIPTION, MISSING)).toBeNull();
    expect(validateFieldValue(TAGS, UNKNOWN)).toBe('Tags cannot be unknown');
  });
});

describe('the trailer field (step 16)', () => {
  it('shows and edits a stored key as its watch link', () => {
    expect(formatFieldValue(TRAILER, known('dQw4w9WgXcQ'))).toBe(
      'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
    );
    expect(inputText(TRAILER, known('dQw4w9WgXcQ'))).toBe(
      'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
    );
    expect(formatFieldValue(TRAILER, MISSING)).toBe('');
  });

  it('parses an accepted link to its key and keeps anything else as typed', () => {
    expect(parseInput(TRAILER, ' https://youtu.be/dQw4w9WgXcQ ')).toEqual(known('dQw4w9WgXcQ'));
    expect(parseInput(TRAILER, 'https://vimeo.com/1')).toEqual(known('https://vimeo.com/1'));
    expect(parseInput(TRAILER, '  ')).toEqual(MISSING);
    // only characters up to U+0020 are trimmed, like the backend
    expect(parseInput(TRAILER, '\u00a0')).toEqual(known('\u00a0'));
    expect(parseInput(TRAILER, '\tdQw4w9WgXcQ\n')).toEqual(known('dQw4w9WgXcQ'));
  });

  it('only a key is valid', () => {
    expect(validateFieldValue(TRAILER, known('dQw4w9WgXcQ'))).toBeNull();
    expect(validateFieldValue(TRAILER, known('https://vimeo.com/1'))).toBe(
      'Not a YouTube or Dailymotion video link',
    );
    expect(validateFieldValue(TRAILER, MISSING)).toBeNull();
  });

  it('shows and edits a stored Dailymotion key as its watch link (step 29)', () => {
    expect(formatFieldValue(TRAILER, known('dailymotion:x8abc12'))).toBe(
      'https://www.dailymotion.com/video/x8abc12',
    );
    expect(inputText(TRAILER, known('dailymotion:x8abc12'))).toBe(
      'https://www.dailymotion.com/video/x8abc12',
    );
  });

  it('parses a Dailymotion link to its stored key and keeps a bare id as typed (step 29)', () => {
    expect(parseInput(TRAILER, ' https://dai.ly/x8abc12 ')).toEqual(known('dailymotion:x8abc12'));
    expect(parseInput(TRAILER, 'https://www.dailymotion.com/video/x8abc12')).toEqual(
      known('dailymotion:x8abc12'),
    );
    expect(parseInput(TRAILER, 'dailymotion:k8abc12')).toEqual(known('dailymotion:k8abc12'));
    expect(parseInput(TRAILER, 'x8abc12')).toEqual(known('x8abc12'));
  });

  it('a stored Dailymotion key is valid, a bare id is not (step 29)', () => {
    expect(validateFieldValue(TRAILER, known('dailymotion:x8abc12'))).toBeNull();
    expect(validateFieldValue(TRAILER, known('x8abc12'))).toBe(
      'Not a YouTube or Dailymotion video link',
    );
    expect(validateFieldValue(TRAILER, known('https://www.dailymotion.com/playlist/x6hynp'))).toBe(
      'Not a YouTube or Dailymotion video link',
    );
  });
});

describe('typeYearText', () => {
  it('joins the type and the year, and leaves the year out when there is none', () => {
    expect(typeYearText('MOVIE', 1995)).toBe('Movie · 1995');
    expect(typeYearText('SERIES', '2022')).toBe('Series · 2022');
    expect(typeYearText('SERIES')).toBe('Series');
    expect(typeYearText('MOVIE', null)).toBe('Movie');
  });
});

describe('directors and creators (step 20)', () => {
  it('show the names joined by commas, in order', () => {
    expect(formatFieldValue(DIRECTOR, known(['Lana Wachowski', 'Lilly Wachowski']))).toBe(
      'Lana Wachowski, Lilly Wachowski',
    );
    expect(inputText(DIRECTOR, known(['A', 'B']))).toBe('A, B');
    expect(parseInput(DIRECTOR, ' A , B ,')).toEqual(known(['A', 'B']));
  });
});
