import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { Router, provideRouter } from '@angular/router';
import { MatTooltip } from '@angular/material/tooltip';
import { Entry } from '../../models/entry.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { fullEntry, normalEntry } from '../../testing/test-entries';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import {
  ItemProgress,
  LONG_PRESS_MS,
  LibraryItemComponent,
  LibraryItemView,
  LibraryMenuRequest,
} from './library-item.component';

describe('LibraryItemComponent', () => {
  let fixture: ComponentFixture<LibraryItemComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  async function render(entry: Entry, view: LibraryItemView = 'row', progress: ItemProgress | null = null) {
    fixture = TestBed.createComponent(LibraryItemComponent);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('view', view);
    fixture.componentRef.setInput('progress', progress);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const link = () => el().querySelector('a.entry-row') as HTMLAnchorElement;
  const pill = () => el().querySelector('app-status-pill');
  const bar = () => el().querySelector('[role=progressbar]');
  const byId = (id: string) => el().querySelector(`[id="${id}"]`);

  const series = (over: Partial<Entry> = {}): Entry => ({
    ...normalEntry('s1', 'Severance'),
    type: 'SERIES',
    releaseDate: '2022-02-18',
    status: 'WATCHED',
    watchthroughStatus: 'IN_PROGRESS',
    ...over,
  });
  const progress: ItemProgress = { currentSeason: 2, currentEpisode: 5, seasonEpisodes: 10, episodesWatched: 13, totalEpisodes: 24 };

  for (const view of ['row', 'card'] as const) {
    describe(`as a ${view}`, () => {
      it('is one link to the entry with the poster, the title and type and year', async () => {
        await render(normalEntry('e1', 'Heat'), view);
        expect(el().querySelectorAll('a').length).toBe(1);
        expect(link().getAttribute('href')).toBe('/entries/e1');
        expect(link().classList).toContain(view);
        expect(el().getAttribute('data-view')).toBe(view);
        expect(el().querySelector('app-poster')?.getAttribute('data-size')).toBe(view);
        expect(el().querySelector('app-clipped-text')?.textContent?.trim()).toBe('Heat');
        expect(el().querySelector('.meta')?.textContent?.trim()).toBe('Movie · 1995');
      });

      it('has no pill for Watched (nor without a status), the pill for Watchlist and Watching', async () => {
        await render(normalEntry('e1', 'Heat'), view); // WATCHED
        expect(pill()).toBeNull();
        await render({ ...normalEntry('e1', 'Heat'), status: undefined }, view);
        expect(pill()).toBeNull();
        await render({ ...normalEntry('e1', 'Heat'), status: 'WANT_TO_WATCH' }, view);
        expect(pill()?.textContent?.trim()).toBe('Watchlist');
        await render(series(), view, progress);
        expect(pill()?.textContent?.trim()).toBe('Watching');
      });

      it('a series being watched shows the episode and the progress bar', async () => {
        await render(series(), view, progress);
        expect(el().textContent).toContain('S2E5 of 10');
        expect(bar()?.getAttribute('aria-valuenow')).toBe('13');
        expect(bar()?.getAttribute('aria-valuemax')).toBe('24');
        expect(bar()?.getAttribute('aria-valuetext')).toBe('13 of 24 episodes');
        expect(bar()?.getAttribute('aria-label')).toBe('Episodes watched');
      });

      it('without season data: the episode without its count, no bar', async () => {
        await render(series(), view, { currentSeason: 2, currentEpisode: 5 });
        expect(el().textContent).toContain('S2E5');
        expect(el().textContent).not.toContain('S2E5 of');
        expect(bar()).toBeNull();
      });

      it('before the first progress update: no episode, the bar at 0 with season data', async () => {
        await render(series(), view, { totalEpisodes: 24 });
        expect(el().textContent).not.toMatch(/S\dE\d/);
        expect(bar()?.getAttribute('aria-valuetext')).toBe('0 of 24 episodes');
      });

      it('no episode and no bar for a series not being watched, a movie, or without progress data', async () => {
        await render(series({ watchthroughStatus: 'FINISHED' }), view, progress);
        expect(el().textContent).not.toContain('S2E5');
        expect(bar()).toBeNull();
        await render(series(), view, null);
        expect(el().textContent).not.toContain('S2E5');
        expect(bar()).toBeNull();
        await render(normalEntry('e1', 'Heat'), view, progress);
        expect(bar()).toBeNull();
      });

      it('step 23.8: the score with one decimal, "Unranked", or nothing without watch history', async () => {
        const score = () => el().querySelector('app-score-badge');
        await render({ ...normalEntry('e1', 'Heat'), score: 7.46, certainty: 81, scoreRange: { low: 7.1, high: 7.8 } }, view);
        expect(score()?.querySelector('.value')?.textContent).toBe('7.5');
        expect(score()?.getAttribute('data-variant')).toBe(view);
        expect(score()?.querySelector('button')).toBeNull(); // inside the link: no button of its own
        await render({ ...normalEntry('e1', 'Heat'), unranked: true }, view);
        expect(score()?.textContent?.trim()).toBe('Unranked');
        await render(normalEntry('e1', 'Heat'), view);
        expect(score()).toBeNull();
        expect(el().textContent).not.toMatch(/unranked|score/i);
      });

      it('step 23.8: the score and its details are read after the title', async () => {
        await render({ ...series(), score: 7.46, certainty: 81, scoreRange: { low: 7.1, high: 7.8 } }, view, progress);
        const described = link()
          .getAttribute('aria-describedby')!
          .split(' ')
          .map((id) => byId(id)?.textContent?.replace(/\s+/g, ' ').trim());
        expect(described.join(' | ')).toContain('Score 7.5, certainty 81 % (settled), likely between 7.1 and 7.8'); // spaces normalised
        await render({ ...series(), unranked: true }, view, progress);
        const unranked = link().getAttribute('aria-describedby')!.split(' ').map((id) => byId(id)?.textContent?.trim());
        expect(unranked).toContain('Unranked');
      });

      it('the tooltip with the full title is on the link only while the title is cut', async () => {
        await render(normalEntry('e1', 'A very long title that does not fit'), view);
        const tooltip = fixture.debugElement.query(By.css('a.entry-row')).injector.get(MatTooltip);
        expect(tooltip.message).toBe('A very long title that does not fit');
        expect(tooltip.disabled).toBe(true);
        const clipped = fixture.debugElement.query(By.directive(ClippedTextComponent)).componentInstance as ClippedTextComponent;
        clipped.cut.emit(true);
        await fixture.whenStable();
        expect(tooltip.disabled).toBe(false);
        clipped.cut.emit(false);
        await fixture.whenStable();
        expect(tooltip.disabled).toBe(true);
      });

      it('the cut state comes from the measured widths', async () => {
        const scroll = vi.spyOn(HTMLElement.prototype, 'scrollWidth', 'get').mockReturnValue(300);
        const client = vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(120);
        await render(normalEntry('e1', 'A very long title that does not fit'), view);
        await fixture.whenStable();
        const tooltip = fixture.debugElement.query(By.css('a.entry-row')).injector.get(MatTooltip);
        expect(tooltip.disabled).toBe(false);
        scroll.mockRestore();
        client.mockRestore();
      });

      it('its accessible name is the title; type and year, episode and pill are read after it', async () => {
        await render(series(), view, progress);
        const name = byId(link().getAttribute('aria-labelledby')!);
        expect(name?.textContent?.trim()).toBe('Severance');
        const described = link()
          .getAttribute('aria-describedby')!
          .split(' ')
          .map((id) => byId(id)?.textContent?.replace(/\s+/g, ' ').trim());
        expect(described.join(' | ')).toContain('Series · 2022');
        expect(described.join(' | ')).toContain('S2E5 of 10');
        expect(described).toContain('Watching');
      });

      it.runIf(FULL_BUILD)('the item badge marks a hidden entry after the title', async () => {
        await render(fullEntry('e2', 'Secret', true), view);
        expect(el().querySelector('.name .hidden-icon')).not.toBeNull();
        await render(fullEntry('e1', 'Heat', false), view);
        expect(el().querySelector('.hidden-icon')).toBeNull();
      });

      it.runIf(!FULL_BUILD)('the normal build has an empty badge slot after the title, even for full-mode data', async () => {
        await render(fullEntry('e2', 'Secret', true), view);
        const badge = el().querySelector('.name app-item-badge');
        expect(badge).not.toBeNull();
        expect(badge?.children.length).toBe(0);
        expect(el().textContent).not.toMatch(/hidden/i);
      });
    });
  }

  it('a row has the episode on its second line, a card on a line of its own', async () => {
    await render(series(), 'row', progress);
    expect(el().querySelector('.meta')?.textContent).toBe('Series · 2022 · S2E5 of 10');
    await render(series(), 'card', progress);
    expect(el().querySelector('.meta')?.textContent).toBe('Series · 2022');
    expect(el().querySelector('.episode')?.textContent).toBe('S2E5 of 10');
    // the card's pill sits on the poster, its bar at the bottom
    expect(el().querySelector('.cover app-status-pill')).not.toBeNull();
    expect(el().querySelector('.body > .foot > [role=progressbar]')).not.toBeNull();
    // the score too (step 23.8); a row has it on the title's line
    await render({ ...series(), unranked: true }, 'card', progress);
    expect(el().querySelector('.cover app-score-badge')).not.toBeNull();
    await render({ ...series(), unranked: true }, 'row', progress);
    expect(el().querySelector('.line app-score-badge')).not.toBeNull();
  });

  describe('asks for its context menu', () => {
    let requests: LibraryMenuRequest[];
    let navigate: ReturnType<typeof vi.spyOn>;
    beforeEach(() => {
      navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    });
    const more = () => el().querySelector('button.more') as HTMLButtonElement | null;
    async function renderWatching(view: LibraryItemView) {
      await render(normalEntry('e1', 'Heat'), view);
      requests = [];
      fixture.componentInstance.menuRequested.subscribe((r) => requests.push(r));
    }
    const touch = (type: string, x = 50, y = 20) =>
      el().dispatchEvent(Object.assign(new MouseEvent(type, { bubbles: true, clientX: x, clientY: y }), { pointerType: 'touch' }));

    it('a row has the ⋮ button "Actions for <title>", outside the link; a card has none', async () => {
      await renderWatching('row');
      expect(more()?.getAttribute('aria-label')).toBe('Actions for Heat');
      expect(more()?.getAttribute('aria-haspopup')).toBe('menu');
      expect(more()?.getAttribute('aria-expanded')).toBe('false');
      expect(link().contains(more())).toBe(false);
      fixture.componentRef.setInput('menuOpen', true);
      await fixture.whenStable();
      expect(more()?.getAttribute('aria-expanded')).toBe('true');
      await renderWatching('card');
      expect(more()).toBeNull();
    });

    it('from the ⋮ button, below it, without opening the entry', async () => {
      await renderWatching('row');
      vi.spyOn(more()!, 'getBoundingClientRect').mockReturnValue({ left: 300, bottom: 40 } as DOMRect);
      more()!.click();
      expect(requests).toEqual([{ x: 300, y: 40, source: 'button' }]);
    });

    for (const view of ['row', 'card'] as const) {
      it(`on a right-click on a ${view}, at the pointer, instead of the browser menu`, async () => {
        await renderWatching(view);
        const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 120, clientY: 30 });
        link().dispatchEvent(event);
        expect(event.defaultPrevented).toBe(true);
        expect(requests).toEqual([{ x: 120, y: 30, source: 'row' }]);
      });

      it(`on a touch long-press on a ${view}, and the click it ends with does not open the entry`, async () => {
        await renderWatching(view);
        vi.useFakeTimers();
        try {
          touch('pointerdown');
          vi.advanceTimersByTime(LONG_PRESS_MS - 1);
          expect(requests).toEqual([]);
          vi.advanceTimersByTime(1);
          expect(requests).toEqual([{ x: 50, y: 20, source: 'row' }]);
          const click = new MouseEvent('click', { bubbles: true, cancelable: true });
          link().dispatchEvent(click);
          expect(click.defaultPrevented).toBe(true);
          expect(navigate).not.toHaveBeenCalled();
          // a short tap, or a touch that moves (a scroll), opens nothing, and its click goes through
          touch('pointerdown');
          vi.advanceTimersByTime(100);
          touch('pointerup');
          touch('pointerdown');
          touch('pointermove', 50, 60);
          vi.advanceTimersByTime(LONG_PRESS_MS);
          expect(requests.length).toBe(1);
          link().dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
          expect(navigate).toHaveBeenCalledTimes(1);
        } finally {
          vi.useRealTimers();
        }
      });
    }

    it("asks once when the browser's long-press contextmenu comes before the timer", async () => {
      await renderWatching('card');
      vi.useFakeTimers();
      try {
        touch('pointerdown');
        vi.advanceTimersByTime(400);
        link().dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 50, clientY: 20 }));
        vi.advanceTimersByTime(LONG_PRESS_MS);
        expect(requests).toEqual([{ x: 50, y: 20, source: 'row' }]);
      } finally {
        vi.useRealTimers();
      }
    });

    it('with the menu key or Shift+F10 on the focused link, below it', async () => {
      await renderWatching('row');
      vi.spyOn(link(), 'getBoundingClientRect').mockReturnValue({ left: 10, bottom: 70 } as DOMRect);
      for (const init of [{ key: 'ContextMenu' }, { key: 'F10', shiftKey: true }]) {
        const event = new KeyboardEvent('keydown', { ...init, bubbles: true, cancelable: true });
        link().dispatchEvent(event);
        expect(event.defaultPrevented).toBe(true);
      }
      link().dispatchEvent(new KeyboardEvent('keydown', { key: 'F10', bubbles: true }));
      expect(requests).toEqual([
        { x: 10, y: 70, source: 'row' },
        { x: 10, y: 70, source: 'row' },
      ]);
    });

    it('a mouse press is no long-press', async () => {
      await renderWatching('row');
      vi.useFakeTimers();
      try {
        el().dispatchEvent(Object.assign(new MouseEvent('pointerdown', { bubbles: true }), { pointerType: 'mouse' }));
        vi.advanceTimersByTime(LONG_PRESS_MS * 2);
        expect(requests).toEqual([]);
      } finally {
        vi.useRealTimers();
      }
    });
  });
});
