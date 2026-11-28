import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Entry } from '../../models/entry.model';
import { NORMAL_FIELDS, normalEntry, page } from '../../testing/test-entries';
import { localDate } from '../../utils/dates';
import { ListPage, MESSAGE_MS } from './list.page';

const SEARCH = '/api/entries/search';

const SEASONS = [
  { seasonNumber: 1, episodeCount: 9 },
  { seasonNumber: 2, episodeCount: 10 },
  { seasonNumber: 3, episodeCount: 8 },
];

const wt = (over: object = {}) => ({
  id: 'w1',
  status: 'IN_PROGRESS',
  startedOn: '2026-11-01',
  currentSeason: 2,
  currentEpisode: 4,
  createdAt: '2026-11-01T10:00:00Z',
  ...over,
});

describe('ListPage quick actions (the entries\' context menu)', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '', component: ListPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    localStorage.clear();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    http.verify();
  });

  const movie = (status: Entry['status'] = 'WANT_TO_WATCH'): Entry => ({ ...normalEntry('m1', 'Heat'), status });
  const series = (status: Entry['status'], watchthroughStatus?: Entry['watchthroughStatus']): Entry => ({
    ...normalEntry('s1', 'Severance'),
    type: 'SERIES',
    status,
    ...(watchthroughStatus ? { watchthroughStatus } : {}),
  });

  async function render(entries: Entry[], url = '/'): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url, ListPage);
    http.expectOne('/api/fields').flush(NORMAL_FIELDS);
    http.expectOne(SEARCH).flush(page(entries));
    await harness.fixture.whenStable();
  }

  const el = () => harness.routeNativeElement as HTMLElement;
  const moreOf = (title: string) => el().querySelector(`button.more[aria-label="Actions for ${title}"]`) as HTMLButtonElement;
  const menuItems = () => [...document.querySelectorAll('.library-menu .mat-mdc-menu-item.menu-action')] as HTMLButtonElement[];
  const menuTexts = () => menuItems().map((b) => b.querySelector('.menu-label')?.textContent?.trim());
  const icons = () => menuItems().map((b) => b.querySelector('mat-icon')?.textContent?.trim());
  const snack = () => document.querySelector('.mat-mdc-simple-snack-bar .mat-mdc-snack-bar-label')?.textContent?.trim();
  const undoButton = () => document.querySelector('.mat-mdc-snack-bar-action') as HTMLButtonElement | null;
  const inDialog = <T extends Element>(selector: string) => document.querySelector(`.cdk-overlay-container ${selector}`) as T | null;
  const call = (method: string, suffix: string) => http.expectOne((r) => r.method === method && r.url.endsWith(suffix));

  async function settle() {
    await harness.fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  /** Opens the menu of a row from its ⋮ button; a series being watched first reads its watchthroughs. */
  async function openMenu(title: string, watchthroughs?: object) {
    moreOf(title).click();
    if (watchthroughs) call('GET', '/watchthroughs').flush(watchthroughs);
    await settle();
  }

  /** Answers the reload every action ends with. */
  async function reloaded(entries: Entry[] = []): Promise<TestRequest> {
    await harness.fixture.whenStable();
    const req = http.expectOne(SEARCH);
    req.flush(page(entries));
    await settle();
    return req;
  }

  const watching = () => ({ items: [wt()], seasons: SEASONS });

  it('a movie not yet watched: Mark as watched logs a viewing for today; Undo deletes it and restores the watchlist', async () => {
    await render([movie()]);
    await openMenu('Heat');
    expect(menuTexts()).toEqual(['Mark as watched']);
    expect(icons()).toEqual(['check']);
    menuItems()[0].click();
    const post = call('POST', '/api/entries/m1/watch-events');
    expect(post.request.body).toEqual({ watchedOn: localDate() });
    post.flush({ id: 'ev1', watchedOn: localDate(), createdAt: '' });
    await settle();
    expect(snack()).toBe('Viewing of Heat added for today.');
    await reloaded([{ ...movie('WATCHED') }]);
    expect(document.activeElement).toBe(moreOf('Heat'));

    undoButton()!.click();
    call('DELETE', '/api/entries/m1/watch-events/ev1').flush(null);
    await settle();
    const patch = call('PATCH', '/api/entries/m1');
    expect(patch.request.body).toEqual({ status: 'WANT_TO_WATCH' });
    patch.flush({});
    await reloaded([movie()]);
  });

  it('a watched movie: Add a viewing', async () => {
    await render([movie('WATCHED')]);
    await openMenu('Heat');
    expect(menuTexts()).toEqual(['Add a viewing']);
    menuItems()[0].click();
    call('POST', '/api/entries/m1/watch-events').flush({ id: 'ev2', watchedOn: localDate(), createdAt: '' });
    await settle();
    expect(snack()).toBe('Viewing of Heat added for today.');
    await reloaded([movie('WATCHED')]);
    undoButton()!.click();
    call('DELETE', '/api/entries/m1/watch-events/ev2').flush(null);
    await reloaded([movie('WATCHED')]); // no status call: it was watched before
  });

  it('a series on the watchlist: Mark as watched starts and finishes a watchthrough; Undo deletes it', async () => {
    await render([series('WANT_TO_WATCH')]);
    await openMenu('Severance');
    expect(menuTexts()).toEqual(['Mark as watched']);
    menuItems()[0].click();
    const start = call('POST', '/api/entries/s1/watchthroughs');
    expect(start.request.body).toEqual({ startedOn: localDate() });
    start.flush(wt({ id: 'n1', currentSeason: undefined, currentEpisode: undefined }));
    const finish = call('POST', '/api/entries/s1/watchthroughs/n1/finish');
    expect(finish.request.body).toEqual({ finishedOn: localDate() });
    finish.flush(wt({ id: 'n1', status: 'FINISHED' }));
    await settle();
    expect(snack()).toBe('Started and finished a watchthrough of Severance.');
    await reloaded([series('WATCHED', 'FINISHED')]);
    undoButton()!.click();
    call('DELETE', '/api/entries/s1/watchthroughs/n1').flush(null);
    await settle();
    call('PATCH', '/api/entries/s1').flush({});
    await reloaded([series('WANT_TO_WATCH')]);
  });

  it('a watched series: only Start watching, a new watchthrough at S1 E1', async () => {
    await render([series('WATCHED', 'FINISHED')]);
    await openMenu('Severance');
    expect(menuTexts()).toEqual(['Start watching']);
    menuItems()[0].click();
    const start = call('POST', '/api/entries/s1/watchthroughs');
    expect(start.request.body).toEqual({ startedOn: localDate(), currentSeason: 1, currentEpisode: 1 });
    start.flush(wt({ id: 'n2', currentSeason: 1, currentEpisode: 1 }));
    await settle();
    expect(snack()).toBe('New watchthrough of Severance started at S1 E1.');
    await reloaded([series('WATCHED', 'IN_PROGRESS')]);
    http.expectOne('/api/continue-watching').flush([]);
  });

  describe('a series being watched', () => {
    async function open() {
      await render([series('WATCHED', 'IN_PROGRESS')]);
      http.expectOne('/api/continue-watching').flush([]);
      await harness.fixture.whenStable();
      await openMenu('Severance', watching());
    }
    /** The reload of a series being watched also asks for the progress. */
    async function reloadedWatching() {
      await reloaded([series('WATCHED', 'IN_PROGRESS')]);
      http.expectOne('/api/continue-watching').flush([]);
      await settle();
    }

    it('offers four items in order, with the single and the double triangle', async () => {
      await open();
      expect(menuTexts()).toEqual(['Mark as watched', 'Next episode', 'Next season', 'Update progress']);
      expect(icons()).toEqual(['check', 'play_arrow', 'fast_forward', 'edit']);
    });

    it('Mark as watched finishes the running watchthrough; Undo starts a new one at the same place', async () => {
      await open();
      menuItems()[0].click();
      call('POST', '/api/entries/s1/watchthroughs/w1/finish').flush(wt({ status: 'FINISHED' }));
      await settle();
      expect(snack()).toBe('Watchthrough of Severance finished.');
      await reloaded([series('WATCHED', 'FINISHED')]);
      undoButton()!.click();
      call('DELETE', '/api/entries/s1/watchthroughs/w1').flush(null);
      await settle();
      const start = call('POST', '/api/entries/s1/watchthroughs');
      expect(start.request.body).toEqual({ startedOn: '2026-11-01', currentSeason: 2, currentEpisode: 4 });
      start.flush(wt({ id: 'w2' }));
      await reloadedWatching();
    });

    it('Next episode moves one episode on; Undo sets the progress back', async () => {
      await open();
      menuItems()[1].click();
      const put = call('PUT', '/api/entries/s1/watchthroughs/w1/progress');
      expect(put.request.body).toEqual({ currentSeason: 2, currentEpisode: 5 });
      put.flush(wt({ currentEpisode: 5 }));
      await settle();
      expect(snack()).toBe('Severance moved to S2 E5');
      await reloadedWatching();
      undoButton()!.click();
      const back = call('PUT', '/api/entries/s1/watchthroughs/w1/progress');
      expect(back.request.body).toEqual({ currentSeason: 2, currentEpisode: 4 });
      back.flush(wt());
      await reloadedWatching();
    });

    it('Next season jumps to episode 1 of the next season and says what is skipped', async () => {
      await open();
      menuItems()[2].click();
      const put = call('PUT', '/api/entries/s1/watchthroughs/w1/progress');
      expect(put.request.body).toEqual({ currentSeason: 3, currentEpisode: 1 });
      put.flush(wt({ currentSeason: 3, currentEpisode: 1 }));
      await settle();
      expect(snack()).toBe('Severance jumped from S2 E4 to S3 E1. Episodes in between are skipped.');
      await reloadedWatching();
    });

    it('Update progress opens the dialog, checks the numbers and saves', async () => {
      await open();
      menuItems()[3].click();
      await settle();
      expect(inDialog('.heading')?.textContent).toBe('Update progress');
      expect(inDialog('.summary')?.textContent).toBe('Severance · now at S2 E4 · 3 seasons');
      const season = inDialog<HTMLInputElement>('input.season')!;
      const episode = inDialog<HTMLInputElement>('input.episode')!;
      expect([season.value, episode.value]).toEqual(['2', '4']);
      season.value = '4';
      season.dispatchEvent(new Event('input'));
      (inDialog('button.save') as HTMLButtonElement).click();
      await settle();
      expect(inDialog('.problem')?.textContent).toContain('Season 4 does not exist. This show has 3 seasons.');
      season.value = '3';
      season.dispatchEvent(new Event('input'));
      episode.value = '2';
      episode.dispatchEvent(new Event('input'));
      (inDialog('button.save') as HTMLButtonElement).click();
      await settle(); // the dialog closes first
      const put = call('PUT', '/api/entries/s1/watchthroughs/w1/progress');
      expect(put.request.body).toEqual({ currentSeason: 3, currentEpisode: 2 });
      put.flush(wt({ currentSeason: 3, currentEpisode: 2 }));
      await settle();
      expect(snack()).toBe('Progress of Severance set to S3 E2');
      await reloadedWatching();
      expect(document.activeElement).toBe(moreOf('Severance'));
    });

    it('Cancel in the dialog changes nothing and the focus goes back to the ⋮ button', async () => {
      await open();
      menuItems()[3].click();
      await settle();
      (inDialog('button.cancel') as HTMLButtonElement).click();
      await settle();
      http.expectNone(SEARCH);
      expect(document.activeElement).toBe(moreOf('Severance'));
    });

    it('hides Next episode and Next season at the very end', async () => {
      await render([series('WATCHED', 'IN_PROGRESS')]);
      http.expectOne('/api/continue-watching').flush([]);
      await harness.fixture.whenStable();
      await openMenu('Severance', { items: [wt({ currentSeason: 3, currentEpisode: 8 })], seasons: SEASONS });
      expect(menuTexts()).toEqual(['Mark as watched', 'Update progress']);
    });

    it('a failing watchthroughs request opens no menu and says so', async () => {
      await render([series('WATCHED', 'IN_PROGRESS')]);
      http.expectOne('/api/continue-watching').flush([]);
      await harness.fixture.whenStable();
      moreOf('Severance').click();
      call('GET', '/watchthroughs').flush(null, { status: 500, statusText: 'Server Error' });
      await settle();
      expect(menuItems()).toEqual([]);
      expect(el().querySelector('.error')?.textContent).toContain('Severance');
    });
  });

  it('a failing action is listed above the results and logs nothing', async () => {
    await render([movie()]);
    await openMenu('Heat');
    menuItems()[0].click();
    call('POST', '/api/entries/m1/watch-events').flush(null, { status: 500, statusText: 'Server Error' });
    await settle();
    expect(el().querySelector('.error')).not.toBeNull();
    expect(snack()).toBeUndefined();
    http.expectNone(SEARCH);
  });

  it('the message stays 15 seconds, politely, with Undo', async () => {
    await render([movie()]);
    const open = vi.spyOn(TestBed.inject(MatSnackBar), 'open');
    await openMenu('Heat');
    menuItems()[0].click();
    call('POST', '/api/entries/m1/watch-events').flush({ id: 'ev1', watchedOn: localDate(), createdAt: '' });
    await settle();
    expect(open).toHaveBeenCalledWith('Viewing of Heat added for today.', 'Undo', { duration: MESSAGE_MS, politeness: 'polite' });
    expect(MESSAGE_MS).toBe(15_000);
    await reloaded([movie('WATCHED')]);
  });

  it('Escape closes the menu and the focus goes back to the ⋮ button; nothing is called', async () => {
    await render([movie()]);
    await openMenu('Heat');
    menuItems()[0].dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    await settle();
    expect(document.activeElement).toBe(moreOf('Heat'));
    expect(moreOf('Heat').getAttribute('aria-expanded')).toBe('false');
    expect(menuItems()).toEqual([]);
  });

  it('a right-click on a card opens the menu; a card has no ⋮ button', async () => {
    await render([movie()], '/?view=cards');
    expect(el().querySelector('button.more')).toBeNull();
    el()
      .querySelector('.entry-row.card')!
      .dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 40, clientY: 50 }));
    await settle();
    expect(menuTexts()).toEqual(['Mark as watched']);
    menuItems()[0].click();
    call('POST', '/api/entries/m1/watch-events').flush({ id: 'ev1', watchedOn: localDate(), createdAt: '' });
    await reloaded([movie('WATCHED')]);
  });

  it('shows no "viewed" or "finished" text and no Watched pill on a watched entry', async () => {
    await render([movie('WATCHED'), series('WATCHED', 'FINISHED')]);
    expect(el().textContent).not.toMatch(/viewed|finished/i);
    expect(el().querySelector('app-status-pill')).toBeNull();
  });

  describe('Add to collection… (step 28.9)', () => {
    const comfort = { id: 'c', name: 'Comfort', parentIds: [], topLevel: true, memberCount: 2, childCount: 0, entryCount: 2 };

    /** Picks Comfort in the dialog the item opened (after the two reads it starts with). */
    async function pickComfort(): Promise<void> {
      call('GET', '/api/collections').flush([comfort]);
      call('GET', '/api/entries/m1/collections').flush([]);
      await settle();
      const field = inDialog<HTMLInputElement>('input')!;
      field.value = 'comf';
      field.dispatchEvent(new Event('input'));
      await settle();
      inDialog<HTMLElement>('[role=option]')!.click();
      await settle();
    }

    it('is the last item, after a divider, with the quick actions before it', async () => {
      await render([movie()]);
      await openMenu('Heat');
      const items = [...document.querySelectorAll('.library-menu .mat-mdc-menu-item')].map((b) => b.textContent?.trim());
      expect(items).toEqual(['checkMark as watched', 'collections_bookmarkAdd to collection…']);
      expect(document.querySelector('.library-menu mat-divider')).not.toBeNull();
      expect(document.querySelector('.library-menu [data-action=add-to-collection]')).not.toBeNull();
    });

    it('puts the entry into the picked collection with a message and Undo, and the focus goes back to the row', async () => {
      await render([movie()]);
      await openMenu('Heat');
      (document.querySelector('.library-menu .menu-add') as HTMLButtonElement).click();
      await pickComfort();
      call('PUT', '/api/collections/c/entries/m1').flush(null, { status: 204, statusText: 'No Content' });
      await settle();
      expect(snack()).toBe('Added "Heat" to Comfort.');
      await reloaded([movie()]);
      expect(document.activeElement).toBe(moreOf('Heat'));

      undoButton()!.click();
      call('DELETE', '/api/collections/c/entries/m1').flush(null, { status: 204, statusText: 'No Content' });
      await reloaded([movie()]);
    });

    it('cancelling the dialog changes nothing and puts the focus back', async () => {
      await render([movie()]);
      await openMenu('Heat');
      (document.querySelector('.library-menu .menu-add') as HTMLButtonElement).click();
      call('GET', '/api/collections').flush([comfort]);
      call('GET', '/api/entries/m1/collections').flush([]);
      await settle();
      inDialog<HTMLButtonElement>('.cancel')!.click();
      await settle();
      expect(snack()).toBeUndefined();
      expect(document.activeElement).toBe(moreOf('Heat'));
    });

    it('a failing call is listed above the results', async () => {
      await render([movie()]);
      await openMenu('Heat');
      (document.querySelector('.library-menu .menu-add') as HTMLButtonElement).click();
      await pickComfort();
      call('PUT', '/api/collections/c/entries/m1').flush(null, { status: 500, statusText: 'Server Error' });
      await settle();
      expect(el().textContent).toContain('could not be added');
    });
  });
});
