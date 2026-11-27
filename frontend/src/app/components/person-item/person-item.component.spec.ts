import { Component, signal } from '@angular/core';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { FULL_BUILD } from '../../testing/build-variant';
import { PersonListItem } from '../../models/cast.model';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { LONG_PRESS_MS, PersonItemComponent, PersonItemView, PersonMenuRequest } from './person-item.component';

@Component({
  imports: [PersonItemComponent],
  template: `<app-person-item
    [item]="item()"
    [view]="view()"
    [highlight]="highlight()"
    [menuOpen]="menuOpen()"
    (menuRequested)="requests.push($event)"
  />`,
})
class Host {
  readonly item = signal<PersonListItem>({
    person: { id: 'p1', name: 'Val Kilmer' },
    entryCount: 12,
    latest: { id: 'e1', title: 'Heat', releaseDate: '1995-12-15' },
  });
  readonly view = signal<PersonItemView>('row');
  readonly highlight = signal('');
  readonly menuOpen = signal(false);
  readonly requests: PersonMenuRequest[] = [];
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

  it('a picture left empty (step 25) is said in the row and the card, and read with the link', async () => {
    expect(el().querySelector('.unknown')).toBeNull();
    await set((h) => h.item.set({ ...h.item(), person: { id: 'p1', name: 'Val Kilmer', pictureUnknown: true } }));
    const mark = el().querySelector('.unknown') as HTMLElement;
    expect(mark.textContent).toBe('Picture left empty');
    expect(link().getAttribute('aria-describedby')?.split(' ')).toContain(mark.id);
    expect(el().querySelector('.stand-in mat-icon')?.textContent?.trim()).toBe('hide_image');
    await set((h) => h.view.set('card'));
    const cardMark = el().querySelector('.unknown') as HTMLElement;
    expect(link().getAttribute('aria-labelledby')?.split(' ')).toContain(cardMark.id);
    // a picture wins (the server never sends both)
    await set((h) =>
      h.item.set({
        ...h.item(),
        person: { id: 'p1', name: 'Val Kilmer', pictureUnknown: true, pictureUrl: 'https://example.org/v.jpg' },
      }),
    );
    expect(el().querySelector('.unknown')).toBeNull();
  });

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

  it('a card is one link named by its name and its count with the count badge', async () => {
    await set((h) => h.view.set('card'));
    expect(el().querySelector('.person')?.classList).toContain('card');
    expect(link().hasAttribute('aria-label')).toBe(false);
    const named = link().getAttribute('aria-labelledby')!.split(' ');
    expect(named.map((id) => el().querySelector(`[id="${id}"]`)?.textContent)).toEqual(['Val Kilmer', '12 entries']);
    expect(el().querySelector('.badge')?.textContent).toBe('12');
    expect(el().querySelector('.badge')?.getAttribute('aria-hidden')).toBe('true');
    expect(el().querySelector('.count')?.textContent).toBe('12 entries');
    expect(el().querySelector('.latest')).toBeNull();
    expect(el().querySelector('app-person-item')?.getAttribute('data-view')).toBe('card');
  });

  describe('the full name in a tooltip only when the name is cut', () => {
    const tooltip = () => fixture.debugElement.query(By.css('a.person-link')).injector.get(MatTooltip);
    const clipped = () => fixture.debugElement.query(By.directive(ClippedTextComponent));

    for (const view of ['row', 'card'] as const) {
      it(`a ${view}: the tooltip shows the name and is disabled until the name is cut`, async () => {
        await set((h) => h.view.set(view));
        expect(tooltip().message).toBe('Val Kilmer');
        expect(tooltip().disabled).toBe(true);
        clipped().triggerEventHandler('cut', true);
        await fixture.whenStable();
        expect(tooltip().disabled).toBe(false);
        clipped().triggerEventHandler('cut', false);
        await fixture.whenStable();
        expect(tooltip().disabled).toBe(true);
      });
    }
  });

  it.runIf(FULL_BUILD)('the full build: the mark sits right after the name and never shrinks, so a cut name leaves it visible', async () => {
    await set((h) =>
      h.item.set({
        person: { id: 'p1', name: 'A very long name that cannot possibly fit into this narrow row', hidden: true },
        entryCount: 3,
        hasHiddenEntries: true,
      } as never),
    );
    // (no layout engine in the unit tests: the box itself is checked by structure and by the rule that keeps it)
    const name = el().querySelector('.name') as HTMLElement;
    const mark = name.querySelector('app-person-mark') as HTMLElement;
    expect(mark.previousElementSibling?.tagName.toLowerCase()).toBe('app-clipped-text');
    expect(mark.querySelector('svg')?.getAttribute('aria-label')).toBe('Hidden, has hidden entries');
    expect(getComputedStyle(mark).flexShrink).toBe('0');
  });

  it.runIf(FULL_BUILD)('the full build: a card reads the mark with the name, like a row', async () => {
    await set((h) => {
      h.view.set('card');
      h.item.set({
        person: { id: 'p1', name: 'Val Kilmer', hidden: true },
        entryCount: 12,
        hasHiddenEntries: false,
      } as never);
    });
    const named = link().getAttribute('aria-labelledby')!.split(' ');
    const name = el().querySelector(`[id="${named[0]}"]`)!;
    expect(name.querySelector('svg')?.getAttribute('aria-label')).toBe('Hidden');
    expect(el().querySelector(`[id="${named[1]}"]`)?.textContent).toBe('12 entries');
  });

