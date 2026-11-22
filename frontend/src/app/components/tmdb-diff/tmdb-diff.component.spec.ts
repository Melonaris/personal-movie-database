import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Entry, EntryRequest } from '../../models/entry.model';
import { TmdbDiff } from '../../models/tmdb.model';
import { normalEntry } from '../../testing/test-entries';
import { TEST_CAST_ATTACHED, TMDB_FIELDS } from '../../testing/test-tmdb';
import { TmdbDiffComponent } from './tmdb-diff.component';
import { COMPOSER } from '../../testing/test-fields';

describe('TmdbDiffComponent', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];

  const entry: Entry = {
    ...normalEntry('e1', 'Heat (cut)'),
    runtimeMinutes: 160,
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, title: 'KNOWN', runtimeMinutes: 'KNOWN', releaseDate: 'UNKNOWN' },
  };

  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 949,
    differing: ['title', 'releaseDate', 'runtimeMinutes', 'seasons'],
    current: { type: 'MOVIE', tmdbId: 949, title: 'Heat (cut)', runtimeMinutes: 160, seasons: [{ seasonNumber: 1, episodeCount: 3 }] },
    tmdb: {
      type: 'MOVIE',
      tmdbId: 949,
      title: 'Heat',
      releaseDate: '1995-12-15',
      runtimeMinutes: 170,
      seasons: [
        { seasonNumber: 1, episodeCount: 3 },
        { seasonNumber: 2, episodeCount: 8 },
      ],
    },
  };

  async function render(d: TmdbDiff = diff) {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', TMDB_FIELDS);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('diff', d);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;

  it('shows yours vs. TMDB for each differing field only, nothing ticked', async () => {
    await render();
    const rows = Array.from(el().querySelectorAll('tbody tr')).map((r) => r.getAttribute('data-row'));
    expect(rows).toEqual(['title', 'releaseDate', 'runtimeMinutes', 'seasons']);
    expect(el().querySelector('[data-row=title] .current')?.textContent).toContain('Heat (cut)');
    expect(el().querySelector('[data-row=title] .tmdb')?.textContent).toContain('Heat');
    expect(el().querySelector('[data-row=releaseDate] .current')?.textContent).toContain('–');
    expect(el().querySelector('[data-row=runtimeMinutes] .tmdb')?.textContent).toContain('2 h 50 min');
    expect(el().querySelector('[data-row=seasons] .current')?.textContent).toContain('1 season · 3 episodes');
    expect(el().querySelector('[data-row=seasons] .tmdb')?.textContent).toContain('2 seasons · 11 episodes');
    expect(el().querySelector('[data-row=description]')).toBeNull();
    expect(cmp().submit()).toBe(false);
    expect(emitted).toEqual([]);
  });

  it('takes over only the ticked values, seasons as a whole', async () => {
    await render();
    cmp().toggle('runtimeMinutes', true);
    cmp().toggle('releaseDate', true);
    cmp().toggle('seasons', true);
    cmp().toggle('releaseDate', false);
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ runtimeMinutes: 170, seasons: diff.tmdb.seasons }]);
  });

  it("takes TMDB's genres over by their TMDB id", async () => {
    await render({
      ...diff,
      differing: ['genre'],
      current: { type: 'MOVIE', tmdbId: 949, genres: [{ name: 'Crime' }] },
      tmdb: {
        type: 'MOVIE',
        tmdbId: 949,
        genres: [
          { tmdbGenreId: 80, name: 'Crime' },
          { tmdbGenreId: 28, name: 'Action' },
        ],
      },
    });
    cmp().toggle('genre', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ tmdbGenreIds: [80, 28] }]);
  });

  it('says so when nothing differs', async () => {
    await render({ ...diff, differing: [], current: { type: 'MOVIE', tmdbId: 949 }, tmdb: { type: 'MOVIE', tmdbId: 949 } });
    expect(el().textContent).toContain('matches your entry');
    expect(el().querySelector('table')).toBeNull();
    expect(el().querySelector('[data-section=cast]')).toBeNull();
  });

  it('shows the cast also when nothing differs, attached roles ticked, and saves added and removed roles', async () => {
    await render({
      ...diff,
      differing: [],
      current: { type: 'MOVIE', tmdbId: 949 },
      tmdb: { type: 'MOVIE', tmdbId: 949 },
      cast: TEST_CAST_ATTACHED,
    });
    expect(el().textContent).toContain('matches your entry');
    expect(el().querySelector('[data-section=cast] [data-role="12446/0"] .attached')).not.toBeNull();
    expect(el().querySelector<HTMLInputElement>('[data-role="12446/0"] .attach input')?.checked).toBe(true);
    expect(cmp().submit()).toBe(false);
    const picker = fixture.debugElement.query((d) => d.name === 'app-cast-picker').componentInstance;
    const strangelove = { tmdbPersonId: 12446, tmdbCharacter: 'Dr. Strangelove', character: 'Dr. S', voice: false };
    picker.choiceChange.emit({ addCast: [strangelove], removeCast: ['r1'] });
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ addCast: [strangelove], removeCast: ['r1'] }]);
    // only unticking is a save too
    picker.choiceChange.emit({ addCast: [], removeCast: ['r2', 'r3'] });
    expect(cmp().submit()).toBe(true);
    expect(emitted[1]).toEqual({ removeCast: ['r2', 'r3'] });
  });
});

describe('TmdbDiffComponent: the composer (step 15)', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];
  const entry: Entry = {
    ...normalEntry('e1', 'The Last of Us'),
    composer: 'Hans Zimmer',
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, composer: 'KNOWN' },
  };
  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 100088,
    differing: ['composer'],
    current: { type: 'SERIES', tmdbId: 100088, composers: [{ name: 'Hans Zimmer' }] },
    tmdb: {
      type: 'SERIES',
      tmdbId: 100088,
      composers: [
        { tmdbPersonId: 278, name: 'Gustavo Santaolalla' },
        { tmdbPersonId: 1639821, name: 'David Fleming' },
      ],
    },
  };

  async function render() {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, COMPOSER]);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('diff', diff);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;

  it("shows yours vs. TMDB's composers, nothing ticked, the chosen one taken over by TMDB person id", async () => {
    await render();
    expect(el().querySelector('[data-row=composer] .current')?.textContent).toContain('Hans Zimmer');
    const select = el().querySelector('[data-row=composer] select.composer-choice') as HTMLSelectElement;
    expect(select.options.length).toBe(2);
    expect(cmp().submit()).toBe(false);
    select.value = '1';
    select.dispatchEvent(new Event('change'));
    cmp().toggle('composer', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted[0]).toEqual({ tmdbComposerId: 1639821 });
  });
});
