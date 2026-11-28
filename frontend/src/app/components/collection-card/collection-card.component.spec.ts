import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterLink, provideRouter } from '@angular/router';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionCardComponent, CollectionMenuRequest } from './collection-card.component';

@Component({
  imports: [CollectionCardComponent],
  template: `<app-collection-card
    [collection]="collection()"
    [parentsLine]="line()"
    [trail]="trail()"
    [menu]="menu()"
    (menuRequested)="requests.push($event)"
  />`,
})
class Host {
  readonly collection = signal<Collection>({
    id: 'c1',
    name: 'Marvel',
    parentIds: [],
    topLevel: true,
    memberCount: 8,
    childCount: 3,
    entryCount: 5,
    cover: [
      { title: 'Alien', posterPath: '/a.jpg' },
      { title: 'Blade', posterPath: '/b.jpg' },
    ],
  });
  readonly line = signal<string | null>('Top level');
  readonly trail = signal<string[]>([]);
  readonly menu = signal(true);
  readonly requests: CollectionMenuRequest[] = [];
}

describe('CollectionCardComponent', () => {
  let host: Host;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    await fixture.whenStable();
    el = fixture.nativeElement as HTMLElement;
  });

  it('shows the collage, the name, the parents line and the member count in one link', () => {
    expect(el.querySelectorAll('app-collection-cover app-poster')).toHaveLength(2);
    expect(el.querySelector('.name')?.textContent?.trim()).toBe('Marvel');
    expect(el.querySelector('.parents')?.textContent?.trim()).toBe('Top level');
    expect(el.querySelector('.count')?.textContent?.trim()).toBe('8 members');
    const link = el.querySelector('.collection-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/collections/c1');
    const labelledBy = link.getAttribute('aria-labelledby')!.split(' ');
    expect(labelledBy).toHaveLength(3);
    expect(labelledBy.map((id) => el.querySelector(`#${id}`) !== null)).toEqual([true, true, true]);
  });

  it('leaves the parents line out when there is none and passes the trail in the navigation state', async () => {
    host.line.set(null);
    host.trail.set(['a', 'b']);
    await fixture.whenStable();
    expect(el.querySelector('.parents')).toBeNull();
    const link = el.querySelector('.collection-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/collections/c1');
    expect(fixture.debugElement.query(By.css('.collection-link')).injector.get(RouterLink).state).toEqual({ collectionTrail: ['a', 'b'] });
  });

  it('sends no state without a trail', () => {
    expect(fixture.debugElement.query(By.css('.collection-link')).injector.get(RouterLink).state).toBeUndefined();
  });

  it('asks for the menu from the ⋮ button, a right-click and the menu key', () => {
    const button = el.querySelector('.more') as HTMLButtonElement;
    expect(button.getAttribute('aria-label')).toBe('Actions for Marvel');
    button.click();
    el.querySelector('.collection')!.dispatchEvent(
      new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 30, clientY: 40 }),
    );
    expect(host.requests.map((r) => r.source)).toEqual(['button', 'row']);
    expect(host.requests[1]).toMatchObject({ x: 30, y: 40 });
    const key = new KeyboardEvent('keydown', { key: 'ContextMenu', bubbles: true, cancelable: true });
    el.querySelector('.collection-link')!.dispatchEvent(key);
    expect(key.defaultPrevented).toBe(true);
    expect(host.requests).toHaveLength(3);
  });

  it('without a menu has no ⋮ button and leaves the right-click to the browser', async () => {
    host.menu.set(false);
    await fixture.whenStable();
    expect(el.querySelector('.more')).toBeNull();
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 9, clientY: 9 });
    el.querySelector('.collection')!.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
    expect(host.requests).toEqual([]);
  });

  it.runIf(FULL_BUILD)('the full build marks a hidden collection inside the link', async () => {
    host.collection.update((c) => ({ ...c, hidden: true }) as Collection);
    await fixture.whenStable();
    expect(el.querySelector('.collection-link .mark svg')?.getAttribute('aria-label')).toBe('Hidden');
  });

  it.runIf(!FULL_BUILD)('the normal build draws no mark', () => {
    expect(el.querySelector('.mark svg')).toBeNull();
  });
});
