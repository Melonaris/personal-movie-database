import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CompanyKind, CompanyListItem } from '../../models/company.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CompanyCardComponent, CompanyMenuRequest } from './company-card.component';

@Component({
  imports: [CompanyCardComponent],
  template: `<app-company-card [item]="item()" [kind]="kind()" (menuRequested)="requests.push($event)" />`,
})
class Host {
  // the full build's rows carry the label's hidden flag (the menu needs it); the normal build's rows don't
  readonly item = signal<CompanyListItem>(
    (FULL_BUILD
      ? { label: { id: '1', name: 'A24', hidden: false }, entryCount: 2 }
      : { label: { id: '1', name: 'A24' }, entryCount: 2 }) as CompanyListItem,
  );
  readonly kind = signal<CompanyKind>('studio');
  readonly requests: CompanyMenuRequest[] = [];
}

describe('CompanyCardComponent', () => {
  let host: Host;
  let el: HTMLElement;
  let whenStable: () => Promise<unknown>;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    whenStable = () => fixture.whenStable();
    await fixture.whenStable();
    el = fixture.nativeElement as HTMLElement;
  });

  it('shows the name and the entry count, and links to the library filtered by the studio', () => {
    expect(el.querySelector('.name')?.textContent?.trim()).toBe('A24');
    expect(el.querySelector('.count')?.textContent?.trim()).toBe('2 entries');
    const link = el.querySelector('.company-link') as HTMLAnchorElement;
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"field":"studio"');
  });

  it('a network card filters the library by network', async () => {
    host.kind.set('network');
    await whenStable();
    const link = el.querySelector('.company-link') as HTMLAnchorElement;
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"field":"network"');
  });

  it.runIf(!FULL_BUILD)('the normal build has no ⋮ button and leaves the right-click to the browser', () => {
    expect(el.querySelector('.more')).toBeNull();
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 9, clientY: 9 });
    el.querySelector('.company')!.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
    expect(host.requests).toEqual([]);
  });

  it.runIf(FULL_BUILD)('the full build asks for the menu from the ⋮ button and from a right-click', () => {
    (el.querySelector('.more') as HTMLButtonElement).click();
    el.querySelector('.company')!.dispatchEvent(
      new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 30, clientY: 40 }),
    );
    expect(host.requests.map((r) => r.source)).toEqual(['button', 'row']);
    expect(host.requests[1]).toMatchObject({ x: 30, y: 40 });
  });
});