  describe('asks for its context menu', () => {
    const requests = () => fixture.componentInstance.requests;
    const more = () => el().querySelector('button.more') as HTMLButtonElement;
    const person = () => el().querySelector('.person') as HTMLElement;

    it('from the ⋮ button "Actions for <name>", below it, without opening the person page', async () => {
      expect(more().getAttribute('aria-label')).toBe('Actions for Val Kilmer');
      expect(more().getAttribute('aria-haspopup')).toBe('menu');
      expect(more().getAttribute('aria-expanded')).toBe('false');
      expect(link().contains(more())).toBe(false); // a button is never inside the link
      vi.spyOn(more(), 'getBoundingClientRect').mockReturnValue({ left: 300, bottom: 40 } as DOMRect);
      more().click();
      expect(requests()).toEqual([{ x: 300, y: 40, source: 'button' }]);
      await set((h) => h.menuOpen.set(true));
      expect(more().getAttribute('aria-expanded')).toBe('true');
    });

    it('on a right-click at the pointer, instead of the browser menu', () => {
      const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 120, clientY: 30 });
      link().dispatchEvent(event);
      expect(event.defaultPrevented).toBe(true);
      expect(requests()).toEqual([{ x: 120, y: 30, source: 'row' }]);
    });

    it('with the menu key or Shift+F10 on the focused link, below the row', () => {
      vi.spyOn(link(), 'getBoundingClientRect').mockReturnValue({ left: 10, bottom: 70 } as DOMRect);
      for (const init of [{ key: 'ContextMenu' }, { key: 'F10', shiftKey: true }]) {
        const event = new KeyboardEvent('keydown', { ...init, bubbles: true, cancelable: true });
        link().dispatchEvent(event);
        expect(event.defaultPrevented).toBe(true);
      }
      link().dispatchEvent(new KeyboardEvent('keydown', { key: 'F10', bubbles: true }));
      expect(requests()).toEqual([
        { x: 10, y: 70, source: 'row' },
        { x: 10, y: 70, source: 'row' },
      ]);
      // the contextmenu event the key also fires is the same request
      link().dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true }));
      expect(requests().length).toBe(2);
    });

    it('on a touch long-press, and the click it ends with does not navigate', () => {
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
      vi.useFakeTimers();
      try {
        const touch = (type: string, x = 50, y = 20) =>
          person().dispatchEvent(Object.assign(new MouseEvent(type, { bubbles: true, clientX: x, clientY: y }), { pointerType: 'touch' }));
        touch('pointerdown');
        vi.advanceTimersByTime(LONG_PRESS_MS - 1);
        expect(requests()).toEqual([]);
        vi.advanceTimersByTime(1);
        expect(requests()).toEqual([{ x: 50, y: 20, source: 'row' }]);
        link().dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
        expect(navigate).not.toHaveBeenCalled();
        // a short tap, or a touch that moves (a scroll), opens nothing
        touch('pointerdown');
        vi.advanceTimersByTime(100);
        touch('pointerup');
        touch('pointerdown');
        touch('pointermove', 50, 60);
        vi.advanceTimersByTime(LONG_PRESS_MS);
        expect(requests().length).toBe(1);
        link().dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
        expect(navigate).toHaveBeenCalledTimes(1);
      } finally {
        vi.useRealTimers();
      }
    });

    it("asks once when the browser's long-press contextmenu comes before the timer, and swallows its click", () => {
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
      vi.useFakeTimers();
      try {
        person().dispatchEvent(Object.assign(new MouseEvent('pointerdown', { bubbles: true, clientX: 50, clientY: 20 }), { pointerType: 'touch' }));
        vi.advanceTimersByTime(400);
        link().dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 50, clientY: 20 }));
        vi.advanceTimersByTime(LONG_PRESS_MS);
        expect(requests()).toEqual([{ x: 50, y: 20, source: 'row' }]);
        link().dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
        expect(navigate).not.toHaveBeenCalled();
      } finally {
        vi.useRealTimers();
      }
    });

    it('a long-press that ends without a click does not swallow the next tap', () => {
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
      vi.useFakeTimers();
      try {
        const touch = (type: string) =>
          person().dispatchEvent(Object.assign(new MouseEvent(type, { bubbles: true, clientX: 50, clientY: 20 }), { pointerType: 'touch' }));
        touch('pointerdown');
        vi.advanceTimersByTime(LONG_PRESS_MS);
        touch('pointerup');
        expect(requests().length).toBe(1);
        // no click after the long-press; later a tap
        vi.advanceTimersByTime(2000);
        touch('pointerdown');
        touch('pointerup');
        link().dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
        expect(navigate).toHaveBeenCalledTimes(1);
        expect(requests().length).toBe(1);
      } finally {
        vi.useRealTimers();
      }
    });

    it('a mouse press is no long-press', () => {
      vi.useFakeTimers();
      try {
        person().dispatchEvent(Object.assign(new MouseEvent('pointerdown', { bubbles: true }), { pointerType: 'mouse' }));
        vi.advanceTimersByTime(LONG_PRESS_MS * 2);
        expect(requests()).toEqual([]);
      } finally {
        vi.useRealTimers();
      }
    });

    it('on a card too, with the ⋮ button over the picture', async () => {
      await set((h) => h.view.set('card'));
      expect(el().querySelector('.cover')).not.toBeNull();
      more().click();
      expect(requests().map((r) => r.source)).toEqual(['button']);
    });
  });
});
