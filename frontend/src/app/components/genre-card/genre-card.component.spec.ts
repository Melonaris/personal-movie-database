import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { GenreListItem } from '../../models/genre.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { GenreCardComponent, GenreMenuRequest } from './genre-card.component';

@Component({
  imports: [GenreCardComponent],
  template: `<app-genre-card [item]="item()" (menuRequested)="requests.push($event)" />`,
})
class Host {
  // the full build's rows carry the genre's hidden flag (the menu needs it); the normal build's rows don't
  readonly item = signal<GenreListItem>(
    (FULL_BUILD
      ? { genre: { id: '1', name: 'Drama', hidden: false }, entryCount: 2 }
      : { genre: { id: '1', name: 'Drama' }, entryCount: 2 }) as GenreListItem,
  );
  readonly requests: GenreMenuRequest[] = [];
}

describe('GenreCardComponent', () => {
  let host: Host;
  let el: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    await fixture.whenStable();
    el = fixture.nativeElement as HTMLElement;
  });

  it('shows the name and the entry count, and links to the library filtered by the genre', () => {
    expect(el.querySelector('.name')?.textContent?.trim()).toBe('Drama');
    expect(el.querySelector('.count')?.textContent?.trim()).toBe('2 entries');
    const link = el.querySelector('.genre-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toContain('adv=');
  });

  it.runIf(!FULL_BUILD)('the normal build has no ⋮ button and leaves the right-click to the browser', () => {
    expect(el.querySelector('.more')).toBeNull();
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 9, clientY: 9 });
    el.querySelector('.genre')!.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
    expect(host.requests).toEqual([]);
  });

  it.runIf(FULL_BUILD)('the full build asks for the menu from the ⋮ button and from a right-click', () => {
    (el.querySelector('.more') as HTMLButtonElement).click();
    el.querySelector('.genre')!.dispatchEvent(
      new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 30, clientY: 40 }),
    );
    expect(host.requests.map((r) => r.source)).toEqual(['button', 'row']);
    expect(host.requests[1]).toMatchObject({ x: 30, y: 40 });
  });
});
