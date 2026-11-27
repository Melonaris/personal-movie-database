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
} from '@angular/core';
import { highlightParts } from '../../utils/highlight';

/**
 * A text on one line, cut with "…" when its box is too narrow (plan.md → Feature 9: titles in rows, cards, results and
 * tasks). It emits whether it is cut, so the focusable parent (a link, a button) shows the full text in a tooltip only
 * then. Measured after every change of the text and when its box changes size (`ResizeObserver`; the window's resize
 * event only where there is none). With `highlight`, the matches of that text (ignoring case) are wrapped in `<mark>`
 * (step 22: the Actors page's search); the text itself stays one line.
 * With `lines` above 1 (step 26: the entry page's overview) the text wraps and is cut after that many lines instead,
 * measured by its height; `lines` 0 shows the whole text, wrapped, and is never cut.
 * Inputs and outputs only.
 */
@Component({
  selector: 'app-clipped-text',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './clipped-text.component.html',
  styleUrl: './clipped-text.component.scss',
  host: {
    '[class.lines]': 'lines() !== 1',
    '[class.clamped]': 'lines() > 1',
    '[style.--clip-lines]': 'lines() > 1 ? lines() : null',
  },
})
export class ClippedTextComponent {
  readonly text = input.required<string>();
  /** A search text whose matches are marked (blank: none). */
  readonly highlight = input('');
  /** How many lines are shown before the text is cut: 1 (one line, the default), more (wrapped), 0 (all, never cut). */
  readonly lines = input(1);
  /** Whether the text is cut; emitted when that changes (it starts as not cut, so a first `false` is not emitted). */
  readonly cut = output<boolean>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  private resizeObserver: ResizeObserver | null = null;
  private destroyed = false;
  private isCut = false;

  protected readonly parts = computed(() => highlightParts(this.text(), this.highlight()));

  constructor() {
    effect(() => {
      this.parts();
      this.lines();
      afterNextRender(() => this.measure(), { injector: this.injector });
    });
    afterNextRender(() => this.observe());
    this.destroyRef.onDestroy(() => {
      this.destroyed = true;
      this.resizeObserver?.disconnect();
    });
  }

  /** Cut when the text's full width is more than its box's (or, over several lines, its full height). */
  measure(): void {
    if (this.destroyed) return;
    const box = this.host.nativeElement;
    const lines = this.lines();
    const cut = lines === 1 ? box.scrollWidth > box.clientWidth : lines > 1 && box.scrollHeight > box.clientHeight;
    if (cut !== this.isCut) {
      this.isCut = cut;
      this.cut.emit(cut);
    }
  }

  private observe(): void {
    if (this.destroyed) return;
    if (typeof ResizeObserver === 'undefined') {
      const onResize = () => this.measure();
      window.addEventListener('resize', onResize);
      this.destroyRef.onDestroy(() => window.removeEventListener('resize', onResize));
      return;
    }
    this.resizeObserver = new ResizeObserver(() => this.measure());
    this.resizeObserver.observe(this.host.nativeElement);
  }
}
