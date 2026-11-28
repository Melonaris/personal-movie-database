import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionMarkComponent } from './collection-mark.component';

@Component({
  imports: [CollectionMarkComponent],
  template: `<app-collection-mark [collection]="collection()" />`,
})
class Host {
  readonly collection = signal<Collection | null>(null);
}

/** A collection as the server sends it (the full build's responses carry the flag). */
function row(flag?: boolean): Collection {
  const base = { id: 'c1', name: 'Marvel', parentIds: [], topLevel: true, memberCount: 2, childCount: 0, entryCount: 2 };
  return (flag === undefined ? base : { ...base, hidden: flag }) as Collection;
}

describe('CollectionMarkComponent', () => {
  async function render(collection: Collection | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.collection.set(collection);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it.runIf(!FULL_BUILD)('renders nothing, whatever the collection', async () => {
    const el = await render(row(true));
    expect(el.querySelector('app-collection-mark')?.children.length).toBe(0);
  });

  it.runIf(FULL_BUILD)('marks a hidden collection and says Hidden; a normal one has no mark', async () => {
    let el = await render(row(true));
    expect(el.querySelector('.mark')?.getAttribute('aria-label')).toBe('Hidden');
    el = await render(row(false));
    expect(el.querySelector('.mark')).toBeNull();
    el = await render(null);
    expect(el.querySelector('.mark')).toBeNull();
  });
});
