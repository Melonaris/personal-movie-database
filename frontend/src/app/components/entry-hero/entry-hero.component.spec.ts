import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { Entry, EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { EntryHeroComponent } from './entry-hero.component';

describe('EntryHeroComponent', () => {
  let fixture: ComponentFixture<EntryHeroComponent>;
  let emitted: { trailer: string[]; edit: number; trash: number; options: EntryRequest[] };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  async function render(entry: Entry, fields: FieldDef[] = NORMAL_FIELDS) {
    fixture = TestBed.createComponent(EntryHeroComponent);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('fields', fields);
    emitted = { trailer: [], edit: 0, trash: 0, options: [] };
    const c = fixture.componentInstance;
    c.trailer.subscribe((k) => emitted.trailer.push(k));
    c.edit.subscribe(() => emitted.edit++);
    c.trash.subscribe(() => emitted.trash++);
    c.optionChanged.subscribe((o) => emitted.options.push(o));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const text = (selector: string) => el().querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
  async function openMenu(): Promise<void> {
    (el().querySelector('button.more-actions') as HTMLButtonElement).click();
    await fixture.whenStable();
  }
  const menuItem = (selector: string) => document.querySelector(`.mat-mdc-menu-panel ${selector}`) as HTMLElement | null;
  const series = (over: Partial<Entry> = {}): Entry => ({
    ...normalEntry('e1', 'Lost'),
    type: 'SERIES',
    runtimeMinutes: undefined,
    seasonCount: 6,
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, seasonCount: 'KNOWN' },
    ...over,
  });

  it('shows the poster (page size), the title and a meta line with the year, runtime and status pill', async () => {
    await render({ ...normalEntry('e1', 'Heat'), posterPath: '/abc.jpg' });
    const poster = el().querySelector('app-poster') as HTMLElement;
    expect(poster.dataset['size']).toBe('page');
    expect(poster.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w342/abc.jpg');
    expect(text('h2')).toBe('Heat');
    expect([...el().querySelectorAll('.meta-part')].map((p) => p.textContent)).toEqual(['1995', '2 h 50 min']);
    expect(el().querySelector('.meta [data-field=runtimeMinutes]')?.textContent).toBe('2 h 50 min');
    expect(el().querySelector('.meta app-status-pill')?.getAttribute('data-status')).toBe('watched');
  });

  it('a series shows its seasons; Watching while a watchthrough runs, Watchlist on the watchlist', async () => {
    await render(series({ watchthroughStatus: 'IN_PROGRESS' }));
    expect(el().querySelector('[data-field=seasonCount]')?.textContent).toBe('6 seasons');
    expect(el().querySelector('app-status-pill')?.getAttribute('data-status')).toBe('watching');
    await render(series({ status: 'WANT_TO_WATCH' }));
    expect(el().querySelector('app-status-pill')?.getAttribute('data-status')).toBe('watchlist');
  });

  it('the score sits beside the title only for an entry in the ranking', async () => {
    await render({ ...normalEntry('e1', 'Heat'), score: 7.44, certainty: 65, scoreRange: { low: 6.9, high: 7.8 } });
    expect(el().querySelector('.title-line app-score-badge')?.getAttribute('data-variant')).toBe('page');
    await render(normalEntry('e1', 'Heat'));
    expect(el().querySelector('app-score-badge')).toBeNull();
  });

  it('each genre chip opens the library filtered by it', async () => {
    await render({ ...normalEntry('e1', 'Heat'), genres: [{ id: 'g1', name: 'thriller' }] });
    const link = el().querySelector('.genres [data-label=thriller] a.browse') as HTMLAnchorElement;
    expect(new URL(link.href).pathname).toBe('/');
    expect(JSON.parse(new URL(link.href).searchParams.get('adv') ?? 'null')).toEqual({
      field: 'genre',
      cmp: 'IN',
      value: ['thriller'],
    });
    await render(normalEntry('e1', 'Heat'));
    expect(el().querySelector('.genres')).toBeNull();
  });

  it('the overview is clamped to 3 lines, with More / Less only when it is cut; none when it needs input', async () => {
    const known = { ...normalEntry('e1', 'x').fieldStates, description: 'KNOWN' as const };
    await render({ ...normalEntry('e1', 'Heat'), description: 'A heist.', fieldStates: known });
    const clipped = fixture.debugElement.query(By.directive(ClippedTextComponent));
    expect(clipped.nativeElement.getAttribute('data-field')).toBe('description');
    expect(clipped.nativeElement.textContent).toBe('A heist.');
    expect((clipped.componentInstance as ClippedTextComponent).lines()).toBe(3);
    expect(el().querySelector('.more-text')).toBeNull();

    (clipped.componentInstance as ClippedTextComponent).cut.emit(true);
    await fixture.whenStable();
    const more = el().querySelector('.more-text') as HTMLButtonElement;
    expect(more.textContent?.trim()).toBe('More');
    expect(more.getAttribute('aria-expanded')).toBe('false');
    more.click();
    await fixture.whenStable();
    expect((clipped.componentInstance as ClippedTextComponent).lines()).toBe(0);
    expect(more.textContent?.trim()).toBe('Less');
    expect(more.getAttribute('aria-expanded')).toBe('true');

    await render(normalEntry('e1', 'Heat')); // description MISSING: its row on the Overview tab says so
    expect(el().querySelector('[data-field=description]')).toBeNull();
  });

  it('Trailer only with a trailer; it emits the key', async () => {
    await render(normalEntry('e1', 'Heat'));
    expect(el().querySelector('button.trailer')).toBeNull();
    await render({ ...normalEntry('e1', 'Heat'), trailer: 'dQw4w9WgXcQ' });
    (el().querySelector('button.trailer') as HTMLButtonElement).click();
    expect(emitted.trailer).toEqual(['dQw4w9WgXcQ']);
  });

  /** The button's icons and text in the order they are rendered. */
  const buttonContent = (button: HTMLElement): string[] => {
    const walker = document.createTreeWalker(button, NodeFilter.SHOW_TEXT);
    const parts: string[] = [];
    while (walker.nextNode()) {
      const value = walker.currentNode.textContent?.trim();
      if (!value) continue;
      const icon = walker.currentNode.parentElement?.closest('mat-icon');
      parts.push(icon ? `icon:${value}` : value);
    }
    return parts;
  };

  it('step 29.7: a Dailymotion Trailer emits its stored key, has only a trailing open-in-new icon and a hint; YouTube only the play icon', async () => {
    await render({ ...normalEntry('e1', 'Heat'), trailer: 'dQw4w9WgXcQ' });
    let button = el().querySelector('button.trailer') as HTMLButtonElement;
    expect(buttonContent(button)).toEqual(['icon:play_arrow', 'Trailer']);
    expect(button.hasAttribute('title')).toBe(false);
    expect(button.hasAttribute('aria-description')).toBe(false);

    await render({ ...normalEntry('e1', 'Heat'), trailer: 'dailymotion:x8abc12' });
    button = el().querySelector('button.trailer') as HTMLButtonElement;
    expect(buttonContent(button)).toEqual(['Trailer', 'icon:open_in_new']);
    expect(button.getAttribute('title')).toBe('Opens on Dailymotion in a new tab');
    expect(button.getAttribute('aria-description')).toBe('Opens on Dailymotion in a new tab');
    button.click();
    expect(emitted.trailer).toEqual(['dailymotion:x8abc12']);
  });

  it('step 30: no shorts button until the count is known; + Short without shorts, the Shorts symbol and Shorts with some (no count); both emit', async () => {
    await render({ ...normalEntry('e1', 'Heat'), trailer: 'dQw4w9WgXcQ' });
    expect(el().querySelector('button.shorts')).toBeNull();
    let opened = 0;
    fixture.componentInstance.shorts.subscribe(() => opened++);

    fixture.componentRef.setInput('shortCount', 0);
    await fixture.whenStable();
    let button = el().querySelector('button.shorts') as HTMLButtonElement;
    // step 30.12: the plus icon and "Short" (no literal "+"), named "Add Short"
    expect(buttonContent(button)).toEqual(['icon:add', 'Short']);
    expect(button.getAttribute('aria-label')).toBe('Add Short');
    expect(button.querySelector('mat-icon')?.getAttribute('aria-hidden')).toBe('true');
    button.click();

    fixture.componentRef.setInput('shortCount', 3);
    await fixture.whenStable();
    // the same button element (step 30.12: it changes while the shorts dialog is open, which gives the focus back to it)
    expect(el().querySelector('button.shorts')).toBe(button);
    button = el().querySelector('button.shorts') as HTMLButtonElement;
    // step 30.12: YouTube's Shorts symbol (inline SVG in the text colour, decorative) and "Shorts", no count anywhere
    expect(buttonContent(button)).toEqual(['Shorts']);
    expect(button.getAttribute('aria-label')).toBe('Open Shorts');
    const icon = button.querySelector('mat-icon.icon-shorts') as HTMLElement;
    expect(icon.getAttribute('aria-hidden')).toBe('true');
    const svg = icon.querySelector('svg') as SVGElement;
    expect(svg.getAttribute('viewBox')).toBe('0 0 24 24');
    expect(svg.getAttribute('fill')).toBe('currentColor');
    expect(svg.querySelector('path')?.getAttribute('d')).toMatch(/^m13\.974 2\.052-8 4\.7.*ZM10 15V9l5 3-5 3Z$/);
    expect(button.textContent).not.toContain('3');
    button.click();
    expect(opened).toBe(2);
    // beside Trailer, in one group under the poster
    expect([...el().querySelectorAll('.side-actions button')].map((b) => b.className.match(/trailer|shorts/)?.[0])).toEqual([
      'trailer',
      'shorts',
    ]);
  });

  it('step 30: the shorts button stands alone without a trailer', async () => {
    await render(normalEntry('e1', 'Heat'));
    fixture.componentRef.setInput('shortCount', 1);
    await fixture.whenStable();
    expect(el().querySelectorAll('.side-actions button').length).toBe(1);
    expect(text('button.shorts')).toBe('Shorts');
  });

  it('has no progress action for a series: it is updated on the Watch log tab only', async () => {
    await render(series({ watchthroughStatus: 'IN_PROGRESS' }));
    expect(el().querySelector('button.primary')).toBeNull();
    expect(el().querySelector('.actions')).toBeNull();
  });

  it('Edit emits; the more menu has Refresh from TMDB (with a TMDB id) and Move to trash last', async () => {
    await render({ ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    (el().querySelector('button.edit') as HTMLButtonElement).click();
    expect(emitted.edit).toBe(1);
    expect(el().querySelector('button.more-actions')?.getAttribute('aria-label')).toBe('More actions');
    expect(el().querySelector('a.refresh')).toBeNull(); // only in the opened menu
    await openMenu();
    expect(menuItem('a.refresh')?.getAttribute('href')).toBe('/entries/e1/refresh');
    const items = [...document.querySelectorAll('.mat-mdc-menu-panel [mat-menu-item]')];
    expect(items.at(-1)?.classList).toContain('delete');
    (menuItem('button.delete') as HTMLButtonElement).click();
    expect(emitted.trash).toBe(1);
  });

  it('no Refresh from TMDB without a TMDB id', async () => {
    await render({ ...normalEntry('e1', 'Heat'), tmdbId: undefined });
    await openMenu();
    expect(menuItem('a.refresh')).toBeNull();
    expect(menuItem('button.delete')).not.toBeNull();
  });

  it('a normal session gets no extra menu item and nothing that names hiding', async () => {
    await render(normalEntry('e1', 'Heat'));
    await openMenu();
    expect(menuItem('.menu-option')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it.runIf(!FULL_BUILD)('the normal build has no extra menu item, even for full-mode data', async () => {
    await render(fullEntry('e1', 'Secret', true), FULL_FIELDS);
    await openMenu();
    expect(menuItem('.menu-option')).toBeNull();
    expect(el().querySelector('.hidden-icon')).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build: the Hidden checkbox item in the more menu emits the other value', async () => {
    await render(fullEntry('e1', 'Secret', true), FULL_FIELDS);
    expect(el().querySelector('h2 .hidden-icon')).not.toBeNull();
    await openMenu();
    const item = menuItem('.menu-option') as HTMLButtonElement;
    expect(item.getAttribute('role')).toBe('menuitemcheckbox');
    expect(item.getAttribute('aria-checked')).toBe('true');
    expect(item.textContent?.trim()).toBe('Hidden');
    // between Refresh (none here) and Move to trash
    expect(item.nextElementSibling?.classList).toContain('delete');
    item.click();
    expect(emitted.options).toEqual([{ hidden: false }]);
  });

  it('step 28.9: the more menu has Add to collection… after Refresh from TMDB, and picking it emits', async () => {
    await render({ ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    const added: number[] = [];
    fixture.componentInstance.addToCollection.subscribe(() => added.push(1));
    await openMenu();
    const items = [...document.querySelectorAll('.mat-mdc-menu-panel .mat-mdc-menu-item')].map((i) => i.textContent?.trim());
    expect(items.slice(0, 2)).toEqual(['Refresh from TMDB', 'Add to collection…']);
    expect(items[items.length - 1]).toBe('Move to trash');
    (menuItem('.add-to-collection') as HTMLButtonElement).click();
    expect(added).toEqual([1]);
  });

  it('step 28.9: Add to collection… is there for an entry without a TMDB id too', async () => {
    await render(normalEntry('e1', 'Heat'));
    await openMenu();
    expect(menuItem('a.refresh')).toBeNull();
    expect(menuItem('.add-to-collection')).not.toBeNull();
  });
});
