import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { prefersReducedMotion } from '../../utils/motion';

/** One option of a segmented control. */
export interface SegmentedOption<T extends string = string> {
  value: T;
  /** The visible text, or the accessible name of an icon-only option. */
  label: string;
  /** A Material Symbols icon before the label (or instead of it, with `iconOnly`). */
  icon?: string;
  /** Shows only the icon; the label becomes the option's `aria-label`. */
  iconOnly?: boolean;
  /** Focusable but not selectable (`aria-disabled`); `tooltip` says why. */
  disabled?: boolean;
  /** A tooltip on the option (also on keyboard focus). */
  tooltip?: string;
  /** Whether the option is there (default true). One that goes away collapses with its animation and leaves the group. */
  present?: boolean;
}

/**
 * How long a disappearing option stays in the DOM: the label fades out first (200 ms), then the width collapses
 * (280 ms, starting 160 ms after), plus a little slack. The durations themselves are the motion tokens of
 * `_motion.scss` (0 ms under reduced motion, where the option is removed at once).
 */
export const COLLAPSE_MS = 480;

const isPresent = (o: SegmentedOption): boolean => o.present !== false;

/**
 * The sliding segmented control (plan.md → Feature 9 "Sliding segmented control"): a radio group whose active option
 * sits on an amber pill that slides to it. Inputs and outputs only: it emits the option the user picks and never
 * changes its value itself, also when the active option goes away (the page emits the fallback).
 *
 * Keyboard: one tab stop (roving `tabindex`), the arrow keys move and select (wrapping), Home / End; a disabled option
 * takes the focus but is not selected. Options may appear and disappear (`present`): an appearing one grows from
 * width 0 and then fades its label in; a disappearing one fades its label out, then collapses, and is removed from
 * the DOM afterwards. While it is not present it has no `role="radio"`, is `inert` and is skipped by the keys.
 */
