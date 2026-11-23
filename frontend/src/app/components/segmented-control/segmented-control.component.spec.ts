import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MatTooltip } from '@angular/material/tooltip';
import { COLLAPSE_MS, SegmentedControlComponent, SegmentedOption } from './segmented-control.component';

type Pick = 'all' | 'watchlist' | 'watching' | 'watched';

const OPTIONS: SegmentedOption<Pick>[] = [
  { value: 'all', label: 'All' },
  { value: 'watchlist', label: 'Watchlist' },
  { value: 'watching', label: 'Watching' },
  { value: 'watched', label: 'Watched' },
];

@Component({
  imports: [SegmentedControlComponent],
  template: `<app-segmented-control label="Quick filter" [options]="options()" [value]="value()" (changed)="picked.push($event)" />`,
})
class Host {
  readonly options = signal<SegmentedOption<Pick>[]>(OPTIONS);
  readonly value = signal<Pick>('all');
  readonly picked: Pick[] = [];
}

/** jsdom has no layout: every button is as wide as ten pixels per character of its label. */
function stubWidths(perChar = 10) {
  return vi
    .spyOn(HTMLElement.prototype, 'offsetWidth', 'get')
    .mockImplementation(function (this: HTMLElement) {
      return this.classList.contains('option') ? (this.textContent?.trim().length ?? 0) * perChar : 0;
    });
}

