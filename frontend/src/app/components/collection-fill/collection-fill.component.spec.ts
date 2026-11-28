import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { Entry } from '../../models/entry.model';
import { normalEntry } from '../../testing/test-entries';
import { CollectionFillComponent, FILL_SEARCH_DELAY_MS, FillItem, entryDetail } from './collection-fill.component';

const col = (id: string, name: string, extra: Partial<Collection> = {}): Collection => ({
  id,
  name,
  parentIds: [],
  topLevel: true,
  memberCount: 1,
  childCount: 0,
  entryCount: 1,
  ...extra,
});

describe('CollectionFillComponent', () => {
  let fixture: ComponentFixture<CollectionFillComponent>;
  const events: string[] = [];
  const chosenEntries: string[][] = [];

  const heat: Entry = { ...normalEntry('e1', 'Heat'), releaseDate: '1995-12-15' };
  const thor: Entry = normalEntry('e2', 'Thor');
  const dune: Entry = { ...normalEntry('e3', 'Dune'), type: 'SERIES', releaseDate: undefined };

  async function render(inputs: Record<string, unknown> = {}) {
    events.length = 0;
    chosenEntries.length = 0;
    fixture = TestBed.createComponent(CollectionFillComponent);
    fixture.componentRef.setInput('name', 'Phase 1');
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    const c = fixture.componentInstance;
    c.searched.subscribe((q) => events.push(`search:${q}`));
    c.entriesChosen.subscribe((list) => chosenEntries.push(list.map((e) => e.id)));
    c.collectionPicked.subscribe((p) => events.push(`collection:${p.id}`));
    c.newEntry.subscribe(() => events.push('new'));
    c.leftOut.subscribe((i) => events.push(`out:${i.id}`));
    c.created.subscribe(() => events.push('create'));
    c.done.subscribe(() => events.push('done'));
    c.back.subscribe(() => events.push('back'));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const set = async (name: string, value: unknown) => {
    fixture.componentRef.setInput(name, value);
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const button = (selector: string) => el().querySelector(selector) as HTMLButtonElement;

  it('entryDetail is the type and the year', () => {
    expect(entryDetail(heat)).toBe('Movie · 1995');
    expect(entryDetail(dune)).toBe('Series');
  });

  describe('a new collection', () => {
    it('Create collection is disabled with its reason until something is chosen; Back goes back', async () => {
      await render();
      const create = button('button.create-collection');
      expect(create.disabled).toBe(true);
      const reason = el().querySelector('.create-reason') as HTMLElement;
      expect(reason.textContent).toBe('Choose at least one entry or collection.');
      expect(create.getAttribute('aria-describedby')).toBe(reason.id);
      expect(el().querySelector('.nothing')?.textContent).toBe('Nothing chosen yet.');
      expect(el().querySelector('button.done')).toBeNull();
      button('button.fill-back').click();
      expect(events).toEqual(['back']);

      const item: FillItem = { kind: 'entry', id: 'e1', name: 'Heat', detail: 'Movie · 1995', made: true };
      await set('chosen', [item]);
      expect(create.disabled).toBe(false);
      expect(create.hasAttribute('aria-describedby')).toBe(false);
      expect(el().querySelector('.create-reason')).toBeNull();
      create.click();
      expect(events).toEqual(['back', 'create']);
    });

    it('lists what was chosen, newest first, with Leave out and the new-entry and U7 notes', async () => {
      await render({
        chosen: [
          { kind: 'entry', id: 'e7', name: 'Breaking Bad', detail: 'Series', made: true, note: 'Added, but not started.' },
          { kind: 'collection', id: 'c2', name: 'Phase 2', detail: '3 members' },
        ],
      });
      expect(el().querySelector('.chosen-part .part-heading')?.textContent).toContain('Chosen so far');
      expect(el().querySelector('.chosen-count')?.textContent).toBe('2');
      const rows = [...el().querySelectorAll('.chosen-item')];
      expect(rows.map((r) => r.getAttribute('data-id'))).toEqual(['e7', 'c2']);
      expect(rows[0].querySelector('.made')?.textContent).toContain('new in your library');
      expect(rows[0].querySelector('.start-note')?.getAttribute('role')).toBe('alert');
      expect(rows[1].querySelector('.made')).toBeNull();
      const leave = rows[1].querySelector('button.leave-out') as HTMLButtonElement;
      expect(leave.getAttribute('aria-label')).toBe('Leave out Phase 2');
      leave.click();
      expect(events).toEqual(['out:c2']);
    });

    it('searches the library after a pause, ticks rows and chooses them ("Choose 2"); chosen ones have no checkbox', async () => {
      vi.useFakeTimers();
      try {
        await render();
        const input = el().querySelector('input.library-search') as HTMLInputElement;
        input.value = 'he';
        input.dispatchEvent(new Event('input'));
        vi.advanceTimersByTime(FILL_SEARCH_DELAY_MS - 1);
        expect(events).toEqual([]);
        vi.advanceTimersByTime(1);
        expect(events).toEqual(['search:he']);
      } finally {
        vi.useRealTimers();
      }
      await set('results', [heat, thor, dune]);
      await set('alreadyIn', ['e2']);
      expect(el().querySelector('[data-id=e2] input')).toBeNull();
      expect(el().querySelector('[data-id=e2] .already-in')?.textContent).toBe('Chosen');
      expect(el().querySelector('[data-id=e1] .result-meta')?.textContent).toBe('Movie · 1995');
      const choose = button('button.choose');
      expect(choose.textContent?.trim()).toBe('Choose');
      expect(choose.disabled).toBe(true);
      for (const id of ['e1', 'e3']) {
        (el().querySelector(`[data-id=${id}] input`) as HTMLInputElement).click();
      }
      fixture.detectChanges();
      expect(choose.textContent?.trim()).toBe('Choose 2');
      choose.click();
      expect(chosenEntries).toEqual([['e1', 'e3']]);
      fixture.detectChanges();
      expect(choose.textContent?.trim()).toBe('Choose');
    });

    it('says when nothing matches; Enter searches at once', async () => {
      await render();
      const input = el().querySelector('input.library-search') as HTMLInputElement;
      input.value = 'zzz';
      input.dispatchEvent(new Event('input'));
      (el().querySelector('form.search') as HTMLFormElement).dispatchEvent(new Event('submit'));
      expect(events).toEqual(['search:zzz']);
      await set('results', []);
      expect(el().querySelector('.no-results')?.textContent).toBe('No entry matches "zzz".');
    });

    it('Add a new entry asks for one; the picker offers collections and emits the pick', async () => {
      await render({ collections: [col('c1', 'Marvel'), col('c2', 'Phase 2'), col('c3', 'Comfort')], exclude: ['c1'], taken: ['c3'] });
      button('button.new-entry').click();
      const picker = el().querySelector('app-collection-picker input') as HTMLInputElement;
      picker.focus();
      picker.value = 'pha';
      picker.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      const options = [...el().querySelectorAll('[role=option]')].map((o) => o.getAttribute('aria-label'));
      expect(options).toEqual(['Phase 2']);
      picker.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
      expect(events).toEqual(['new', 'collection:c2']);
    });

    it('shows a refused create as an alert', async () => {
      await render({ error: 'Heat is hidden; only a hidden collection can hold it' });
      expect(el().querySelector('.fill-error')?.getAttribute('role')).toBe('alert');
    });
  });

  describe('an existing collection', () => {
    it('"Already in Phase 1", "Add 1", To add with Leave out (step 28.16), and Done', async () => {
      await render({
        existing: true,
        results: [heat, thor],
        alreadyIn: ['e2'],
        chosen: [{ kind: 'entry', id: 'e9', name: 'Alien', detail: 'Movie' }],
      });
      expect(el().querySelector('[data-id=e2] .already-in')?.textContent).toBe('Already in Phase 1');
      (el().querySelector('[data-id=e1] input') as HTMLInputElement).click();
      fixture.detectChanges();
      expect(button('button.choose').textContent?.trim()).toBe('Add 1');
      expect(el().querySelector('.chosen-part .part-heading')?.textContent).toContain('To add');
      expect(button('.chosen-item button.leave-out').getAttribute('aria-label')).toBe('Leave out Alien');
      expect(el().querySelector('button.create-collection')).toBeNull();
      expect(el().querySelector('.create-reason')).toBeNull();
      button('button.done').click();
      expect(events).toEqual(['done']);
    });

    it('says "Nothing added yet." before the first add', async () => {
      await render({ existing: true });
      expect(el().querySelector('.nothing')?.textContent).toBe('Nothing added yet.');
    });

    it('step 28.16: a pending new one reads "new", a refused one shows its error, a done one has no ×', async () => {
      await render({
        existing: true,
        chosen: [
          { kind: 'entry', id: 'new-1', name: 'Loki', detail: 'Movie', isNew: true, error: 'Title is too long.' },
          { kind: 'entry', id: 'e7', name: 'Dark', detail: 'Series', done: true, note: 'Start it on its page.' },
        ],
      });
      expect(el().querySelector('[data-id="new-1"] .new')?.textContent).toContain('new');
      expect(el().querySelector('[data-id="new-1"] .item-error')?.textContent).toBe('Title is too long.');
      expect(el().querySelector('[data-id="e7"] .leave-out')).toBeNull();
      expect(el().querySelector('[data-id="e7"] .start-note')?.textContent).toBe('Start it on its page.');
    });

    it('step 28.16: New sub-collection shows only when offered and emits', async () => {
      await render({ existing: true });
      expect(el().querySelector('.new-collection')).toBeNull();
      fixture.componentRef.setInput('canCreateCollection', true);
      fixture.componentInstance.newCollection.subscribe(() => events.push('newCollection'));
      fixture.detectChanges();
      button('.collections-part .new-collection').click();
      expect(events).toContain('newCollection');
    });

    it('step 28.16: part shows only the entry part or only the collection part', async () => {
      await render({ existing: true });
      fixture.componentRef.setInput('part', 'collections');
      fixture.detectChanges();
      expect(el().querySelector('.new-part')).toBeNull();
      expect(el().querySelector('.library-part')).toBeNull();
      expect(el().querySelector('.collections-part')).not.toBeNull();
      fixture.componentRef.setInput('part', 'entries');
      fixture.detectChanges();
      expect(el().querySelector('.new-part')).not.toBeNull();
      expect(el().querySelector('.collections-part')).toBeNull();
    });
  });
});