@Component({
  selector: 'app-segmented-control',
  imports: [MatIconModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './segmented-control.component.html',
  styleUrl: './segmented-control.component.scss',
})
export class SegmentedControlComponent<T extends string = string> {
  readonly options = input.required<SegmentedOption<T>[]>();
  /** The active option's value. */
  readonly value = input.required<T>();
  /** The group's accessible name. */
  readonly label = input.required<string>();
  /** The option the user picked (never the active one again, never a disabled one). */
  readonly changed = output<T>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Values that are no longer present but still collapsing. */
  private readonly leaving = signal<ReadonlySet<T>>(new Set());
  /** Values that just became present and still start at width 0 (until they have been measured once). */
  private readonly entering = signal<ReadonlySet<T>>(new Set());
  /** The natural width of each rendered option's button, measured from the DOM. */
  private readonly widths = signal<ReadonlyMap<T, number>>(new Map());
  /** The option that has the focus (it carries the tab stop while the group has the focus). */
  private readonly focused = signal<T | null>(null);
  /** The pill slides only once it has been placed (it does not fly in on the first render). */
  protected readonly sliding = signal(false);

  private presentBefore: ReadonlySet<T> | null = null;
  private readonly timers = new Map<T, ReturnType<typeof setTimeout>>();
  private resizeObserver: ResizeObserver | null = null;
  /** The window's resize listener, only where there is no `ResizeObserver`. */
  private windowResize: (() => void) | null = null;
  private destroyed = false;

  /** The options in the DOM: the present ones and those still collapsing. */
  protected readonly rendered = computed(() =>
    this.options().filter((o) => isPresent(o) || this.leaving().has(o.value)),
  );

  /** The options the keys move between, in order. */
  private readonly reachable = computed(() => this.options().filter(isPresent));

  /** The option with `tabindex="0"`: the focused one, else the active one, else the first that is there. */
  protected readonly tabStop = computed<T | null>(() => {
    const reachable = this.reachable();
    const focused = this.focused();
    if (focused !== null && reachable.some((o) => o.value === focused)) return focused;
    const value = this.value();
    if (reachable.some((o) => o.value === value)) return value;
    return reachable[0]?.value ?? null;
  });

  /**
   * Where the pill goes: under the active option in the layout the options end up in (present options at their natural
   * width, the others at 0), so it slides there once instead of following the widths while they animate. Null while
   * the active option is not there or not measured.
   */
  protected readonly pill = computed(() => {
    const value = this.value();
    const widths = this.widths();
    let left = 0;
    for (const o of this.reachable()) {
      const width = widths.get(o.value) ?? 0;
      if (o.value === value) return width > 0 ? { left, width } : null;
      left += width;
    }
    return null;
  });

  constructor() {
    effect(() => {
      const options = this.options();
      untracked(() => this.follow(options));
    });
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.timers.forEach((t) => clearTimeout(t));
      this.resizeObserver?.disconnect();
      if (this.windowResize) window.removeEventListener('resize', this.windowResize);
    });
  }

  /** Whether an option is drawn collapsed: not present (collapsing), or present but not yet grown. */
  protected collapsed(o: SegmentedOption<T>): boolean {
    return !isPresent(o) || this.entering().has(o.value);
  }

  /** The option's slot width: 0 while collapsed, else its measured width (the width transition needs a number). */
  protected slotWidth(o: SegmentedOption<T>): number | null {
    if (this.collapsed(o)) return 0;
    const width = this.widths().get(o.value) ?? 0;
    return width > 0 ? width : null;
  }

  // --- presence --------------------------------------------------------------------------------------------------

  /** Starts the appear / disappear animations of the options whose `present` changed. */
  private follow(options: SegmentedOption<T>[]): void {
    const now = new Set(options.filter(isPresent).map((o) => o.value));
    const before = this.presentBefore;
    this.presentBefore = now;
    if (before) {
      const animate = !prefersReducedMotion();
      const leaving = new Set(this.leaving());
      const entering = new Set(this.entering());
      for (const value of now) {
        if (before.has(value)) continue;
        if (leaving.delete(value)) {
          // back before it was gone: it grows again from where it is
          clearTimeout(this.timers.get(value));
          this.timers.delete(value);
        } else if (animate) {
          entering.add(value);
        }
      }
      for (const value of before) {
        if (now.has(value)) continue;
        entering.delete(value);
        if (animate) {
          leaving.add(value);
          this.timers.set(
            value,
            setTimeout(() => this.gone(value), COLLAPSE_MS),
          );
        }
      }
      this.leaving.set(leaving);
      this.entering.set(entering);
    }
    afterNextRender(() => this.afterRender(), { injector: this.injector });
  }

  private gone(value: T): void {
    this.timers.delete(value);
    const leaving = new Set(this.leaving());
    if (leaving.delete(value)) this.leaving.set(leaving);
  }

  /**
   * After the options are in the DOM: measure them (which also lays out the collapsed start of an appearing option, so
   * its growth is a transition), then let the appearing ones grow, and watch the buttons for size changes.
   */
  private afterRender(): void {
    if (this.destroyed) return;
    this.measure();
    if (this.entering().size > 0) this.entering.set(new Set());
    if (!this.sliding() && this.pill()) {
      // placed without a transition; it slides from the next change on
      const start = () => !this.destroyed && this.sliding.set(true);
      if (typeof requestAnimationFrame === 'function') requestAnimationFrame(start);
      else setTimeout(start);
    }
    this.observe();
  }

  // --- measuring -------------------------------------------------------------------------------------------------

  /** Measures every rendered option's natural width (its button is `max-content` wide, whatever its slot's width). */
  measure(): void {
    const widths = new Map<T, number>();
    for (const button of this.buttons()) {
      widths.set(button.dataset['value'] as T, button.offsetWidth);
    }
    const old = this.widths();
    if (widths.size !== old.size || [...widths].some(([v, w]) => old.get(v) !== w)) this.widths.set(widths);
  }

  /** A button that changes size (a font that loads, a label that changes, a parent that shows it) is measured again. */
  private observe(): void {
    if (typeof ResizeObserver === 'undefined') {
      if (!this.windowResize) {
        this.windowResize = () => this.measure();
        window.addEventListener('resize', this.windowResize);
      }
      return;
    }
    this.resizeObserver ??= new ResizeObserver(() => this.measure());
    this.resizeObserver.disconnect();
    for (const button of this.buttons()) this.resizeObserver.observe(button);
  }

  private buttons(): HTMLElement[] {
    return [...this.host.nativeElement.querySelectorAll<HTMLElement>('button.option')];
  }

  // --- picking -----------------------------------------------------------------------------------------------------

  protected pick(o: SegmentedOption<T>): void {
    if (!isPresent(o) || o.disabled || o.value === this.value()) return;
    this.changed.emit(o.value);
  }

  protected onFocusIn(o: SegmentedOption<T>): void {
    if (isPresent(o)) this.focused.set(o.value);
  }

  protected onFocusOut(event: FocusEvent): void {
    const next = event.relatedTarget as Node | null;
    if (!next || !this.host.nativeElement.contains(next)) this.focused.set(null);
  }

  /** Arrow keys move and select (wrapping), Home / End go to the first / last option; options not there are skipped. */
  protected onKeydown(event: KeyboardEvent): void {
    const reachable = this.reachable();
    if (reachable.length === 0) return;
    const current = reachable.findIndex((o) => o.value === this.tabStop());
    let next: number;
    switch (event.key) {
      case 'ArrowRight':
      case 'ArrowDown':
        next = (current + 1) % reachable.length;
        break;
      case 'ArrowLeft':
      case 'ArrowUp':
        next = (current - 1 + reachable.length) % reachable.length;
        break;
      case 'Home':
        next = 0;
        break;
      case 'End':
        next = reachable.length - 1;
        break;
      default:
        return;
    }
    event.preventDefault();
    const option = reachable[next];
    this.focused.set(option.value);
    this.buttons()
      .find((b) => b.dataset['value'] === option.value)
      ?.focus();
    this.pick(option);
  }
}
