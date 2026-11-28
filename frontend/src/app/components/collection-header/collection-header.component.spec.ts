import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { Collection, CollectionParent } from '../../models/collection.model';
import { CollectionHeaderComponent } from './collection-header.component';

@Component({
  imports: [CollectionHeaderComponent],
  template: `<app-collection-header
    [collection]="collection()"
    [parents]="parents()"
    (edit)="events.push('edit')"
    (newSubCollection)="events.push('sub')"
    (addToCollection)="events.push('add')"
    (delete)="events.push('delete')"
  />`,
})
class Host {
  readonly collection = signal<Collection>({
    id: 'p1',
    name: 'Phase 1',
    parentIds: [],
    topLevel: true,
    memberCount: 8,
    childCount: 3,
    entryCount: 5,
  });
  readonly parents = signal<CollectionParent[]>([]);
  readonly events: string[] = [];
}

describe('CollectionHeaderComponent', () => {
  async function render(setup: (host: Host) => void = () => undefined) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    });
    const fixture = TestBed.createComponent(Host);
    setup(fixture.componentInstance);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement, host: fixture.componentInstance };
  }

  afterEach(() => document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = '')));

  it('shows the name as a focusable heading, the counts and Top level without parents', async () => {
    const { el } = await render();
    const title = el.querySelector('h2.title') as HTMLElement;
    expect(title.textContent).toContain('Phase 1');
    expect(title.getAttribute('tabindex')).toBe('-1');
    expect(el.querySelector('.counts')?.textContent?.trim()).toBe('8 members · 3 collections · 5 entries');
    expect(el.querySelector('.top-level')?.textContent?.trim()).toBe('Top level');
    expect(el.querySelector('.in-chips')).toBeNull();
  });

  it('lists the parents as links in the In chips', async () => {
    const { el } = await render((h) => h.parents.set([{ id: 'm', name: 'Marvel' }, { id: 'f', name: 'Favourites' }]));
    const links = [...el.querySelectorAll('ul[aria-label="In collections"] a')] as HTMLAnchorElement[];
    expect(links.map((a) => a.textContent?.trim())).toEqual(['Marvel', 'Favourites']);
    expect(links[0].getAttribute('href')).toBe('/collections/m');
    expect(el.querySelector('.top-level')).toBeNull();
  });

  it('shows the description only when there is one', async () => {
    const { el: without } = await render();
    expect(without.querySelector('.description')).toBeNull();
    TestBed.resetTestingModule();
    const { el } = await render((h) => h.collection.update((c) => ({ ...c, description: 'The first phase.' })));
    expect(el.querySelector('.description-text')?.textContent).toContain('The first phase.');
  });

  it('Edit emits, and the more menu offers Add to collection and Delete, and no Hide or Show', async () => {
    const { el, host, fixture } = await render();
    (el.querySelector('.edit-button') as HTMLButtonElement).click();
    expect(host.events).toEqual(['edit']);
    (el.querySelector('.more-actions') as HTMLButtonElement).click();
    await fixture.whenStable();
    const items = [...document.querySelectorAll('.mat-mdc-menu-panel button[mat-menu-item]')] as HTMLButtonElement[];
    expect(items.map((b) => b.textContent?.trim())).toEqual(['Add to collection…', 'Delete…']);
    items[0].click();
    expect(host.events).toEqual(['edit', 'add']);
  });

  it('step 28.10: New sub-collection emits', async () => {
    const { el, host } = await render();
    const button = el.querySelector('.new-sub-button') as HTMLButtonElement;
    expect(button.textContent?.trim()).toContain('New sub-collection');
    button.click();
    expect(host.events).toEqual(['sub']);
  });
});