describe('SegmentedControlComponent', () => {
  let fixture: ComponentFixture<Host>;
  const view = window as unknown as { matchMedia?: unknown };

  async function create(setup?: (host: Host) => void) {
    fixture = TestBed.createComponent(Host);
    setup?.(fixture.componentInstance);
    await fixture.whenStable();
  }

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    delete view.matchMedia;
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;
  const radios = () => [...el().querySelectorAll<HTMLButtonElement>('[role=radio]')];
  const option = (value: string) => el().querySelector<HTMLButtonElement>(`button[data-value=${value}]`);
  const labels = () => radios().map((r) => r.textContent?.trim());
  const key = (target: HTMLElement, k: string) =>
    target.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true }));
  const focused = () => (document.activeElement as HTMLElement | null)?.dataset['value'];

  async function set(patch: { options?: SegmentedOption<Pick>[]; value?: Pick }) {
    if (patch.options) host().options.set(patch.options);
    if (patch.value) host().value.set(patch.value);
    await fixture.whenStable();
  }

  /** The same without waiting (for fake timers): one change detection. */
  function setNow(patch: { options?: SegmentedOption<Pick>[]; value?: Pick }) {
    if (patch.options) host().options.set(patch.options);
    if (patch.value) host().value.set(patch.value);
    fixture.detectChanges();
  }

  const withoutWatching = () => OPTIONS.map((o) => (o.value === 'watching' ? { ...o, present: false } : o));

  it('is a radio group with its label, one radio per option and aria-checked on the active one', async () => {
    await create((h) => h.value.set('watched'));
    const group = el().querySelector('[role=radiogroup]')!;
    expect(group.getAttribute('aria-label')).toBe('Quick filter');
    expect(labels()).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
    expect(radios().map((r) => r.getAttribute('aria-checked'))).toEqual(['false', 'false', 'false', 'true']);
  });

  it('has one tab stop, on the active option', async () => {
    await create((h) => h.value.set('watchlist'));
    expect(radios().map((r) => r.tabIndex)).toEqual([-1, 0, -1, -1]);
  });

  it('emits the clicked option, but not the active one again, and never changes its value itself', async () => {
    await create();
    option('watched')!.click();
    option('all')!.click();
    await fixture.whenStable();
    expect(host().picked).toEqual(['watched']);
    expect(option('all')!.getAttribute('aria-checked')).toBe('true'); // until the page sets the value
    await set({ value: 'watched' });
    expect(option('watched')!.getAttribute('aria-checked')).toBe('true');
    expect(option('watched')!.tabIndex).toBe(0);
  });

  it('arrow keys move the focus and select, wrapping at both ends', async () => {
    await create();
    option('all')!.focus();
    key(option('all')!, 'ArrowRight');
    expect(focused()).toBe('watchlist');
    key(document.activeElement as HTMLElement, 'ArrowDown');
    expect(focused()).toBe('watching');
    await set({ value: 'watching' });
    key(option('watching')!, 'ArrowLeft');
    expect(focused()).toBe('watchlist');
    await set({ value: 'watchlist' });
    key(option('watchlist')!, 'ArrowUp');
    await set({ value: 'all' });
    key(option('all')!, 'ArrowLeft'); // wraps to the end
    expect(focused()).toBe('watched');
    await set({ value: 'watched' });
    key(option('watched')!, 'ArrowRight'); // and to the start
    expect(focused()).toBe('all');
    expect(host().picked).toEqual(['watchlist', 'watching', 'watchlist', 'all', 'watched', 'all']);
  });

  it('Home and End go to the first and the last option', async () => {
    await create((h) => h.value.set('watchlist'));
    option('watchlist')!.focus();
    key(option('watchlist')!, 'End');
    expect(focused()).toBe('watched');
    key(option('watched')!, 'Home');
    expect(focused()).toBe('all');
    expect(host().picked).toEqual(['watched', 'all']);
  });

  it('a disabled option is aria-disabled, takes the focus with its tooltip, but is never selected', async () => {
    await create((h) =>
      h.options.set(OPTIONS.map((o) => (o.value === 'watchlist' ? { ...o, disabled: true, tooltip: 'Not now' } : o))),
    );
    const disabled = option('watchlist')!;
    expect(disabled.getAttribute('aria-disabled')).toBe('true');
    expect(disabled.getAttribute('role')).toBe('radio');
    const tooltip = fixture.debugElement
      .queryAll(By.directive(MatTooltip))
      .find((d) => d.nativeElement === disabled)!
      .injector.get(MatTooltip);
    expect(tooltip.message).toBe('Not now');
    disabled.click();
    expect(host().picked).toEqual([]);
    option('all')!.focus();
    key(option('all')!, 'ArrowRight');
    await fixture.whenStable();
    expect(focused()).toBe('watchlist');
    expect(disabled.tabIndex).toBe(0); // the tab stop follows the focus
    expect(host().picked).toEqual([]);
    key(disabled, 'ArrowRight');
    expect(focused()).toBe('watching');
    expect(host().picked).toEqual(['watching']);
  });

  it('an icon-only option has its label as aria-label and no text', async () => {
    await create((h) => {
      h.options.set([
        { value: 'all', label: 'List view', icon: 'list', iconOnly: true },
        { value: 'watched', label: 'Card view', icon: 'grid_view', iconOnly: true },
      ]);
    });
    expect(radios().map((r) => r.getAttribute('aria-label'))).toEqual(['List view', 'Card view']);
    expect(el().querySelector('.text')).toBeNull();
    expect(radios()[1].querySelector('mat-icon')?.textContent?.trim()).toBe('grid_view');
  });

  describe('options that are not present', () => {
    it('an option that starts not present is not in the DOM', async () => {
      await create((h) => h.options.set(withoutWatching()));
      expect(labels()).toEqual(['All', 'Watchlist', 'Watched']);
      expect(option('watching')).toBeNull();
    });

    it('a disappearing option leaves the radio group at once, collapses, and is gone afterwards', async () => {
      await create();
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      setNow({ options: withoutWatching() });
      const leaving = option('watching')!;
      expect(leaving).not.toBeNull(); // still collapsing
      expect(leaving.getAttribute('role')).toBeNull();
      expect(leaving.getAttribute('aria-checked')).toBeNull();
      expect(leaving.tabIndex).toBe(-1);
      expect(leaving.closest('.slot')!.hasAttribute('inert')).toBe(true);
      expect(leaving.closest('.slot')!.classList).toContain('collapsed');
      expect(labels()).toEqual(['All', 'Watchlist', 'Watched']);
      vi.advanceTimersByTime(COLLAPSE_MS);
      fixture.detectChanges();
      expect(option('watching')).toBeNull();
    });

    it('arrow keys, Home and End skip it', async () => {
      await create((h) => {
        h.options.set(OPTIONS.map((o) => (o.value === 'all' || o.value === 'watching' ? { ...o, present: false } : o)));
        h.value.set('watchlist');
      });
      option('watchlist')!.focus();
      key(option('watchlist')!, 'ArrowRight');
      expect(focused()).toBe('watched');
      key(option('watched')!, 'ArrowRight');
      expect(focused()).toBe('watchlist');
      key(option('watchlist')!, 'ArrowLeft');
      expect(focused()).toBe('watched');
      key(option('watched')!, 'Home');
      expect(focused()).toBe('watchlist');
      key(option('watchlist')!, 'End');
      expect(focused()).toBe('watched');
    });

    it('is not focusable while it collapses, and the active option going away emits nothing', async () => {
      await create((h) => h.value.set('watching'));
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      setNow({ options: withoutWatching() });
      expect(host().picked).toEqual([]);
      // the tab stop moves to an option that is there
      expect(radios().filter((r) => r.tabIndex === 0).map((r) => r.dataset['value'])).toEqual(['all']);
      expect(option('watching')!.tabIndex).toBe(-1);
    });

    it('present again, it shows again and is reachable', async () => {
      await create((h) => h.options.set(withoutWatching()));
      await set({ options: OPTIONS });
      expect(labels()).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
      expect(option('watching')!.getAttribute('aria-checked')).toBe('false');
      expect(option('watching')!.closest('.slot')!.hasAttribute('inert')).toBe(false);
      option('watchlist')!.focus();
      key(option('watchlist')!, 'ArrowRight');
      expect(focused()).toBe('watching');
    });

    it('coming back while it still collapses keeps the same element', async () => {
      await create();
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      const element = option('watching');
      setNow({ options: withoutWatching() });
      setNow({ options: OPTIONS });
      vi.advanceTimersByTime(COLLAPSE_MS);
      fixture.detectChanges();
      expect(option('watching')).toBe(element);
      expect(option('watching')!.getAttribute('role')).toBe('radio');
      expect(option('watching')!.closest('.slot')!.classList).not.toContain('collapsed');
    });

    it('under reduced motion it goes at once', async () => {
      // (the tooltip's BreakpointObserver listens too)
      view.matchMedia = vi.fn((q: string) => ({
        matches: q === '(prefers-reduced-motion: reduce)',
        addListener: () => undefined,
        removeListener: () => undefined,
      }));
      await create();
      await set({ options: withoutWatching() });
      expect(option('watching')).toBeNull();
      await set({ options: OPTIONS });
      expect(option('watching')!.closest('.slot')!.classList).not.toContain('collapsed');
    });
  });

  describe('the pill', () => {
    const pill = () => el().querySelector('.pill') as HTMLElement;

    it('sits under the active option, measured from the options', async () => {
      stubWidths();
      await create((h) => h.value.set('watching'));
      // All (30) + Watchlist (90) before Watching (80)
      expect(pill().style.left).toBe('120px');
      expect(pill().style.width).toBe('80px');
      expect(pill().classList).toContain('placed');
      await set({ value: 'watched' });
      expect(pill().style.left).toBe('200px');
      expect(pill().style.width).toBe('70px');
    });

    it('without a ResizeObserver, is measured again on window resize', async () => {
      const widths = stubWidths();
      await create((h) => h.value.set('watchlist'));
      expect(pill().style.left).toBe('30px');
      widths.mockImplementation(function (this: HTMLElement) {
        return this.classList.contains('option') ? (this.textContent?.trim().length ?? 0) * 12 : 0;
      });
      window.dispatchEvent(new Event('resize'));
      await fixture.whenStable();
      expect(pill().style.left).toBe('36px');
      expect(pill().style.width).toBe('108px');
    });

    it('goes to its place in the layout the options end up in when one disappears', async () => {
      stubWidths();
      await create((h) => h.value.set('watched'));
      expect(pill().style.left).toBe('200px');
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      setNow({ options: withoutWatching() });
      expect(pill().style.left).toBe('120px'); // at once, not following the collapse
    });

    it('is not placed while the active option is not there', async () => {
      stubWidths();
      await create((h) => h.value.set('watching'));
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      setNow({ options: withoutWatching() });
      expect(pill().classList).not.toContain('placed');
    });
  });
});
