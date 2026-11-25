import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PersonListItem } from '../../models/cast.model';
import { PersonItemComponent, PersonItemView } from './person-item.component';

@Component({
  imports: [PersonItemComponent],
  template: `<app-person-item [item]="item()" [view]="view()" [highlight]="highlight()" />`,
})
class Host {
  readonly item = signal<PersonListItem>({
    person: { id: 'p1', name: 'Val Kilmer' },
    entryCount: 12,
    latest: { id: 'e1', title: 'Heat', releaseDate: '1995-12-15' },
  });
  readonly view = signal<PersonItemView>('row');
  readonly highlight = signal('');
}

describe('PersonItemComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const link = () => el().querySelector('a.person-link') as HTMLAnchorElement;
  async function set(change: (h: Host) => void) {
    change(fixture.componentInstance);
    await fixture.whenStable();
  }

  it('a row links to the person page with the name, the latest line and the count', () => {
    expect(link().getAttribute('href')).toBe('/people/p1');
    expect(el().querySelector('.name')?.textContent).toBe('Val Kilmer');
    expect(el().querySelector('.latest')?.textContent).toBe('Latest: Heat (1995)');
    expect(el().querySelector('.count')?.textContent).toBe('12 entries');
    expect(el().querySelector('.count .number')?.textContent).toBe('12');
    const described = link().getAttribute('aria-describedby')!.split(' ');
    expect(described.map((id) => el().querySelector(`[id="${id}"]`)?.textContent)).toEqual([
      'Latest: Heat (1995)',
      '12 entries',
    ]);
    expect(el().querySelector(`[id="${link().getAttribute('aria-labelledby')}"]`)?.textContent).toBe('Val Kilmer');
  });

  it('says "1 entry", leaves out an unknown year and has no latest line without an entry', async () => {
    await set((h) => h.item.set({ person: { id: 'p1', name: 'A' }, entryCount: 1, latest: { id: 'e', title: 'Willow' } }));
    expect(el().querySelector('.count')?.textContent).toBe('1 entry');
    expect(el().querySelector('.latest')?.textContent).toBe('Latest: Willow');
    await set((h) => h.item.set({ person: { id: 'p1', name: 'A' }, entryCount: 0 }));
    expect(el().querySelector('.latest')).toBeNull();
    expect(link().getAttribute('aria-describedby')).not.toContain('latest');
  });

  it('shows the picture lazily without referrer, and the stand-in without one or when it fails', async () => {
    expect(el().querySelector('img')).toBeNull();
    expect(el().querySelector('.stand-in')).not.toBeNull();
    await set((h) => h.item.update((i) => ({ ...i, person: { ...i.person, pictureUrl: 'https://example.org/v.jpg' } })));
    const img = el().querySelector('img.picture') as HTMLImageElement;
    expect(img.getAttribute('src')).toBe('https://example.org/v.jpg');
    expect(img.getAttribute('loading')).toBe('lazy');
    expect(img.getAttribute('referrerpolicy')).toBe('no-referrer');
    img.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(el().querySelector('img')).toBeNull();
    expect(el().querySelector('.stand-in')).not.toBeNull();
    // another URL tries again
    await set((h) => h.item.update((i) => ({ ...i, person: { ...i.person, pictureUrl: 'https://example.org/w.jpg' } })));
    expect(el().querySelector('img.picture')).not.toBeNull();
  });

  it('marks the search text in the name', async () => {
    await set((h) => h.highlight.set('kil'));
    expect([...el().querySelectorAll('.name mark')].map((m) => m.textContent)).toEqual(['Kil']);
    expect(el().querySelector('.name')?.textContent).toBe('Val Kilmer');
  });

  it('a card is one link named "<name>, 12 entries" with the count badge', async () => {
    await set((h) => h.view.set('card'));
    expect(link().classList).toContain('card');
    expect(link().getAttribute('aria-label')).toBe('Val Kilmer, 12 entries');
    expect(el().querySelector('.badge')?.textContent).toBe('12');
    expect(el().querySelector('.badge')?.getAttribute('aria-hidden')).toBe('true');
    expect(el().querySelector('.count')?.textContent).toBe('12 entries');
    expect(el().querySelector('.latest')).toBeNull();
    expect(el().querySelector('app-person-item')?.getAttribute('data-view')).toBe('card');
  });
});
