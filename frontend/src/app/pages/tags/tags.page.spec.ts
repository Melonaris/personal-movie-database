import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { TagListItem } from '../../models/tag.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { TagsPage, SEARCH_DELAY_MS, deleteTagMessage } from './tags.page';

const BROWSE = '/api/tags/browse';

function tag(
  id: string,
  name: string,
  entryCount = 1,
  extra: Record<string, unknown> = {},
): TagListItem {
  return { tag: { id, name, ...extra }, entryCount } as TagListItem;
}

describe('TagsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'tags', component: TagsPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    http.verify();
  });

  const el = () => harness.routeNativeElement as HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const pending = () => http.expectOne((r) => r.url === BROWSE);
  const cards = () => [...el().querySelectorAll('.tag')] as HTMLElement[];
  const names = () => cards().map((c) => c.querySelector('.name')?.textContent?.trim());
  const count = () => el().querySelector('.page-count[role=status]')?.textContent?.trim();
  const empty = () => el().querySelector('.empty')?.textContent?.trim();
  /** The Sort dropdown: its shown text, and picking one of its options by label. */
  const sortText = () =>
    el().querySelector('.sort-select .mat-mdc-select-value-text')?.textContent?.trim();
  const pickSort = async (label: string) => {
    (el().querySelector('.sort-select') as HTMLElement).click();
    await harness.fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')]
      .find((o) => o.textContent?.trim() === label)!
      .click();
    await harness.fixture.whenStable();
  };
  const input = () => el().querySelector('.search-input') as HTMLInputElement;
  const params = (req: TestRequest) =>
    Object.fromEntries(req.request.params.keys().map((k) => [k, req.request.params.get(k)]));

  /** Takes the one pending load and answers it. */
  async function answer(body: TagListItem[] = []): Promise<TestRequest> {
    await harness.fixture.whenStable();
    const req = pending();
    req.flush(body);
    await harness.fixture.whenStable();
    return req;
  }

  /** Opens the page at `to` and answers its first load. */
  async function render(body: TagListItem[] = [], to = '/tags'): Promise<TestRequest> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    return answer(body);
  }

  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  it('loads the tags with no parameters and lists them as cards, with the count', async () => {
    const req = await render([tag('1', 'Action', 1), tag('2', 'Drama', 12)]);
    expect(req.request.method).toBe('GET');
    expect(params(req)).toEqual({});
    expect(names()).toEqual(['Action', 'Drama']);
    expect(cards()[1].querySelector('.count')?.textContent?.trim()).toBe('12 entries');
    expect(count()).toBe('2 tags');
    expect(sortText()).toBe('By name');
  });

  it('says 1 tag and 1 entry for one of each', async () => {
    await render([tag('1', 'Action', 1)]);
    expect(count()).toBe('1 tag');
    expect(cards()[0].querySelector('.count')?.textContent?.trim()).toBe('1 entry');
  });

  it('each card links to the library filtered by its tag (the entry page chips link)', async () => {
    await render([tag('1', 'Drama', 2)]);
    const link = el().querySelector('.tag-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toContain('adv=');
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"field":"tag"');
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"Drama"');
  });

  it('the sort dropdown puts the most used first in the URL and asks the server for it', async () => {
    await render([tag('1', 'Action', 1)]);
    await pickSort('Most entries');
    const req = await answer([tag('2', 'Drama', 3), tag('1', 'Action', 1)]);
    expect(url()).toBe('/tags?sort=entries');
    expect(params(req)).toEqual({ sort: 'entries' });
    expect(names()).toEqual(['Drama', 'Action']);
  });

  it('filters by name as the user types (after the debounce), keeps the text and says what matches', async () => {
    await render([tag('1', 'Action'), tag('2', 'Drama')]);
    vi.useFakeTimers();
    type('dra');
    vi.advanceTimersByTime(SEARCH_DELAY_MS - 1);
    http.expectNone((r) => r.url === BROWSE);
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    const req = await answer([tag('2', 'Drama', 3)]);
    expect(params(req)).toEqual({ q: 'dra' });
    expect(url()).toBe('/tags?q=dra');
    expect(input().value).toBe('dra');
    expect(names()).toEqual(['Drama']);
    expect(count()).toBe('1 tag');
  });

  it('says No tag matches when the search finds none, and No tags yet. when there are none', async () => {
    await render([], '/tags?q=zzz');
    expect(empty()).toBe('No tag matches "zzz".');
    expect(count()).toBe('0 tags');
  });

  it('says No tags yet. when the list is empty', async () => {
    await render([]);
    expect(empty()).toBe('No tags yet.');
  });

  it.runIf(!FULL_BUILD)(
    'the normal build has no menu: no ⋮ button and the browser keeps its own menu',
    async () => {
      await render([tag('1', 'Drama', 2)]);
      expect(el().querySelector('.more')).toBeNull();
      const card = el().querySelector('.tag') as HTMLElement;
      const event = new MouseEvent('contextmenu', {
        bubbles: true,
        cancelable: true,
        clientX: 5,
        clientY: 5,
      });
      card.dispatchEvent(event);
      expect(event.defaultPrevented).toBe(false);
    },
  );

  it.runIf(FULL_BUILD)(
    'the full build offers Hide tag on a card and loads the list again after the save (a hide can merge two tags)',
    async () => {
      await render([tag('1', 'Drama', 2, { hidden: false })]);
      (el().querySelector('.more') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      const item = [...document.querySelectorAll('.tag-menu button[mat-menu-item]')].find(
        (b) => b.textContent?.trim() === 'Hide tag',
      ) as HTMLButtonElement;
      expect(item).toBeTruthy();
      item.click();
      const save = http.expectOne('/api/tags/1');
      expect(save.request.method).toBe('PATCH');
      expect(save.request.body).toEqual({ hidden: true });
      save.flush({});
      await harness.fixture.whenStable();
      // the list is requested again: the saved tag may have merged into its hidden twin, whose row has another id
      await answer([tag('9', 'Drama', 2, { hidden: true })]);
      expect(el().querySelector('.tag[data-id="9"] .shade')).not.toBeNull();
      expect(el().querySelector('.tag[data-id="1"]')).toBeNull();
      expect(names()).toEqual(['Drama']);
    },
  );
  const openDelete = async (confirmAnswer: boolean, item: TagListItem) => {
    await render([item]);
    const page = harness.routeDebugElement!.componentInstance as TagsPage;
    const asked: string[] = [];
    page.confirm = (m) => (asked.push(m), confirmAnswer);
    (el().querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    const del = [...document.querySelectorAll('.tag-menu button[mat-menu-item]')].find(
      (b) => b.textContent?.trim() === 'Delete tag',
    ) as HTMLButtonElement;
    expect(del).toBeTruthy();
    del.click();
    return asked;
  };

  it.runIf(FULL_BUILD)(
    'the full build asks how many entries lose the tag, then deletes it and loads the list again',
    async () => {
      const asked = await openDelete(true, tag('1', 'Drama', 3, { hidden: false }));
      expect(asked).toEqual(['Are you sure? This will remove the tag from 3 entries.']);
      const del = http.expectOne('/api/tags/1');
      expect(del.request.method).toBe('DELETE');
      del.flush(null, { status: 204, statusText: 'No Content' });
      await harness.fixture.whenStable();
      await answer([]);
      expect(names()).toEqual([]);
      expect(empty()).toBe('No tags yet.');
    },
  );

  it.runIf(FULL_BUILD)('the full build deletes nothing when the question is declined', async () => {
    const asked = await openDelete(false, tag('1', 'Drama', 2, { hidden: false }));
    expect(asked.length).toBe(1);
    http.expectNone('/api/tags/1');
    expect(names()).toEqual(['Drama']);
  });

  it.runIf(FULL_BUILD)('the full build shows a failure of the delete', async () => {
    await openDelete(true, tag('1', 'Drama', 0, { hidden: false }));
    http.expectOne('/api/tags/1').flush({}, { status: 500, statusText: 'Server Error' });
    await harness.fixture.whenStable();
    expect(el().querySelector('.error')?.textContent).toContain('The tag could not be deleted.');
    expect(names()).toEqual(['Drama']);
  });
});

describe('deleteTagMessage', () => {
  it('names the entry count, or just asks for a tag nothing carries', () => {
    expect(deleteTagMessage(tag('1', 'Drama', 3))).toBe(
      'Are you sure? This will remove the tag from 3 entries.',
    );
    expect(deleteTagMessage(tag('1', 'Drama', 1))).toBe(
      'Are you sure? This will remove the tag from 1 entry.',
    );
    expect(deleteTagMessage(tag('1', 'Drama', 0))).toBe('Delete the tag "Drama"?');
  });
});
