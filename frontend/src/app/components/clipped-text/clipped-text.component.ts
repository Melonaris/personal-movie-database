import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  effect,
  inject,
  input,
  output,
} from '@angular/core';

/**
 * A text on one line, cut with "…" when its box is too narrow (plan.md → Feature 9: titles in rows, cards, results and
 * tasks). It emits whether it is cut, so the focusable parent (a link, a button) shows the full text in a tooltip only
 * then. Measured after every change of the text, on window resize and when its box changes size (`ResizeObserver`).
 * Inputs and outputs only.
 */
@Component({
  selector: 'app-clipped-text',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './clipped-text.component.html',
  styleUrl: './clipped-text.component.scss',
  host: { '(window:resize)': 'measure()' },
})
export class ClippedTextComponent {
  readonly text = input.required<string>();
  /** Whether the text is cut; emitted when that changes (it starts as not cut, so a first `false` is not emitted). */
  readonly cut = output<boolean>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private resizeObserver: ResizeObserver | null = null;
  private destroyed = false;
  private isCut = false;

  constructor() {
    effect(() => {
      this.text();
      afterNextRender(() => this.measure(), { injector: this.injector });
    });
    afterNextRender(() => this.observe());
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.resizeObserver?.disconnect();
    });
  }

  /** Cut when the text's full width is more than its box's. */
  measure(): void {
    if (this.destroyed) return;
    const box = this.host.nativeElement;
    const cut = box.scrollWidth > box.clientWidth;
    if (cut !== this.isCut) {
      this.isCut = cut;
      this.cut.emit(cut);
    }
  }

  private observe(): void {
    if (this.destroyed || typeof ResizeObserver === 'undefined') return;
    this.resizeObserver = new ResizeObserver(() => this.measure());
    this.resizeObserver.observe(this.host.nativeElement);
  }
}
