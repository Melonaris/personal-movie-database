import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { HOVER_CLOSE_MS, MoreMenuComponent, MoreStart } from './more-menu.component';

@Component({ template: '' })
class Stub {}

@Component({
  imports: [MoreMenuComponent],
  template: `<app-more-menu [active]="active()" [start]="start()" />`,
})
class Host {
  readonly active = signal(false);
  readonly start = signal<MoreStart | null>(null);
}

describe('MoreMenuComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter(['', 'collections', 'studios', 'trash', 'export', 'import'].map((path) => ({ path, component: Stub })))],
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
  });

  async function render(start: MoreStart | null = null) {
    fixture = TestBed.createComponent(Host);
    fixture.componentInstance.start.set(start);
    await fixture.whenStable();
  }

  const more = () => (fixture.nativeElement as HTMLElement).querySelector('.nav-more') as HTMLButtonElement;
  const menu = () => document.querySelector('.mat-mdc-menu-panel') as HTMLElement | null;
  const menuItems = () => [...document.querySelectorAll('.mat-mdc-menu-panel a[mat-menu-item]')] as HTMLElement[];
  const pointer = (target: Element, type: 'pointerenter' | 'pointerleave', pointerType: string) =>
    target.dispatchEvent(Object.assign(new Event(type), { pointerType }));

  it('is highlighted while the input says one of its routes is active', async () => {
    await render();
    expect(more().classList.contains('active')).toBe(false);
    fixture.componentInstance.active.set(true);
    await fixture.whenStable();
    expect(more().classList.contains('active')).toBe(true);
  });

  it('opens on click with Collections, Studios & Networks, Trash, Export and Import, each with an icon, and links to their pages', async () => {
    await render();
    expect(menu()).toBeNull();
    more().click();
    await fixture.whenStable();
    expect(menuItems().map((i) => i.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'collections_bookmarkCollections',
      'businessStudios & Networks',
      'deleteTrash',
      'downloadExport',
      'uploadImport',
    ]);
    expect(menuItems().map((i) => i.getAttribute('href'))).toEqual(['/collections', '/studios', '/trash', '/export', '/import']);
    expect(more().getAttribute('aria-expanded')).toBe('true');
    expect(more().getAttribute('aria-haspopup')).toBe('menu');
  });

  it('the panel carries the more-menu class that the global fade-and-scale entry and the menu colours hang on', async () => {
    await render();
    more().click();
    await fixture.whenStable();
    expect(menu()!.classList.contains('more-menu')).toBe(true);
  });

  it('a click on an item goes to the page and closes the menu', async () => {
    await render();
    more().click();
    await fixture.whenStable();
    menuItems()[3].click();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/export');
    await vi.waitFor(() => expect(menu()).toBeNull());
  });

  it('opens while a mouse hovers over it, not for touch or pen', async () => {
    await render();
    pointer(more(), 'pointerenter', 'touch');
    pointer(more(), 'pointerenter', 'pen');
    await fixture.whenStable();
    expect(menu()).toBeNull();
    pointer(more(), 'pointerenter', 'mouse');
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
  });

  describe('a hover does not move the keyboard focus', () => {
    let input: HTMLInputElement;

    beforeEach(() => {
      input = document.createElement('input');
      document.body.appendChild(input);
    });

    afterEach(() => input.remove());

    it('a focused input keeps the focus while a hover opens the menu and after it closed again', async () => {
      await render();
      input.focus();
      pointer(more(), 'pointerenter', 'mouse');
      await fixture.whenStable();
      expect(menu()).not.toBeNull();
      await new Promise((r) => setTimeout(r, 20));
      await fixture.whenStable();
      expect(document.activeElement).toBe(input);
      pointer(more(), 'pointerleave', 'mouse');
      await vi.waitFor(() => expect(menu()).toBeNull());
      expect(document.activeElement).toBe(input);
    });

    it('with nothing focused, a hover leaves the focus outside the menu', async () => {
      await render();
      (document.activeElement as HTMLElement | null)?.blur();
      pointer(more(), 'pointerenter', 'mouse');
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r, 20));
      expect(menu()).not.toBeNull();
      expect(menu()!.contains(document.activeElement)).toBe(false);
    });

    it('once the focus went into the menu after a hover, closing it returns the focus to More as usual', async () => {
      await render();
      input.focus();
      pointer(more(), 'pointerenter', 'mouse');
      await fixture.whenStable();
      menuItems()[0].focus();
      menu()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
      await vi.waitFor(() => expect(menu()).toBeNull());
      expect(document.activeElement).toBe(more());
    });
  });

  it('a mouse click on More right after a hover opened it keeps it open; the next click closes it', async () => {
    await render();
    pointer(more(), 'pointerenter', 'mouse');
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
    more().dispatchEvent(new MouseEvent('click', { detail: 1, bubbles: true, cancelable: true }));
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
    expect(more().getAttribute('aria-expanded')).toBe('true');
    more().dispatchEvent(new MouseEvent('click', { detail: 1, bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(menu()).toBeNull());
  });

  it('leaving the button and the menu closes it after a short pause; coming back first keeps it', async () => {
    await render();
    pointer(more(), 'pointerenter', 'mouse');
    await fixture.whenStable();
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const wait = () => vi.advanceTimersByTimeAsync(HOVER_CLOSE_MS + 80);
    pointer(more(), 'pointerleave', 'mouse');
    pointer(menuItems()[0], 'pointerenter', 'mouse'); // onto the menu: stays
    await wait();
    expect(more().getAttribute('aria-expanded')).toBe('true');
    pointer(menuItems()[0], 'pointerleave', 'mouse');
    await wait();
    await vi.waitFor(() => expect(menu()).toBeNull());
  });

  it('opens with the keyboard (Enter), moves with the arrow keys, and Escape closes it and returns focus to More', async () => {
    await render();
    more().focus();
    more().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
    more().click(); // the click a browser sends for Enter
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
    await vi.waitFor(() => expect(document.activeElement).toBe(menuItems()[0]));
    const key = (code: string, keyCode: number) =>
      menu()!.dispatchEvent(new KeyboardEvent('keydown', { key: code, code, keyCode, bubbles: true }));
    key('ArrowDown', 40);
    expect(document.activeElement).toBe(menuItems()[1]);
    key('ArrowDown', 40);
    expect(document.activeElement).toBe(menuItems()[2]);
    key('ArrowUp', 38);
    expect(document.activeElement).toBe(menuItems()[1]);
    key('Escape', 27);
    await fixture.whenStable();
    await vi.waitFor(() => expect(menu()).toBeNull());
    expect(document.activeElement).toBe(more());
  });

  it('a press elsewhere closes it (it has no backdrop)', async () => {
    await render();
    pointer(more(), 'pointerenter', 'mouse');
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
    document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    await vi.waitFor(() => expect(menu()).toBeNull());
  });

  it('a press on the button or inside the menu does not close it by itself', async () => {
    await render();
    more().click();
    await fixture.whenStable();
    menu()!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    more().dispatchEvent(new Event('pointerdown', { bubbles: true }));
    await fixture.whenStable();
    expect(menu()).not.toBeNull();
  });

  describe("carries on from the shell's stand-in More when it replaces it (review R97)", () => {
    let input: HTMLInputElement;
    const start = (change: Partial<MoreStart>): MoreStart => ({ hovered: false, focused: false, opened: null, ...change });

    beforeEach(() => {
      input = document.createElement('input');
      document.body.appendChild(input);
      input.focus();
    });

    afterEach(() => input.remove());

    it('nothing happened to it: closed, the focus left alone', async () => {
      await render(start({}));
      await new Promise((r) => setTimeout(r, 20));
      expect(menu()).toBeNull();
      expect(document.activeElement).toBe(input);
    });

    it('it had the focus: the focus moves onto More, closed', async () => {
      await render(start({ focused: true }));
      expect(document.activeElement).toBe(more());
      expect(menu()).toBeNull();
    });

    it('the mouse is still over it: opens like a hover, the focus left alone, and a click then keeps it open', async () => {
      await render(start({ hovered: true }));
      expect(menu()).not.toBeNull();
      await new Promise((r) => setTimeout(r, 20));
      expect(document.activeElement).toBe(input);
      more().dispatchEvent(new MouseEvent('click', { detail: 1, bubbles: true, cancelable: true }));
      await fixture.whenStable();
      expect(menu()).not.toBeNull();
    });

    it('a mouse click on it: opens with the focus on More, no item focused; leaving closes it after the pause', async () => {
      await render(start({ hovered: true, focused: true, opened: 'mouse' }));
      expect(menu()).not.toBeNull();
      expect(more().getAttribute('aria-expanded')).toBe('true');
      await new Promise((r) => setTimeout(r, 20));
      expect(document.activeElement).toBe(more());
      // the pointer leaves: it closes after the pause, as after a hover and a click on the real button
      pointer(more(), 'pointerleave', 'mouse');
      await vi.waitFor(() => expect(menu()).toBeNull());
      expect(document.activeElement).toBe(more());
    });

    it("the keyboard's click on it: opens with the first item focused; Escape returns the focus to More", async () => {
      await render(start({ focused: true, opened: 'keyboard' }));
      expect(menu()).not.toBeNull();
      await vi.waitFor(() => expect(document.activeElement).toBe(menuItems()[0]));
      menu()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
      await vi.waitFor(() => expect(menu()).toBeNull());
      expect(document.activeElement).toBe(more());
    });
  });
});
