import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { Observable, Subject, of } from 'rxjs';
import { MatDialog } from '@angular/material/dialog';
import { EntryCollectionsService } from '../../services/entry-collections.service';
import { ActivatedRoute, Navigation, Router, convertToParamMap, provideRouter } from '@angular/router';
import { CastAddComponent } from '../../components/cast-add/cast-add.component';
import { CastRole } from '../../models/cast.model';
import { Collection } from '../../models/collection.model';
import { Entry } from '../../models/entry.model';
import { EntryShort } from '../../models/short.model';
import { SimilarMedia } from '../../models/tmdb.model';
import { WatchEvent, Watchthroughs } from '../../models/watch.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
import { localDate } from '../../utils/dates';
import { START_NOTE_STATE } from '../../utils/watch-format';
import { TrailerService } from '../../services/trailer.service';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { TRAILER, CREATOR, DIRECTOR } from '../../testing/test-fields';
import { DetailPage } from './detail.page';

describe('DetailPage', () => {
  let fixture: ComponentFixture<DetailPage>;
  let http: HttpTestingController;
  /** The page's query parameters (`?tab=`, step 26). */
  let query: Record<string, string>;

  beforeEach(() => {
    query = {};
    const snapshot = {
      paramMap: convertToParamMap({ id: 'e1' }),
      get queryParamMap() {
        return convertToParamMap(query);
      },
    };
    TestBed.configureTestingModule({
      imports: [DetailPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  /** The ranking status a first watch log reads before it is sent (step 23.8): build-up. */
  const BUILD_UP = { needsRounds: true, canRank: true, unranked: 2 };
  /** A watch request, after answering the ranking status read before it, if there is one. */
  function watchRequest(url: string) {
    http.match('/api/ranking/status').forEach((r) => r.flush(BUILD_UP));
    return http.expectOne(url);
  }

  const noWatchthroughs: Watchthroughs = { items: [], seasons: [] };

  async function render(
    fields: object[],
    entry: Entry | null,
    watch: {
      events?: WatchEvent[];
      watchthroughs?: Watchthroughs;
      cast?: CastRole[];
      collections?: Collection[];
      shorts?: EntryShort[];
    } = {},
  ) {
    fixture = TestBed.createComponent(DetailPage);
    fixture.detectChanges();
    // the field list is loaded once per test (the service keeps it, so a second render asks for it no more)
    http.match('/api/fields').forEach((r) => r.flush(fields));
    const req = http.expectOne('/api/entries/e1');
    if (entry) {
      req.flush(entry);
      if (entry.type === 'MOVIE') {
        http.expectOne(`/api/entries/${entry.id}/watch-events`).flush(watch.events ?? []);
      } else {
        http.expectOne(`/api/entries/${entry.id}/watchthroughs`).flush(watch.watchthroughs ?? noWatchthroughs);
      }
      http.expectOne(`/api/entries/${entry.id}/cast`).flush(watch.cast ?? []);
      http.expectOne(`/api/entries/${entry.id}/collections`).flush(watch.collections ?? []);
      http.expectOne(`/api/entries/${entry.id}/shorts`).flush(watch.shorts ?? []);
    } else {
      req.flush(null, { status: 404, statusText: 'Not Found' });
    }
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  /** Picks a tab (step 26) like a click on it. */
  async function showTab(id: 'overview' | 'cast' | 'watching' | 'collections'): Promise<void> {
    (el().querySelector(`[role=tab][data-tab=${id}]`) as HTMLButtonElement).click();
    await fixture.whenStable();
  }

  /** Opens the hero's more menu; its items live in the overlay, not in the page. */
  async function openMenu(): Promise<void> {
    (el().querySelector('button.more-actions') as HTMLButtonElement).click();
    await fixture.whenStable();
  }
  const menuItem = (selector: string) => document.querySelector(`.mat-mdc-menu-panel ${selector}`) as HTMLElement | null;

  it('shows formatted fields, "needs input" for open tasks, and tags', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    await showTab('overview');
    expect(el().querySelector('h2')?.textContent).toContain('Heat');
    expect(el().querySelector('[data-field=runtimeMinutes]')?.textContent).toBe('2 h 50 min');
    expect(el().querySelector('[data-field=originalTitle]')?.textContent).toBe('unknown');
    expect(el().querySelector('[data-field=description]')?.textContent).toBe('needs input');
    expect(el().querySelector('[data-label=crime]')).not.toBeNull();
  });

  it('the breadcrumb: Library (a link to the library), then the entry title as the current page', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    const items = Array.from(el().querySelectorAll('app-breadcrumb li'));
    expect(items.map((li) => li.textContent?.replace('/', '').trim())).toEqual(['Library', 'Heat']);
    expect(items[0].querySelector('a')?.getAttribute('href')).toBe('/');
    expect(el().querySelector('[aria-current=page]')?.textContent).toBe('Heat');
  });

  it('step 16: a Trailer button only with a trailer; it plays in the overlay, not as a field row', async () => {
    await render([...NORMAL_FIELDS, TRAILER], {
      ...normalEntry('e1', 'Heat'),
      trailer: 'dQw4w9WgXcQ',
      fieldStates: { ...normalEntry('e1', 'x').fieldStates, trailer: 'KNOWN' },
    });
    expect(el().querySelector('[data-field=trailer]')).toBeNull();
    const button = el().querySelector('button.trailer') as HTMLButtonElement;
    expect(button.textContent).toContain('Trailer');
    const open = vi.spyOn(TestBed.inject(TrailerService), 'open').mockReturnValue(null);
    button.click();
    expect(open).toHaveBeenCalledWith('dQw4w9WgXcQ', 'Heat');
  });

  it('step 29.7: the Trailer button of a Dailymotion trailer hands its stored key to the trailer service (which opens the Dailymotion page)', async () => {
    await render([...NORMAL_FIELDS, TRAILER], {
      ...normalEntry('e1', 'Heat'),
      trailer: 'dailymotion:x8abc12',
      fieldStates: { ...normalEntry('e1', 'x').fieldStates, trailer: 'KNOWN' },
    });
    expect(el().querySelector('[data-field=trailer]')).toBeNull();
    const open = vi.spyOn(TestBed.inject(TrailerService), 'open').mockReturnValue(null);
    (el().querySelector('button.trailer') as HTMLButtonElement).click();
    expect(open).toHaveBeenCalledWith('dailymotion:x8abc12', 'Heat');
  });

  it('step 20: a Director row shows the names joined by commas; without any it is a dash, never a task', async () => {
    await render([...NORMAL_FIELDS, DIRECTOR, CREATOR], {
      ...normalEntry('e1', 'The Matrix'),
      directors: ['Lana Wachowski', 'Lilly Wachowski'],
      fieldStates: { ...normalEntry('e1', 'x').fieldStates, director: 'KNOWN' },
    });
    await showTab('overview');
    expect(el().querySelector('[data-field=director]')?.textContent).toBe('Lana Wachowski, Lilly Wachowski');
    expect(el().querySelector('[data-field=creator]')).toBeNull();
  });

  it('step 20: an empty director list is a dash, not "needs input"', async () => {
    await render([...NORMAL_FIELDS, DIRECTOR], {
      ...normalEntry('e1', 'Heat'),
      fieldStates: { ...normalEntry('e1', 'x').fieldStates, director: 'MISSING' },
    });
    await showTab('overview');
    expect(el().querySelector('[data-field=director]')?.textContent).toBe('–');
  });

  it('step 21: each studio and network links to the library filtered by it; a movie has no Network row', async () => {
    await render(NORMAL_FIELDS, {
      ...normalEntry('e1', 'Breaking Bad'),
      type: 'SERIES',
      genres: [{ id: 'g1', name: 'thriller' }],
      studios: [
        { id: 's1', name: 'Sony Pictures Television' },
        { id: 's2', name: 'A & B Films' },
      ],
      networks: [{ id: 'n1', name: 'AMC' }],
    });
    await showTab('overview');
    const link = (name: string) => el().querySelector(`[data-label="${name}"] a.browse`) as HTMLAnchorElement;
    const adv = (a: HTMLAnchorElement) => JSON.parse(new URL(a.href).searchParams.get('adv') ?? 'null');
    expect(new URL(link('Sony Pictures Television').href).pathname).toBe('/');
    expect(adv(link('Sony Pictures Television'))).toEqual({ field: 'studio', cmp: 'IN', value: ['Sony Pictures Television'] });
    expect(adv(link('A & B Films'))).toEqual({ field: 'studio', cmp: 'IN', value: ['A & B Films'] });
    expect(adv(link('AMC'))).toEqual({ field: 'network', cmp: 'IN', value: ['AMC'] });
    const titles = [...el().querySelectorAll('.label-title')].map((t) => t.textContent?.trim());
    expect(titles).toEqual(['Studio', 'Network', 'Tags']);
    // genres (in the hero, step 26) and tags link to the library filtered by them
    expect(adv(link('thriller'))).toEqual({ field: 'genre', cmp: 'IN', value: ['thriller'] });
    expect(adv(link('crime'))).toEqual({ field: 'tag', cmp: 'IN', value: ['crime'] });
    expect(new URL(link('crime').href).pathname).toBe('/');
  });

  it('step 21: a movie has no Network group, and an empty studio list shows no group', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), networks: [{ id: 'n1', name: 'Odd' }] });
    await showTab('overview');
    const titles = [...el().querySelectorAll('.label-title')].map((t) => t.textContent?.trim());
    expect(titles).toEqual(['Tags']);
  });

  it('step 16: no Trailer button without a trailer', async () => {
    await render([...NORMAL_FIELDS, TRAILER], normalEntry('e1', 'Heat'));
    expect(el().querySelector('button.trailer')).toBeNull();
  });

  it('shows the poster as the picture on the page, not as a row of its path', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), posterPath: '/abc.jpg' });
    const poster = el().querySelector('app-entry-hero app-poster') as HTMLElement;
    expect(poster.dataset['size']).toBe('page');
    expect(poster.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w342/abc.jpg');
    expect(el().querySelector('[data-field=posterPath]')).toBeNull();
  });

  it('shows the placeholder with the initials when there is no poster', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    const poster = el().querySelector('app-entry-hero app-poster') as HTMLElement;
    expect(poster.querySelector('img')).toBeNull();
    expect(poster.textContent).toContain('H');
  });

  it('step 26: the hero heads the page, with the more menu', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    const hero = el().querySelector('app-entry-hero') as HTMLElement;
    expect(hero.querySelector('h2')?.textContent).toContain('Heat');
    expect(hero.querySelector('button.more-actions')?.getAttribute('aria-label')).toBe('More actions');
    // nothing of the menu is in the page until it is opened
    expect(el().querySelector('a.refresh')).toBeNull();
    await openMenu();
    expect(menuItem('a.refresh')).not.toBeNull();
    expect(menuItem('button.delete')).not.toBeNull();
  });

  describe('edit sheet (step 26)', () => {
    const sheet = () => document.querySelector('.cdk-overlay-pane.edit-sheet') as HTMLElement | null;
    /** The sheet is open and rendered (its content's bindings follow its creation with the next change detection). */
    const opened = async () => {
      await vi.waitFor(() => expect(sheet()?.querySelector('app-entry-form') ?? null).not.toBeNull());
      await fixture.whenStable();
    };
    const closed = () => vi.waitFor(() => expect(sheet()).toBeNull());
    const editButton = () => el().querySelector('app-entry-hero button.edit') as HTMLButtonElement;

    /** Clicks Edit (focused first, as a real click would) and waits for the sheet. */
    async function openSheet(): Promise<void> {
      editButton().focus();
      editButton().click();
      await fixture.whenStable();
      await opened();
    }

    it('Edit opens the form in a dialog at the right edge, named by its title; the page stays behind it', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      const dialog = sheet()!.querySelector('[role=dialog]') as HTMLElement;
      const title = sheet()!.querySelector('h2.sheet-title') as HTMLElement;
      expect(title.textContent).toContain('Edit Heat');
      expect(dialog.getAttribute('aria-labelledby')).toBe(title.id);
      // the sheet's place and size: right edge, full height, about 520 px (full screen on a phone: styles.scss)
      expect(sheet()!.style.width).toBe('520px');
      expect(sheet()!.style.height).toBe('100dvh');
      expect(sheet()!.style.marginRight).toBe('0px');
      // the page with its hero and tabs is still there
      expect(el().querySelector('app-entry-hero')).not.toBeNull();
      expect(el().querySelector('[role=tablist]')).not.toBeNull();
      expect(el().querySelector('app-entry-form')).toBeNull();
    });

    it('Cancel closes it without saving; the focus goes back to Edit', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      (sheet()!.querySelector('button.cancel') as HTMLButtonElement).click();
      await closed();
      await vi.waitFor(() => expect(document.activeElement).toBe(editButton()));
      http.expectNone((r) => r.method === 'PATCH');
    });

    it('the close button closes it too, and it opens again', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      (sheet()!.querySelector('button.sheet-close') as HTMLButtonElement).click();
      await closed();
      await openSheet();
      expect(document.querySelectorAll('.cdk-overlay-pane.edit-sheet').length).toBe(1);
    });

    it('Escape closes an unchanged sheet; a changed one asks "Discard your changes?" first (step 28.16)', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      const escape = () =>
        sheet()!
          .querySelector('[role=dialog]')!
          .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
      escape();
      await closed();
      await openSheet();
      const title = sheet()!.querySelector('input[name=title], [data-field=title] input') as HTMLInputElement;
      title.value = 'Heat (1995)';
      title.dispatchEvent(new Event('input', { bubbles: true }));
      await fixture.whenStable();
      escape();
      const question = () => document.querySelector('app-confirm-dialog');
      await vi.waitFor(() => expect(question()?.textContent).toContain('Discard your changes?'));
      expect(sheet()).not.toBeNull();
      (question()!.querySelector('[data-answer=keep]') as HTMLButtonElement).click();
      await vi.waitFor(() => expect(question()).toBeNull());
      expect(sheet()).not.toBeNull();
      (sheet()!.querySelector('button.cancel') as HTMLButtonElement).click();
      await vi.waitFor(() => expect(question()?.querySelector('[data-answer=discard]')).toBeTruthy());
      (question()!.querySelector('[data-answer=discard]') as HTMLButtonElement).click();
      await closed();
      http.expectNone((r) => r.method === 'PATCH');
    });

    it('saving closes it and the page behind it shows the saved entry; the focus goes back to Edit', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      (sheet()!.querySelector('button[type=submit]') as HTMLButtonElement).click();
      const req = http.expectOne((r) => r.method === 'PATCH' && r.url === '/api/entries/e1');
      req.flush({ ...normalEntry('e1', 'Heat 2'), tags: [{ id: 't5', name: 'heist' }] });
      await closed();
      await fixture.whenStable();
      expect(el().querySelector('app-entry-hero h2')?.textContent).toContain('Heat 2');
      await showTab('overview');
      expect(el().querySelector('[data-label=heist]')).not.toBeNull();
      await vi.waitFor(() => expect(document.activeElement).toBe(editButton()));
    });

    it('a rejected save keeps it open with the error in the form, not under the page', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await openSheet();
      (sheet()!.querySelector('button[type=submit]') as HTMLButtonElement).click();
      http
        .expectOne((r) => r.method === 'PATCH' && r.url === '/api/entries/e1')
        .flush(null, { status: 500, statusText: 'Server Error' });
      await fixture.whenStable();
      await vi.waitFor(() => expect(sheet()?.querySelector('.form-error.general')?.textContent).toContain('failed'));
      expect(el().querySelector('.page-error')).toBeNull();
      expect(sheet()!.querySelector('button[type=submit]')?.hasAttribute('disabled')).toBe(false);
    });
  });

  it('step 26: a fact the hero shows has no row; one it cannot show (needs input) keeps its row', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    await showTab('overview');
    expect(el().querySelector('dd[data-field=runtimeMinutes]')).toBeNull();
    expect(el().querySelector('app-entry-hero [data-field=runtimeMinutes]')?.textContent).toBe('2 h 50 min');
    expect(el().querySelector('dd[data-field=status]')).toBeNull();
    expect(el().querySelector('dd[data-field=description]')?.classList).toContain('needs-input');
    expect(el().querySelector('dd[data-field=releaseDate]')).not.toBeNull();
  });

  it('a movie has no primary action on the head: its viewings are logged on the Watching tab', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().querySelector('app-entry-hero button.primary')).toBeNull();
    expect(el().querySelector('app-entry-hero button.edit')).not.toBeNull();
  });

  it('links entries with a TMDB id to the comparison screen', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    await openMenu();
    expect(menuItem('a.refresh')?.getAttribute('href')).toBe('/entries/e1/refresh');
  });

  it('offers no refresh without a TMDB id', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: undefined });
    await openMenu();
    expect(menuItem('a.refresh')).toBeNull();
  });

  it('normal mode renders no hide toggle and no hidden icon', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    await openMenu();
    expect(menuItem('.menu-option')).toBeNull();
    fixture.componentInstance.openEdit();
    await vi.waitFor(() => expect(document.querySelector('.edit-sheet app-entry-form')).not.toBeNull());
    expect(document.querySelector('.edit-sheet .hide-toggle')).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build renders no hide toggle and no icon, even for full-mode data', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Secret', true));
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().querySelector('.hidden-icon')).toBeNull();
    await openMenu();
    expect(menuItem('.menu-option')).toBeNull();
  });

  it.runIf(FULL_BUILD)('full mode: the Hidden item of the more menu, the icon on hidden entries and hidden tags', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Secret', true));
    await showTab('overview');
    expect(el().querySelector('h2 .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label=secret] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label=crime] .hidden-icon')).toBeNull();
    // the hidden field is the menu item (step 26), not one of the rows nor a toggle on the page
    expect(el().querySelector('[data-field=hidden]')).toBeNull();
    expect(el().querySelector('.hide-toggle')).toBeNull();
    await openMenu();
    const item = menuItem('.menu-option') as HTMLButtonElement;
    expect(item.getAttribute('aria-checked')).toBe('true');
    item.click();
    const req = http.expectOne('/api/entries/e1');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ hidden: false });
    req.flush(fullEntry('e1', 'Secret', false));
    await fixture.whenStable();
    expect(el().querySelector('h2 .hidden-icon')).toBeNull();
  });

  it.runIf(FULL_BUILD)('step 21: full mode marks a hidden studio or network with the icon, like a hidden genre', async () => {
    const secret = { id: 's9', name: 'Velvet Room', hidden: true } as { id: string; name: string };
    await render(FULL_FIELDS, {
      ...fullEntry('e1', 'Secret', false),
      type: 'SERIES',
      studios: [secret, { id: 's1', name: 'Sony', hidden: false } as { id: string; name: string }],
      networks: [{ id: 'n9', name: 'Midnight', hidden: true } as { id: string; name: string }],
    });
    await showTab('overview');
    expect(el().querySelector('[data-label="Velvet Room"] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label="Midnight"] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label=Sony] .hidden-icon')).toBeNull();
  });

  it.runIf(FULL_BUILD)('a failing Hidden item shows an error and springs back to the old value', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Secret', true));
    await openMenu();
    menuItem('.menu-option')!.click();
    await fixture.whenStable();
    // shown right away
    expect(el().querySelector('h2 .hidden-icon')).toBeNull();
    const req = http.expectOne('/api/entries/e1');
    expect(req.request.body).toEqual({ hidden: false });
    req.flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(el().querySelector('.page-error')?.textContent).toContain('failed');
    expect(el().querySelector('h2 .hidden-icon')).not.toBeNull();
    await openMenu();
    expect(menuItem('.menu-option')?.getAttribute('aria-checked')).toBe('true');
  });

  it.runIf(FULL_BUILD)('the edit form starts its toggle from the entry', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Secret', true));
    fixture.componentInstance.openEdit();
    await vi.waitFor(() => expect(document.querySelector('.edit-sheet app-entry-form')).not.toBeNull());
    const form = document.querySelector('.edit-sheet app-entry-form') as HTMLElement;
    expect(form.querySelector('.hide-toggle [role=switch]')?.getAttribute('aria-checked')).toBe('true');
  });

  it('a failing move to the trash shows an error and stays on the entry', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    await openMenu();
    menuItem('button.delete')!.click();
    http.expectOne('/api/entries/e1').flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(el().querySelector('.page-error')?.textContent).toContain('failed');
    expect(el().querySelector('h2')?.textContent).toContain('Heat');
  });

  it('a 404 shows "not found" (hidden and missing entries look the same)', async () => {
    await render(NORMAL_FIELDS, null);
    expect(el().textContent).toContain('Not found');
  });

  it('moving to the trash calls DELETE', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    await openMenu();
    menuItem('button.delete')!.click();
    const req = http.expectOne('/api/entries/e1');
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });

  describe('watch tracking', () => {
    const seasons = [
      { seasonNumber: 1, episodeCount: 8 },
      { seasonNumber: 2, episodeCount: 8 },
      { seasonNumber: 3, episodeCount: 8 },
    ];
    const lost = (): Entry => ({ ...normalEntry('e1', 'Lost'), type: 'SERIES', status: 'WANT_TO_WATCH' });

    it('a movie shows its watch log, newest first', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), {
        events: [
          { id: 'w2', watchedOn: '2024-05-01', note: 'again', createdAt: '2024-05-01T10:00:00Z' },
          { id: 'w1', watchedOn: '2023-01-01', createdAt: '2023-01-01T10:00:00Z' },
        ],
      });
      expect(el().querySelector('app-watch-log')).not.toBeNull();
      expect(el().querySelector('app-watchthrough-panel')).toBeNull();
      const rows = Array.from(el().querySelectorAll('.event')).map((r) => r.textContent);
      expect(rows[0]).toContain('2024-05-01');
      expect(rows[0]).toContain('again');
      expect(rows[1]).toContain('2023-01-01');
    });

    it('logging a viewing posts it and reloads the entry and the log', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      (el().querySelector('.log-date') as HTMLInputElement).value = '2024-06-01';
      (el().querySelector('.log-note') as HTMLInputElement).value = ' with friends ';
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      const post = watchRequest('/api/entries/e1/watch-events');
      expect(post.request.method).toBe('POST');
      expect(post.request.body).toEqual({ watchedOn: '2024-06-01', note: 'with friends' });
      post.flush({ id: 'w1', watchedOn: '2024-06-01', createdAt: '2024-06-01T10:00:00Z' });
      // the entry (status and last watched changed) and the log are loaded again
      http.expectOne('/api/entries/e1').flush({ ...normalEntry('e1', 'Heat'), lastWatched: '2024-06-01' });
      watchRequest('/api/entries/e1/watch-events')
        .flush([{ id: 'w1', watchedOn: '2024-06-01', createdAt: '2024-06-01T10:00:00Z' }]);
      await fixture.whenStable();
      expect(el().querySelectorAll('.event').length).toBe(1);
    });

    it('shows a rejected viewing as an error and changes nothing', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      watchRequest('/api/entries/e1/watch-events')
        .flush({ errors: { note: 'must be at most 2000 characters' } }, { status: 400, statusText: 'Bad Request' });
      await fixture.whenStable();
      expect(el().querySelector('.watch-log .error')?.textContent).toContain('at most 2000');
    });

    it('a failing reload after a watch change shows an error', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      watchRequest('/api/entries/e1/watch-events').flush({ id: 'w1', watchedOn: '2024-06-01', createdAt: 'x' });
      http.expectOne('/api/entries/e1').flush(null, { status: 500, statusText: 'Server Error' });
      watchRequest('/api/entries/e1/watch-events').flush([]);
      await fixture.whenStable();
      expect(el().querySelector('.watch-log .error')?.textContent).toContain('failed');
    });

    it('removing a viewing calls DELETE', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), {
        events: [{ id: 'w1', watchedOn: '2023-01-01', createdAt: '2023-01-01T10:00:00Z' }],
      });
      (el().querySelector('.event .remove') as HTMLButtonElement).click();
      const req = http.expectOne('/api/entries/e1/watch-events/w1');
      expect(req.request.method).toBe('DELETE');
      req.flush(null);
      http.expectOne('/api/entries/e1').flush(normalEntry('e1', 'Heat'));
      watchRequest('/api/entries/e1/watch-events').flush([]);
    });

    it('a series shows the progress of its watchthrough as "S2E5 of 8 · 13/24 episodes"', async () => {
      await render(NORMAL_FIELDS, lost(), {
        watchthroughs: {
          seasons,
          items: [
            {
              id: 'p1',
              status: 'IN_PROGRESS',
              startedOn: '2024-01-01',
              currentSeason: 2,
              currentEpisode: 5,
              seasonEpisodes: 8,
              episodesWatched: 13,
              totalEpisodes: 24,
              createdAt: '2024-01-01T10:00:00Z',
            },
          ],
        },
      });
      expect(el().querySelector('app-watch-log')).toBeNull();
      expect(el().querySelector('.running .progress')?.textContent).toBe('S2E5 of 8 · 13/24 episodes');
      expect(el().querySelector('button.start')).toBeNull();
    });

    it('starting a watchthrough posts it, with a progress checked against the seasons first', async () => {
      await render(NORMAL_FIELDS, lost(), { watchthroughs: { seasons, items: [] } });
      const season = el().querySelector('.season') as HTMLInputElement;
      const episode = el().querySelector('.episode') as HTMLInputElement;
      season.value = '2';
      episode.value = '9';
      (el().querySelector('button.start') as HTMLButtonElement).click();
      await fixture.whenStable();
      expect(el().querySelector('.problem')?.textContent).toContain('only 8 episodes');
      http.expectNone('/api/entries/e1/watchthroughs');

      episode.value = '5';
      (el().querySelector('button.start') as HTMLButtonElement).click();
      const post = watchRequest('/api/entries/e1/watchthroughs');
      expect(post.request.method).toBe('POST');
      expect(post.request.body).toEqual({ startedOn: localDate(), currentSeason: 2, currentEpisode: 5 });
      post.flush({ id: 'p1', status: 'IN_PROGRESS', createdAt: '2024-01-01T10:00:00Z' });
      http.expectOne('/api/entries/e1').flush({ ...lost(), status: 'WATCHED', watchthroughStatus: 'IN_PROGRESS' });
      watchRequest('/api/entries/e1/watchthroughs').flush({ seasons, items: [] });
    });

    it("U7: the add flow's note when the start failed shows over the watchthrough panel until one is started", async () => {
      const note = 'Added to your watchlist, but the watchthrough could not be started (The server had a problem). Start it below.';
      vi.spyOn(TestBed.inject(Router), 'currentNavigation').mockReturnValue({
        extras: { state: { [START_NOTE_STATE]: note } },
      } as unknown as Navigation);
      await render(NORMAL_FIELDS, lost(), { watchthroughs: { seasons, items: [] } });
      const shown = () => el().querySelector('.start-note');
      expect(shown()?.getAttribute('role')).toBe('alert');
      expect(shown()?.textContent?.trim()).toBe(note);
      expect(shown()?.nextElementSibling?.tagName).toBe('APP-WATCHTHROUGH-PANEL');
      (el().querySelector('button.start') as HTMLButtonElement).click();
      watchRequest('/api/entries/e1/watchthroughs').flush({ id: 'p1', status: 'IN_PROGRESS', createdAt: '2024-01-01T10:00:00Z' });
      http.expectOne('/api/entries/e1').flush({ ...lost(), status: 'WATCHED', watchthroughStatus: 'IN_PROGRESS' });
      watchRequest('/api/entries/e1/watchthroughs').flush({ seasons, items: [] });
      await fixture.whenStable();
      expect(shown()).toBeNull();
    });

    it('no note without one in the navigation state', async () => {
      await render(NORMAL_FIELDS, lost(), { watchthroughs: { seasons, items: [] } });
      expect(el().querySelector('.start-note')).toBeNull();
    });

    it('updates progress and finishes through the watch service', async () => {
      const running = {
        id: 'p1',
        status: 'IN_PROGRESS' as const,
        currentSeason: 1,
        currentEpisode: 2,
        createdAt: '2024-01-01T10:00:00Z',
      };
      await render(NORMAL_FIELDS, lost(), { watchthroughs: { seasons, items: [running] } });
      (el().querySelector('.season') as HTMLInputElement).value = '3';
      (el().querySelector('.episode') as HTMLInputElement).value = '1';
      (el().querySelector('button.update') as HTMLButtonElement).click();
      const put = http.expectOne('/api/entries/e1/watchthroughs/p1/progress');
      expect(put.request.method).toBe('PUT');
      expect(put.request.body).toEqual({ currentSeason: 3, currentEpisode: 1 });
      put.flush(running);
      http.expectOne('/api/entries/e1').flush(lost());
      watchRequest('/api/entries/e1/watchthroughs').flush({ seasons, items: [running] });
      await fixture.whenStable();

      (el().querySelector('button.finish') as HTMLButtonElement).click();
      const finish = http.expectOne('/api/entries/e1/watchthroughs/p1/finish');
      expect(finish.request.method).toBe('POST');
      finish.flush({ ...running, status: 'FINISHED' });
      http.expectOne('/api/entries/e1').flush(lost());
      watchRequest('/api/entries/e1/watchthroughs').flush({ seasons, items: [{ ...running, status: 'FINISHED' }] });
      await fixture.whenStable();
      // the finished one is listed as earlier, and a new one can start
      expect(el().querySelector('.past')?.textContent).toContain('Finished');
      expect(el().querySelector('button.start')).not.toBeNull();
    });

    it('shows the backend rejection of a progress as an error', async () => {
      const running = { id: 'p1', status: 'IN_PROGRESS' as const, createdAt: '2024-01-01T10:00:00Z' };
      await render(NORMAL_FIELDS, lost(), { watchthroughs: { seasons: [], items: [running] } });
      (el().querySelector('.season') as HTMLInputElement).value = '1';
      (el().querySelector('.episode') as HTMLInputElement).value = '2';
      (el().querySelector('button.update') as HTMLButtonElement).click();
      http
        .expectOne('/api/entries/e1/watchthroughs/p1/progress')
        .flush({ errors: { currentEpisode: 'Season 1 has only 1 episodes' } }, { status: 400, statusText: 'Bad Request' });
      await fixture.whenStable();
      expect(el().querySelector('.watchthroughs .error')?.textContent).toContain('only 1 episodes');
    });
  });

  describe('cast (step 13)', () => {
    const sellers = { id: 'p1', name: 'Peter Sellers', tmdbPersonId: 12446 };
    const roles: CastRole[] = [
      { id: 'r1', person: sellers, character: 'Mandrake', voice: false, order: 0 },
      { id: 'r2', person: sellers, character: 'Dr. Strangelove', voice: true, order: 0 },
    ];

    it('lists the roles with picture stand-in, character and voice mark', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Dr. Strangelove'), tmdbId: 935 }, { cast: roles });
    await showTab('cast');
      expect(el().querySelectorAll('[data-section=cast] [data-role]').length).toBe(2);
      expect(el().querySelector('[data-role=r1] .character')?.textContent).toContain('as Mandrake');
      expect(el().querySelector('[data-role=r2] .voice-mark')).not.toBeNull();
      expect(el().querySelector('[data-role=r1] .voice-mark')).toBeNull();
      // The actor of two roles shows once (step 31): the picture sits in the actor's group, not on a role line.
      expect(el().querySelectorAll('[data-section=cast] [data-person]').length).toBe(1);
      expect(el().querySelector('[data-person=p1] .role-count')?.textContent).toContain('2 roles');
      expect(el().querySelector('[data-person=p1] button.stand-in')).toBeNull();
      expect(el().querySelector('[data-person=p1] .stand-in')).not.toBeNull();
    });

    it('says how to add actors when there are none', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    await showTab('cast');
      expect(el().querySelector('[data-section=cast]')?.textContent).toContain('Add them from TMDB on the comparison screen');
    });

    it('saves a role edit and loads the cast again', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { cast: roles });
    await showTab('cast');
      (el().querySelector('[data-role=r1] button.edit') as HTMLButtonElement).click();
      fixture.detectChanges();
      const input = el().querySelector('[data-role=r1] .role-edit input') as HTMLInputElement;
      input.value = '  Lionel ';
      input.dispatchEvent(new Event('input'));
      (el().querySelector('[data-role=r1] button.save') as HTMLButtonElement).click();
      const patch = http.expectOne('/api/entries/e1/cast/r1');
      expect(patch.request.method).toBe('PATCH');
      expect(patch.request.body).toEqual({ character: 'Lionel', voice: false });
      patch.flush({ ...roles[0], character: 'Lionel' });
      http.expectOne('/api/entries/e1/cast').flush([{ ...roles[0], character: 'Lionel' }, roles[1]]);
      await fixture.whenStable();
      expect(el().querySelector('[data-role=r1] .character')?.textContent).toContain('as Lionel');
    });

    it('removes a role only after asking', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { cast: roles });
    await showTab('cast');
      const page = fixture.componentInstance;
      page.confirm = () => false;
      (el().querySelector('[data-role=r1] button.remove') as HTMLButtonElement).click();
      http.expectNone('/api/entries/e1/cast/r1');
      page.confirm = () => true;
      (el().querySelector('[data-role=r1] button.remove') as HTMLButtonElement).click();
      const del = http.expectOne('/api/entries/e1/cast/r1');
      expect(del.request.method).toBe('DELETE');
      del.flush(null);
      http.expectOne('/api/entries/e1/cast').flush([roles[1]]);
      await fixture.whenStable();
      expect(el().querySelectorAll('[data-role]').length).toBe(1);
    });

    it("removes one of an actor's two roles: asks with the actor and that character, deletes that role only (step 31)", async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { cast: roles });
      await showTab('cast');
      const page = fixture.componentInstance;
      const asked: string[] = [];
      page.confirm = (message) => {
        asked.push(message);
        return true;
      };
      (el().querySelector('[data-role=r2] button.remove') as HTMLButtonElement).click();
      expect(asked).toEqual(['Remove Peter Sellers as Dr. Strangelove from the cast?']);
      const del = http.expectOne('/api/entries/e1/cast/r2');
      expect(del.request.method).toBe('DELETE');
      del.flush(null);
      http.expectOne('/api/entries/e1/cast').flush([roles[0]]);
      await fixture.whenStable();
      // The actor stays with the other role, now as a plain row.
      expect(el().querySelectorAll('[data-role]').length).toBe(1);
      expect(el().querySelector('[data-person=p1]')?.getAttribute('data-role')).toBe('r1');
      expect(el().querySelector('.role-count')).toBeNull();
    });

    it('adds an actor by hand and loads the cast again (D4)', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Home video'));
    await showTab('cast');
      fixture.componentInstance.addRole({ person: { name: 'Aunt Mary' }, character: null, voice: false });
      const post = http.expectOne('/api/entries/e1/cast');
      expect(post.request.method).toBe('POST');
      expect(post.request.body).toEqual({ person: { name: 'Aunt Mary' }, character: null, voice: false });
      post.flush({ id: 'r9', person: { id: 'p9', name: 'Aunt Mary' }, voice: false });
      http.expectOne('/api/entries/e1/cast').flush([{ id: 'r9', person: { id: 'p9', name: 'Aunt Mary' }, voice: false }]);
      await fixture.whenStable();
      expect(el().querySelector('[data-role=r9] .name')?.textContent).toContain('Aunt Mary');
      fixture.componentInstance.searchActors('aun');
      http.expectOne((r) => r.url === '/api/people').flush([{ id: 'p9', name: 'Aunt Mary' }]);
    });

    it('says an actor + character pair is already in the cast and sends nothing (D4 follow-up)', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Dr. Strangelove'), tmdbId: 935 }, {
        cast: [...roles, { id: 'r3', person: sellers, voice: false }],
      });
    await showTab('cast');
      const messages: string[] = [];
      fixture.componentInstance.alert = (m) => messages.push(m);
      const add = fixture.debugElement.query(By.directive(CastAddComponent)).componentInstance as CastAddComponent;
      for (const [character, expected] of [
        ['  mandrake ', 'Peter Sellers as Mandrake'],
        ['DR.  STRANGELOVE', 'Peter Sellers as Dr. Strangelove'],
        [' ', 'Peter Sellers without a character'],
      ]) {
        add.pick(sellers);
        add['character'].set(character);
        expect(add.submit()).toBe(false);
        expect(messages.pop()).toBe(`${expected} is already in this entry's cast. It is not added again.`);
      }
      http.expectNone((r) => r.method === 'POST');
      add.pick({ id: 'p2', name: 'George C. Scott' });
      add['character'].set('Mandrake');
      expect(add.submit()).toBe(true);
      expect(http.expectOne((r) => r.method === 'POST').request.body).toEqual({
        person: { id: 'p2' },
        character: 'Mandrake',
        voice: false,
      });
      expect(messages).toEqual([]);
    });
  });

  describe('ranking (step 23.8)', () => {
    const scored = (): Entry => ({
      ...normalEntry('e1', 'Heat'),
      score: 7.44,
      certainty: 65,
      scoreRange: { low: 6.9, high: 7.8 },
    });

    it('shows the score beside the title as a button with the details in its popover', async () => {
      await render(NORMAL_FIELDS, scored());
      const badge = el().querySelector('app-entry-hero app-score-badge') as HTMLElement;
      expect(badge.getAttribute('data-variant')).toBe('page');
      expect(badge.querySelector('button.score')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Score 7.4');
    });

    it('"Unranked" for an eligible entry without rounds, nothing without watch history', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), unranked: true });
      expect(el().querySelector('app-entry-hero app-score-badge')?.textContent?.trim()).toBe('Unranked');
      fixture.componentInstance.entry.set(normalEntry('e1', 'Heat'));
      await fixture.whenStable();
      expect(el().querySelector('app-score-badge')).toBeNull();
    });

    it("a movie's first viewing: the status is read before it is sent, then the rounds open with the entry", async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry').mockResolvedValue(0);
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      const status = http.expectOne('/api/ranking/status');
      http.expectNone('/api/entries/e1/watch-events'); // not before the status is known
      const settled = { needsRounds: false, canRank: true, unranked: 0 };
      status.flush(settled);
      http.expectOne('/api/entries/e1/watch-events').flush({ id: 'w1', watchedOn: '2024-06-01', createdAt: 'x' });
      http.expectOne('/api/entries/e1').flush({ ...normalEntry('e1', 'Heat'), unranked: true });
      http.expectOne('/api/entries/e1/watch-events').flush([]);
      await fixture.whenStable();
      expect(rank).toHaveBeenCalledWith('e1', settled);
    });

    it("a series' first watchthrough opens its rounds too; a failed status read means 1 round (null)", async () => {
      const lost: Entry = { ...normalEntry('e1', 'Lost'), type: 'SERIES', status: 'WANT_TO_WATCH' };
      await render(NORMAL_FIELDS, lost, { watchthroughs: { seasons: [], items: [] } });
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry').mockResolvedValue(0);
      (el().querySelector('button.start') as HTMLButtonElement).click();
      http.expectOne('/api/ranking/status').flush(null, { status: 500, statusText: 'Server Error' });
      http.expectOne('/api/entries/e1/watchthroughs').flush({ id: 'p1', status: 'IN_PROGRESS', createdAt: 'x' });
      http.expectOne('/api/entries/e1').flush({ ...lost, unranked: true, watchthroughStatus: 'IN_PROGRESS' });
      http.expectOne('/api/entries/e1/watchthroughs').flush({ seasons: [], items: [] });
      await fixture.whenStable();
      expect(rank).toHaveBeenCalledWith('e1', null);
    });

    it('an entry that already takes part reads no status and opens nothing on another viewing', async () => {
      await render(NORMAL_FIELDS, scored());
    await showTab('watching');
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry');
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      http.expectNone('/api/ranking/status');
      http.expectOne('/api/entries/e1/watch-events').flush({ id: 'w2', watchedOn: '2024-06-01', createdAt: 'x' });
      http.expectOne('/api/entries/e1').flush(scored());
      http.expectOne('/api/entries/e1/watch-events').flush([]);
      expect(rank).not.toHaveBeenCalled();
    });

    it('a viewing that leaves the entry outside the ranking opens nothing', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry');
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      http.expectOne('/api/ranking/status').flush({ needsRounds: true, canRank: true, unranked: 1 });
      http
        .expectOne('/api/entries/e1/watch-events')
        .flush({ errors: { note: 'too long' } }, { status: 400, statusText: 'Bad Request' });
      await fixture.whenStable();
      expect(rank).not.toHaveBeenCalled();
    });

    it('the entry loads again when a ranking overlay closed', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), unranked: true });
      const overlay = TestBed.inject(RankingOverlayService);
      (overlay as unknown as { closedSubject: { next(n: number): void } }).closedSubject.next(1);
      http.expectOne('/api/entries/e1').flush(scored());
      await fixture.whenStable();
      expect(el().querySelector('app-score-badge .value')?.textContent).toBe('7.4');
    });
  });
  describe('tabs (step 26)', () => {
    const scored = (): Entry => ({ ...normalEntry('e1', 'Heat'), score: 7.4, certainty: 65, scoreRange: { low: 7, high: 8 } });
    const series = (over: Partial<Entry>): Entry => ({ ...normalEntry('e1', 'Lost'), type: 'SERIES', ...over });
    const selected = () => el().querySelector('[role=tab][aria-selected=true]')?.getAttribute('data-tab');
    const panel = () => el().querySelector('[role=tabpanel]') as HTMLElement;

    it('four tabs in one row: Overview and Cast, then Watch log and Collections; one panel, the selected tab\'s, labelled by it', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      const tablist = el().querySelector('[role=tablist]') as HTMLElement;
      expect(tablist.getAttribute('aria-label')).toBe('Entry sections');
      expect([...el().querySelectorAll('[role=tab] .label')].map((t) => t.textContent)).toEqual([
        'Overview',
        'Cast',
        'Watch log',
      ]);
      expect(el().querySelectorAll('[role=tabpanel]').length).toBe(1);
      const tab = el().querySelector('[data-tab=watching]') as HTMLElement;
      expect(panel().dataset['section']).toBe('watching');
      expect(panel().getAttribute('aria-labelledby')).toBe(tab.id);
      expect(tab.getAttribute('aria-controls')).toBe(panel().id);
      // no Options tab: the options are in the hero's menu
      expect(el().querySelector('[data-tab=options]')).toBeNull();
    });

    it('opens on Watching for an entry never watched (no watch history)', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(selected()).toBe('watching');
      await render(NORMAL_FIELDS, series({ status: 'WANT_TO_WATCH' }));
      expect(selected()).toBe('watching');
      expect(panel().querySelector('app-watchthrough-panel')).not.toBeNull();
    });

    it('opens on Overview for a watched entry, on Watching while a watchthrough runs', async () => {
      await render(NORMAL_FIELDS, scored());
      expect(selected()).toBe('overview');
      expect(panel().querySelector('dl.fields')).not.toBeNull();
      await render(NORMAL_FIELDS, series({ unranked: true, watchthroughStatus: 'IN_PROGRESS' }));
      expect(selected()).toBe('watching');
      await render(NORMAL_FIELDS, series({ unranked: true, watchthroughStatus: 'FINISHED' }));
      expect(selected()).toBe('overview');
    });

    it('?tab= overrides the default; a value that names no tab is ignored', async () => {
      query = { tab: 'cast' };
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(selected()).toBe('cast');
      expect(panel().dataset['section']).toBe('cast');
      query = { tab: 'options' };
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(selected()).toBe('watching');
    });

    it('picking a tab shows its panel and writes ?tab= in place of the history entry', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await showTab('cast');
      expect(navigate).toHaveBeenCalledWith([], {
        queryParams: { tab: 'cast' },
        queryParamsHandling: 'merge',
        replaceUrl: true,
      });
      expect(selected()).toBe('cast');
      expect(panel().dataset['section']).toBe('cast');
      expect(el().querySelector('app-watch-log')).toBeNull();
    });

    it('the Cast tab shows the count of roles once the cast is loaded', async () => {
      const role = (id: string): CastRole => ({ id, person: { id: 'p' + id, name: 'Al ' + id }, voice: false });
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { cast: [role('r1'), role('r2')] });
      expect(el().querySelector('[data-tab=cast] .count')?.textContent).toBe('2');
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(el().querySelector('[data-tab=cast] .count')?.textContent).toBe('0');
    });

    it('a dot on the Overview tab while a fact needs input', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat')); // the description needs input
      expect(el().querySelector('[data-tab=overview] .marker')).not.toBeNull();
      expect(el().querySelector('[data-tab=overview]')?.textContent).toContain('(needs input)');
      const known = { ...normalEntry('e1', 'x').fieldStates, description: 'KNOWN' as const };
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), description: 'A heist.', fieldStates: known });
      expect(el().querySelector('[data-tab=overview] .marker')).toBeNull();
    });

    it('the tab stays when the entry loads again after a watch change', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry').mockResolvedValue(0);
      (el().querySelector('.log-button') as HTMLButtonElement).click();
      watchRequest('/api/entries/e1/watch-events').flush({ id: 'w1', watchedOn: '2024-06-01', createdAt: 'x' });
      // now with watch history: its default would be Overview
      http.expectOne('/api/entries/e1').flush({ ...normalEntry('e1', 'Heat'), unranked: true });
      watchRequest('/api/entries/e1/watch-events').flush([]);
      await fixture.whenStable();
      expect(selected()).toBe('watching');
    });

    it('a series has no progress action on the head: its progress is set on the Watch log tab', async () => {
      await render(NORMAL_FIELDS, { ...series({ unranked: true, watchthroughStatus: 'IN_PROGRESS' }) });
      expect(el().querySelector('app-entry-hero button.primary')).toBeNull();
      expect(el().querySelector('[data-section=watching] app-watchthrough-panel')).not.toBeNull();
    });
  });

  describe('tags (step 26)', () => {
    const TAGS = [
      { id: 't1', name: 'crime' },
      { id: 't2', name: 'Comedy' },
      { id: 't3', name: 'comfort' },
      { id: 't4', name: 'sitcom' },
    ];
    const adderInput = () => el().querySelector('app-tag-adder input[role=combobox]') as HTMLInputElement | null;
    const offered = () =>
      [...el().querySelectorAll('app-tag-adder [role=option] .name')].map((o) => o.textContent?.trim());
    const chips = () => [...el().querySelectorAll('mat-chip.tag')].map((c) => c.getAttribute('data-label'));

    /** Opens the adder and answers its tag list with `tags`. */
    async function openAdder(tags: object[] = TAGS): Promise<void> {
      (el().querySelector('app-tag-adder button.add-pill') as HTMLButtonElement).click();
      const req = http.expectOne((r) => r.url === '/api/tags');
      expect(req.request.params.get('q')).toBe('');
      expect(req.request.params.get('limit')).toBe('500');
      req.flush(tags);
      await fixture.whenStable();
    }

    async function type(text: string): Promise<void> {
      adderInput()!.value = text;
      adderInput()!.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    }

    async function enter(): Promise<void> {
      adderInput()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      await fixture.whenStable();
    }

    function tagPatch(body: unknown) {
      const req = http.expectOne((r) => r.method === 'PATCH' && r.url === '/api/entries/e1');
      expect(req.request.body).toEqual(body);
      return req;
    }

    it('the tags row is always there and ends with the + Tag pill, also without tags', async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tags: [] });
      await showTab('overview');
      expect(el().querySelector('.label-group.tags .label-title')?.textContent).toBe('Tags');
      expect(el().querySelector('.label-group.tags button.add-pill')?.textContent).toContain('Tag');
      expect(chips()).toEqual([]);
    });

    it('offers the tags of /api/tags fuzzily, without those on the entry; Enter adds one and saves at once', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await showTab('overview');
      await openAdder();
      await type('com');
      expect(offered()).toEqual(['Comedy', 'comfort', 'sitcom', 'Add new tag "com"']);
      await type('crim');
      expect(offered()).toEqual(['Add new tag "crim"']);
      await type('cmdy');
      await enter();
      // shown right away; the whole list goes through the entry update, as names
      expect(chips()).toEqual(['crime', 'Comedy']);
      const saved = { ...normalEntry('e1', 'Heat'), tags: [{ id: 't2', name: 'Comedy' }, { id: 't1', name: 'crime' }] };
      tagPatch({ tags: ['crime', 'Comedy'] }).flush(saved);
      await fixture.whenStable();
      expect(chips()).toEqual(['Comedy', 'crime']);
      // the adder stays open for the next one
      expect(adderInput()).not.toBeNull();
      expect(el().querySelector('.page-error')).toBeNull();
    });

    it('"Add new tag" creates a tag by its name; several in a row are saved one after the other', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await showTab('overview');
      await openAdder();
      await type('rainy day');
      expect(offered()).toEqual(['Add new tag "rainy day"']);
      await enter();
      await type('sitc');
      await enter();
      expect(chips()).toEqual(['crime', 'rainy day', 'sitcom']);
      // the second waits for the first and carries both
      const first = tagPatch({ tags: ['crime', 'rainy day'] });
      http.expectNone((r) => r.method === 'PATCH');
      first.flush({ ...normalEntry('e1', 'Heat'), tags: [{ id: 't1', name: 'crime' }, { id: 't9', name: 'rainy day' }] });
      await fixture.whenStable();
      // an earlier answer does not take back the later tag
      expect(chips()).toEqual(['crime', 'rainy day', 'sitcom']);
      tagPatch({ tags: ['crime', 'rainy day', 'sitcom'] }).flush({
        ...normalEntry('e1', 'Heat'),
        tags: [{ id: 't1', name: 'crime' }, { id: 't9', name: 'rainy day' }, { id: 't4', name: 'sitcom' }],
      });
      await fixture.whenStable();
      expect(chips()).toEqual(['crime', 'rainy day', 'sitcom']);
    });

    it("a chip's × removes the tag and saves at once; removing the last sends an empty list as null", async () => {
      await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tags: [TAGS[0], TAGS[1]] });
      await showTab('overview');
      const remove = (name: string) => el().querySelector(`[data-label="${name}"] button.tag-remove`) as HTMLButtonElement;
      expect(remove('crime').getAttribute('aria-label')).toBe('Remove tag crime');
      remove('crime').click();
      await fixture.whenStable();
      expect(chips()).toEqual(['Comedy']);
      tagPatch({ tags: ['Comedy'] }).flush({ ...normalEntry('e1', 'Heat'), tags: [TAGS[1]] });
      await fixture.whenStable();
      remove('Comedy').click();
      tagPatch({ tags: null }).flush({ ...normalEntry('e1', 'Heat'), tags: [] });
      await fixture.whenStable();
      expect(chips()).toEqual([]);
    });

    it('a failing save shows the error and loads the entry again, so the chips show what is saved', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await showTab('overview');
      await openAdder();
      await type('sitc');
      await enter();
      expect(chips()).toEqual(['crime', 'sitcom']);
      tagPatch({ tags: ['crime', 'sitcom'] }).flush(null, { status: 500, statusText: 'Server Error' });
      http.expectOne((r) => r.method === 'GET' && r.url === '/api/entries/e1').flush(normalEntry('e1', 'Heat'));
      await fixture.whenStable();
      expect(chips()).toEqual(['crime']);
      expect(el().querySelector('.page-error')?.textContent).toContain('failed');
    });

    it('normal mode: a name only a hidden tag has is simply a new tag; nothing tells that one exists', async () => {
      // /api/tags answers only what the session may see: the hidden "secret" is not among them
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      await showTab('overview');
      await openAdder();
      await type('secret');
      expect(offered()).toEqual(['Add new tag "secret"']);
      await enter();
      // the backend links a visible "secret" (created if needed) and leaves hidden links as they are
      tagPatch({ tags: ['crime', 'secret'] }).flush({
        ...normalEntry('e1', 'Heat'),
        tags: [{ id: 't1', name: 'crime' }, { id: 't8', name: 'secret' }],
      });
      await fixture.whenStable();
      expect(chips()).toEqual(['crime', 'secret']);
      expect(el().querySelector('.page-error')).toBeNull();
      expect(el().querySelector('.labels')?.textContent).not.toMatch(/hidden|exists/i);
    });

    it.runIf(FULL_BUILD)('full mode: the hidden tags are part of the list it sends, and offered with their mark', async () => {
      await render(FULL_FIELDS, fullEntry('e1', 'Secret', false));
      await showTab('overview');
      await openAdder([{ id: 't7', name: 'velvet', hidden: true }]);
      expect(el().querySelector('app-tag-adder [data-name=velvet] + app-item-badge .hidden-icon')).not.toBeNull();
      (el().querySelector('[data-label=crime] button.tag-remove') as HTMLButtonElement).click();
      tagPatch({ tags: ['secret'] }).flush(fullEntry('e1', 'Secret', false));
      await fixture.whenStable();
    });
  });

  describe('collections (step 28.9)', () => {
    const marvel: Collection = {
      id: 'c1',
      name: 'Marvel',
      parentIds: [],
      topLevel: true,
      memberCount: 3,
      childCount: 0,
      entryCount: 3,
    };
    const phase1: Collection = { ...marvel, id: 'c2', name: 'Phase 1', memberCount: 1, entryCount: 1 };
    const tabButton = () => el().querySelector('[role=tab][data-tab=collections]') as HTMLButtonElement | null;
    const snack = () => document.querySelector('.mat-mdc-snack-bar-container');

    afterEach(() => {
      document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    });

    it('has no Collections tab while the entry is in none', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(tabButton()).toBeNull();
      expect(el().querySelector('[data-section=collections]')).toBeNull();
    });

    it('shows the tab with the count and a card per collection', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { collections: [marvel, phase1] });
      expect(tabButton()?.textContent).toContain('Collections');
      expect(tabButton()?.textContent).toContain('2');
      await showTab('collections');
      expect(el().querySelectorAll('[data-section=collections] app-collection-card').length).toBe(2);
      expect(el().querySelector('[data-section=collections]')?.textContent).toContain('Marvel');
    });

    it('?tab=collections selects the tab once the collections are known', async () => {
      query = { tab: 'collections' };
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { collections: [marvel] });
      expect(fixture.componentInstance.tab()).toBe('collections');
    });

    it('?tab=collections without collections shows the default tab', async () => {
      query = { tab: 'collections' };
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      expect(fixture.componentInstance.tab()).not.toBe('collections');
      expect(tabButton()).toBeNull();
    });

    /** Opens the card's menu and clicks Remove. */
    async function remove(): Promise<void> {
      (el().querySelector('[data-section=collections] button.more') as HTMLButtonElement).click();
      await fixture.whenStable();
      await vi.waitFor(() => expect(menuItem('[data-action=remove-from-collection]')).not.toBeNull());
      menuItem('[data-action=remove-from-collection]')!.click();
    }

    it('Remove takes the entry out at once with Undo when the collection keeps other members', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { collections: [marvel] });
      await showTab('collections');
      const confirm = vi.spyOn(fixture.componentInstance, 'confirm');
      await remove();
      http.expectOne('/api/collections').flush([marvel]);
      http.expectOne({ method: 'DELETE', url: '/api/collections/c1/entries/e1' }).flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne('/api/entries/e1/collections').flush([]);
      await fixture.whenStable();
      expect(confirm).not.toHaveBeenCalled();
      expect(snack()?.textContent).toContain('Removed "Heat" from Marvel.');
      expect(snack()?.textContent).toContain('Undo');
    });

    it('removing the entry from the last place of a collection asks first; the last removal selects Overview', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { collections: [phase1] });
      await showTab('collections');
      const confirm = vi.spyOn(fixture.componentInstance, 'confirm').mockReturnValue(false);
      await remove();
      http.expectOne('/api/collections').flush([phase1]);
      expect(confirm).toHaveBeenCalledOnce();
      // declined: nothing is sent
      confirm.mockReturnValue(true);
      await remove();
      http.expectOne('/api/collections').flush([phase1]);
      http.expectOne({ method: 'DELETE', url: '/api/collections/c2/entries/e1' }).flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne('/api/entries/e1/collections').flush([]);
      await fixture.whenStable();
      expect(tabButton()).toBeNull();
      expect(fixture.componentInstance.tab()).toBe('overview');
      expect(snack()?.textContent).toContain('Phase 1 was deleted.');
    });

    it('the hero menu adds to a collection; the first add offers Show, which selects the tab', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      const service = TestBed.inject(EntryCollectionsService);
      vi.spyOn(service, 'addTo').mockReturnValue(
        of({ collection: marvel, message: 'Added "Heat" to Marvel.', undo: () => of(null) }),
      );
      await openMenu();
      menuItem('.add-to-collection')!.click();
      http.expectOne('/api/entries/e1/collections').flush([marvel]);
      await fixture.whenStable();
      expect(snack()?.textContent).toContain('Added "Heat" to Marvel.');
      expect(tabButton()).not.toBeNull();
      const show = snack()!.querySelector('button') as HTMLButtonElement;
      expect(show.textContent).toContain('Show');
      show.click();
      await fixture.whenStable();
      expect(fixture.componentInstance.tab()).toBe('collections');
    });
  });

  describe('hiding an entry that is in collections (step 28.9)', () => {
    const refusal = {
      errors: { hidden: 'is in collections that are not hidden' },
      collections: [
        { id: 'c1', name: 'Marvel' },
        { id: 'c2', name: 'Phase 1' },
      ],
    };
    const conflict = { status: 409, statusText: 'Conflict' };
    const hiddenOf = () => (fixture.componentInstance.entry() as unknown as { hidden?: boolean } | null)?.hidden;
    const warning = () => document.querySelector('app-entry-conflict-warning');
    const press = async (cls: string) => {
      (warning()!.querySelector(`button.${cls}`) as HTMLButtonElement).click();
      await vi.waitFor(() => expect(warning()).toBeNull());
      await fixture.whenStable();
    };

    afterEach(() => {
      document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    });

    describe.runIf(FULL_BUILD)('full build', () => {
      async function hideFromMenu(): Promise<void> {
        await render(FULL_FIELDS, fullEntry('e1', 'Secret', false));
        await openMenu();
        (menuItem('.menu-option') as HTMLButtonElement).click();
        const req = http.expectOne('/api/entries/e1');
        expect(req.request.body).toEqual({ hidden: true });
        expect(req.request.params.has('forceHidden')).toBe(false);
        req.flush(refusal, conflict);
        await fixture.whenStable();
      }

      it('the hero item: the item springs back and the warning names the collections; Cancel sends nothing', async () => {
        await hideFromMenu();
        expect(hiddenOf()).toBe(false);
        expect(warning()?.textContent).toContain('Marvel, Phase 1');
        expect(warning()?.textContent).toContain('Force hidden');
        await press('cancel');
        expect(warning()).toBeNull();
        expect(hiddenOf()).toBe(false);
      });

      it('the hero item: Force hidden sends the same change with forceHidden and reloads the collections', async () => {
        await hideFromMenu();
        await press('force');
        const retry = http.expectOne((r) => r.url === '/api/entries/e1' && r.params.get('forceHidden') === 'true');
        expect(retry.request.method).toBe('PATCH');
        expect(retry.request.body).toEqual({ hidden: true });
        retry.flush(fullEntry('e1', 'Secret', true));
        http.expectOne('/api/entries/e1/collections').flush([]);
        await fixture.whenStable();
        expect(hiddenOf()).toBe(true);
      });

      it('the edit form: Cancel keeps the sheet and sends nothing, Force hidden sends it again', async () => {
        await render(FULL_FIELDS, fullEntry('e1', 'Secret', false));
        fixture.componentInstance.save({ hidden: true } as never);
        http.expectOne('/api/entries/e1').flush(refusal, conflict);
        await fixture.whenStable();
        expect(warning()).not.toBeNull();
        await press('cancel');
        expect(warning()).toBeNull();

        fixture.componentInstance.save({ hidden: true } as never);
        http.expectOne('/api/entries/e1').flush(refusal, conflict);
        await fixture.whenStable();
        await press('force');
        const retry = http.expectOne((r) => r.url === '/api/entries/e1' && r.params.get('forceHidden') === 'true');
        expect(retry.request.body).toEqual({ hidden: true });
        retry.flush(fullEntry('e1', 'Secret', true));
        http.expectOne('/api/entries/e1/collections').flush([]);
        await fixture.whenStable();
        expect(hiddenOf()).toBe(true);
      });
    });

    it.runIf(!FULL_BUILD)('the normal build treats a 409 as an ordinary error: no warning', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
      fixture.componentInstance.saveOptions({ hidden: true } as never);
      http.expectOne('/api/entries/e1').flush(refusal, conflict);
      await fixture.whenStable();
      expect(warning()).toBeNull();
      expect(Object.keys(fixture.componentInstance.errors()).length).toBeGreaterThan(0);
    });
  });

  it('step 30: loads the shorts and shows the hero Shorts button, + Short without any', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), {
      shorts: [
        { id: 's1', video: 'xizCjjwdhIw', title: 'Puppies' },
        { id: 's2', video: 'auQMz7wBCM0' },
      ],
    });
    expect(el().querySelector('app-entry-hero button.shorts')?.getAttribute('aria-label')).toBe('Open Shorts');
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().querySelector('app-entry-hero button.shorts')?.getAttribute('aria-label')).toBe('Add Short');
  });

  /** Opens the shorts dialog through the hero's button with `MatDialog.open` replaced; the stand-in's streams. */
  async function openShortsDialog() {
    const closed = new Subject<unknown>();
    const changed = new Subject<EntryShort[]>();
    const open = vi.spyOn(fixture.debugElement.injector.get(MatDialog), 'open').mockReturnValue({
      afterClosed: () => closed,
      componentInstance: { changed },
    } as unknown as ReturnType<MatDialog['open']>);
    (el().querySelector('app-entry-hero button.shorts') as HTMLButtonElement).click();
    await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(1));
    return { open, closed, changed };
  }
  const shortsButton = () => el().querySelector('app-entry-hero button.shorts') as HTMLButtonElement | null;

  it('step 30: the shorts button opens the shorts dialog with the list and reads the list again when it closes', async () => {
    const shorts: EntryShort[] = [{ id: 's1', video: 'xizCjjwdhIw' }];
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'), { shorts });
    const { open, closed } = await openShortsDialog();
    const config = open.mock.calls[0][1] as { data: { entryId: string; title: string; shorts: EntryShort[] }; panelClass: string };
    expect(config.data).toEqual({ entryId: 'e1', title: 'Heat', shorts });
    expect(config.panelClass).toBe('shorts-dialog');
    closed.next(undefined);
    closed.complete();
    // the short was removed elsewhere: the list read again on close turns the button into + Short
    expect(shortsButton()?.getAttribute('aria-label')).toBe('Open Shorts');
    http.expectOne('/api/entries/e1/shorts').flush([]);
    await fixture.whenStable();
    expect(shortsButton()?.getAttribute('aria-label')).toBe('Add Short');
  });

  it("step 30.12: the button follows the dialog's changes at once, before the dialog closes (same button element)", async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    const button = shortsButton()!;
    expect(button.getAttribute('aria-label')).toBe('Add Short');
    const { changed } = await openShortsDialog();

    // the first short added: + Short becomes Shorts while the dialog is still open
    changed.next([{ id: 's1', video: 'xizCjjwdhIw' }]);
    await fixture.whenStable();
    expect(shortsButton()).toBe(button);
    expect(button.getAttribute('aria-label')).toBe('Open Shorts');
    expect(button.textContent?.trim()).toBe('Shorts');

    // a second one and a move change nothing visible; the last one removed: back to + Short, still open
    changed.next([{ id: 's1', video: 'xizCjjwdhIw' }, { id: 's2', video: 'auQMz7wBCM0' }]);
    changed.next([]);
    await fixture.whenStable();
    expect(shortsButton()).toBe(button);
    expect(button.getAttribute('aria-label')).toBe('Add Short');
    http.expectNone('/api/entries/e1/shorts');
  });

  it("step 30.12: a change reported for one entry never lands on another entry's page", async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    const { changed, closed } = await openShortsDialog();
    fixture.componentInstance.entry.set(normalEntry('e2', 'Ronin'));
    fixture.componentInstance.shorts.set([]);
    changed.next([{ id: 's1', video: 'xizCjjwdhIw' }]);
    closed.next(undefined);
    http.expectOne('/api/entries/e1/shorts').flush([{ id: 's1', video: 'xizCjjwdhIw' }]);
    await fixture.whenStable();
    expect(fixture.componentInstance.shorts()).toEqual([]);
    expect(shortsButton()?.getAttribute('aria-label')).toBe('Add Short');
  });

  describe('similar (step 33)', () => {
    const heat = (): Entry => ({ ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    const theHeat: SimilarMedia = { tmdbId: 136795, type: 'MOVIE', title: 'The Heat', year: 2013, posterPath: '/h.jpg' };
    const inLibrary: SimilarMedia = { tmdbId: 14412, type: 'MOVIE', title: 'Body Heat', year: 1981, entryId: 'e2' };
    const selected = () => el().querySelector('[role=tab][aria-selected=true]')?.getAttribute('data-tab');
    const panel = () => el().querySelector('[role=tabpanel][data-section=similar]') as HTMLElement | null;
    const cards = () => Array.from(el().querySelectorAll<HTMLButtonElement>('app-similar-media button.card'));

    async function showSimilar(): Promise<void> {
      (el().querySelector('[role=tab][data-tab=similar]') as HTMLButtonElement).click();
      await fixture.whenStable();
    }

    async function answer(list: SimilarMedia[]): Promise<void> {
      http.expectOne('/api/entries/e1/similar-media').flush(list);
      await fixture.whenStable();
    }

    function openOverlay() {
      const closed = new Subject<unknown>();
      const open = vi
        .spyOn(fixture.debugElement.injector.get(MatDialog), 'open')
        .mockReturnValue({ afterClosed: () => closed } as unknown as ReturnType<MatDialog['open']>);
      return { open, closed };
    }

    it('the tab exists only for an entry with a TMDB id, after Cast and before the divider', async () => {
      await render(NORMAL_FIELDS, normalEntry('e1', 'By hand'));
      expect(el().querySelector('[data-tab=similar]')).toBeNull();
      await render(NORMAL_FIELDS, heat());
      expect([...el().querySelectorAll('[role=tab] .label')].map((t) => t.textContent)).toEqual([
        'Overview',
        'Cast',
        'Similar',
        'Watch log',
      ]);
      expect(el().querySelector('[data-tab=similar]')?.textContent).toContain('theaters');
      // nothing is loaded before the tab shows
      http.expectNone('/api/entries/e1/similar-media');
    });

    it('?tab=similar selects it and loads the list at once; without a TMDB id it is ignored', async () => {
      query = { tab: 'similar' };
      await render(NORMAL_FIELDS, normalEntry('e1', 'By hand'));
      expect(selected()).toBe('watching');
      http.expectNone('/api/entries/e1/similar-media');
      await render(NORMAL_FIELDS, heat());
      expect(selected()).toBe('similar');
      await answer([theHeat]);
      expect(cards().length).toBe(1);
    });

    it('loads the first time the tab shows (skeletons meanwhile), then keeps the list for the page', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      expect(panel()?.getAttribute('aria-busy')).toBe('true');
      expect(el().querySelectorAll('app-similar-media .skeleton').length).toBeGreaterThan(0);
      await answer([theHeat, inLibrary]);
      expect(panel()?.getAttribute('aria-busy')).toBe('false');
      expect(cards().map((c) => c.getAttribute('aria-label'))).toEqual(['The Heat, 2013', 'Body Heat, 1981']);
      expect(panel()?.textContent).toContain('This product uses the TMDB API');
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await showTab('cast');
      await showSimilar();
      http.expectNone('/api/entries/e1/similar-media');
      expect(cards().length).toBe(2);
    });

    it("shows TMDB's message with Try again when the list fails, and loads it again", async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      http
        .expectOne('/api/entries/e1/similar-media')
        .flush({ errors: { tmdb: 'TMDB is not reachable right now' } }, { status: 503, statusText: 'Service Unavailable' });
      await fixture.whenStable();
      const note = panel()?.querySelector('[role=alert]') as HTMLElement;
      expect(note.textContent).toContain('TMDB is not reachable right now');
      (note.querySelector('button.similar-retry') as HTMLButtonElement).click();
      await fixture.whenStable();
      await answer([theHeat]);
      expect(panel()?.querySelector('[role=alert]')).toBeNull();
      expect(cards().length).toBe(1);
    });

    it('says so when TMDB has no recommendations', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([]);
      expect(panel()?.querySelector('.similar-empty')?.textContent).toBe('TMDB has no recommendations for this title.');
      expect(cards().length).toBe(0);
    });

    it('a card opens the overlay with the card and the preview of its title', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat]);
      const { open } = openOverlay();
      cards()[0].click();
      expect(open).toHaveBeenCalledTimes(1);
      const config = open.mock.calls[0][1] as { data: { item: SimilarMedia; details: Observable<unknown> }; panelClass: string };
      expect(config.data.item).toEqual(theHeat);
      expect(config.panelClass).toBe('similar-overlay');
      // the details are the existing preview, asked for when the overlay subscribes
      config.data.details.subscribe();
      http.expectOne((r) => r.url === '/api/tmdb/preview' && r.params.get('tmdbId') === '136795' && r.params.get('type') === 'MOVIE').flush({});
    });

    it("Open in library goes to the entry's page", async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([inLibrary]);
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      const { closed } = openOverlay();
      cards()[0].click();
      closed.next('open');
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e2']);
    });

    /** The overlay closes with Add to library; the add dialog opens (its own chunk) and closes with `added`. */
    async function addThroughOverlay(added: unknown, outcome: unknown = undefined) {
      const overlayClosed = new Subject<unknown>();
      const addClosed = new Subject<unknown>();
      const open = vi
        .spyOn(fixture.debugElement.injector.get(MatDialog), 'open')
        .mockReturnValueOnce({ afterClosed: () => overlayClosed } as unknown as ReturnType<MatDialog['open']>)
        .mockReturnValueOnce({
          afterClosed: () => addClosed,
          componentInstance: { outcome: () => outcome },
        } as unknown as ReturnType<MatDialog['open']>);
      cards()[0].click();
      overlayClosed.next('add');
      await vi.waitFor(() => expect(open).toHaveBeenCalledTimes(2));
      addClosed.next(added);
      await fixture.whenStable();
      return open;
    }

    it('Add to library opens the add dialog for the title, the way of a picked TMDB result', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat]);
      const open = await addThroughOverlay(undefined);
      const config = open.mock.calls[1][1] as { data: unknown; panelClass: string; restoreFocus: boolean };
      expect(config.data).toEqual({ start: 'tmdb', tmdb: { tmdbId: 136795, type: 'MOVIE', title: 'The Heat' } });
      expect(config.panelClass).toBe('add-dialog');
      expect(config.restoreFocus).toBe(true);
      // closed without an add: the card stays as it was
      expect(fixture.componentInstance.similar()).toEqual([theHeat]);
    });

    it('after an add the card has the new entry, so the overlay then offers Open in library', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat, inLibrary]);
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await addThroughOverlay({ entryId: 'e7' });
      expect(fixture.componentInstance.similar()).toEqual([{ ...theHeat, entryId: 'e7' }, inLibrary]);
      http.expectNone('/api/entries/e1/similar-media');
      expect(document.querySelector('.mat-mdc-snack-bar-container')?.textContent).toContain('Added "The Heat" to your library.');
      expect(navigate).not.toHaveBeenCalled();
      // the card opens the overlay with the entry now
      vi.restoreAllMocks();
      const reopen = openOverlay().open;
      cards()[0].click();
      expect((reopen.mock.calls[0][1] as { data: { item: SimilarMedia } }).data.item.entryId).toBe('e7');
    });

    it("an add closed by Escape still counts (the wizard's outcome)", async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat]);
      await addThroughOverlay(undefined, { entryId: 'e8' });
      expect(fixture.componentInstance.similar()?.[0].entryId).toBe('e8');
    });

    it("a new series whose watchthrough could not start opens its page with the note, like the library's add", async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat]);
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await addThroughOverlay({ entryId: 'e7', note: 'Added to your watchlist, but ...' });
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e7'], { state: { [START_NOTE_STATE]: 'Added to your watchlist, but ...' } });
    });

    it('a new entry that takes part in the ranking gets its rounds', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([theHeat]);
      const rounds = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry').mockResolvedValue(0);
      await addThroughOverlay({ entryId: 'e7', ranking: { before: null } });
      expect(rounds).toHaveBeenCalledWith('e7', null);
    });

    it('closing the overlay any other way does nothing', async () => {
      await render(NORMAL_FIELDS, heat());
      await showSimilar();
      await answer([inLibrary]);
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      const { open, closed } = openOverlay();
      cards()[0].click();
      closed.next(undefined);
      expect(navigate).not.toHaveBeenCalled();
      expect(open).toHaveBeenCalledTimes(1);
    });
  });
});
