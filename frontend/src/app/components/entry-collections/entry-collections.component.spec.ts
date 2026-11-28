import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { EntryCollectionsComponent } from './entry-collections.component';

describe('EntryCollectionsComponent (step 28.11)', () => {
  let fixture: ComponentFixture<EntryCollectionsComponent>;

  function col(id: string, name: string, extra: Record<string, unknown> = {}): Collection {
    return { id, name, parentIds: [], topLevel: true, memberCount: 1, childCount: 0, entryCount: 1, ...extra };
  }
  const MARVEL = col('c0', 'Marvel');
  const PHASE = col('c1', 'Phase 1');
  const SECRET = col('h0', 'Secret', { hidden: true });

  async function render(collections: Collection[], value: string[] = [], entry: unknown = {}) {
    fixture = TestBed.createComponent(EntryCollectionsComponent);
    fixture.componentRef.setInput('collections', collections);
    fixture.componentRef.setInput('value', value);
    fixture.componentRef.setInput('entry', entry);
    await stable();
  }
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const el = () => fixture.nativeElement as HTMLElement;
  const value = () => fixture.componentInstance.value();
  const input = () => el().querySelector('.picker-input') as HTMLInputElement | null;
  const chipNames = () => [...el().querySelectorAll('.chip .chip-name')].map((c) => c.textContent?.trim());
  async function offered(): Promise<string[]> {
    input()!.focus();
    input()!.dispatchEvent(new Event('focus'));
    await stable();
    return [...el().querySelectorAll('[role=option] .name')].map((n) => n.getAttribute('data-name') ?? '');
  }

  it('without a choice: no chips, the picker "Add to a collection"', async () => {
    await render([MARVEL, PHASE]);
    expect(el().querySelector('.chips')).toBeNull();
    expect(input()?.getAttribute('aria-label')).toBe('Add to a collection');
    expect(await offered()).toEqual(['Marvel', 'Phase 1']);
  });

  it('a pick becomes a chip at the end and is not offered again; × removes it and focuses the picker', async () => {
    await render([MARVEL, PHASE], ['c1']);
    expect(chipNames()).toEqual(['Phase 1']);
    expect(el().querySelector('.chips')?.getAttribute('aria-label')).toBe('Chosen collections');
    expect(await offered()).toEqual(['Marvel']);
    (el().querySelector('[role=option]') as HTMLElement).click();
    await stable();
    expect(value()).toEqual(['c1', 'c0']);
    expect(chipNames()).toEqual(['Phase 1', 'Marvel']);
    const remove = el().querySelector('.chip[data-id=c1] .chip-remove') as HTMLButtonElement;
    expect(remove.getAttribute('aria-label')).toBe('Remove from Phase 1');
    remove.click();
    await stable();
    expect(value()).toEqual(['c0']);
    expect(document.activeElement).toBe(input());
  });

  it('at 20 the picker gives way to "At most 20 collections."', async () => {
    const many = Array.from({ length: 21 }, (_, i) => col(`c${i}`, `C ${i}`));
    await render(many, many.slice(0, 20).map((c) => c.id));
    expect(input()).toBeNull();
    expect(el().querySelector('.limit')?.textContent?.trim()).toBe('At most 20 collections.');
  });

  it.runIf(!FULL_BUILD)('the normal build offers every collection and marks no chip', async () => {
    await render([MARVEL, SECRET], ['c0'], { hidden: true });
    expect(await offered()).toEqual(['Secret']);
    expect(el().querySelector('.chip.misfit')).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build offers a hidden entry only hidden collections and marks a normal chip', async () => {
    await render([MARVEL, PHASE, SECRET], ['c0'], { hidden: true });
    expect(await offered()).toEqual(['Secret']);
    expect(el().querySelector('.chip[data-id=c0]')?.classList.contains('misfit')).toBe(true);
    fixture.componentRef.setInput('entry', {});
    await stable();
    expect(await offered()).toEqual(['Phase 1', 'Secret']);
    expect(el().querySelector('.chip.misfit')).toBeNull();
  });
});
