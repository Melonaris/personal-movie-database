import { CdkDrag, CdkDragDrop, CdkDropList } from '@angular/cdk/drag-drop';
import {
  ChangeDetectionStrategy,
  Component,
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
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { EntryShort } from '../../models/short.model';
import { MAX_SHORTS, newShortLinks, shortLabel } from '../../utils/short-link';
import { LIST_CLOSE_BELOW, LIST_KEY_STEP, LIST_MIN_HEIGHT } from '../../utils/shorts-list-height';

/** A move of the list: the short at `from` goes to `to`. */
export interface ShortMove {
  from: number;
  to: number;
}

/** A pointer moving less than this is a click, not a drag. */
const DRAG_START = 4;

/**
 * The shorts list (step 30, plan.md → Feature 22 "The list"): a panel at the bottom of the shorts dialog, over the
 * player. Closed it is one bar ("All shorts · N", "Add a short" without any) that opens it. Open it has a drag handle
 * above its title bar; dragging either (or the up / down keys on the handle, 40 px a press) resizes it between 240 px
 * and `maxHeight`; dragged under 190 px (or a key under 240) it closes and keeps the height it had. Rows: YouTube.s
 * icon, the label, "YouTube" and "now showing" on the current one; a click or Enter plays one; remove. A row is moved
 * by dragging it (on touch after a short hold, so a swipe still scrolls), or with the up / down keys on its grip. The
 * add field takes one or several links (spaces or line breaks) and checks them before they are sent.
 * Inputs and outputs only: the dialog keeps the list, saves and remembers the height.
 */
@Component({
  selector: 'app-shorts-list',
  imports: [CdkDrag, CdkDropList, MatButtonModule, MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts-list.component.html',
  styleUrl: './shorts-list.component.scss',
  host: {
    class: 'shorts-list',
    '[class.open]': 'open()',
    '[style.height.px]': 'open() ? height() : null',
  },
})
export class ShortsListComponent {
  private readonly injector = inject(Injector);

  readonly shorts = input<EntryShort[]>([]);
  /** The index of the short on the player. */
  readonly current = input(0);
  readonly open = input(false);
  /** The open height (px), already clamped by the dialog. */
  readonly height = input(300);
  /** The largest open height: just below the dialog's head. */
  readonly maxHeight = input(518);
  /** An add is being saved. */
  readonly busy = input(false);
  /** The server's answer to the last add, when it refused it. */
  readonly addError = input<string | null>(null);
  /** A message about the list (a move or a remove that failed). */
  readonly message = input<string | null>(null);
  /** Counts the adds that were saved: the field clears and the list scrolls to its end. */
  readonly added = input(0);
  /** Counts the requests to put the focus into the add field. */
  readonly focusAdd = input(0);

  readonly openChange = output<boolean>();
  /** The height while it is dragged or changed by a key. */
  readonly heightChange = output<number>();
  /** The height at the end of a drag or key press (the dialog remembers it). */
  readonly heightSettled = output<number>();
  readonly play = output<number>();
  readonly move = output<ShortMove>();
  readonly remove = output<number>();
  readonly add = output<string[]>();

  protected readonly count = computed(() => this.shorts().length);
  protected readonly barText = computed(() =>
    this.count() === 0 ? 'Add a short' : `All shorts · ${this.count()}`,
  );
  protected readonly rows = computed(() =>
    this.shorts().map((s, i) => ({
      short: s,
      index: i,
      label: shortLabel(s),
    })),
  );
  protected readonly full = computed(() => this.count() >= MAX_SHORTS);

  protected readonly text = signal('');
  private readonly localError = signal<string | null>(null);
  protected readonly error = computed(() => this.localError() ?? this.addError());

  private readonly field = viewChild<ElementRef<HTMLTextAreaElement>>('field');
  private readonly rowList = viewChild<ElementRef<HTMLElement>>('rowList');

  private drag: { startY: number; startHeight: number; moved: boolean; last: number } | null = null;
  private suppressClick = false;
  /** A row is being dragged: the click that ends the drag plays and removes nothing. */
  private rowDragged = false;

  constructor() {
    // opening shows the current short's row
    effect(() => {
      if (!this.open()) return;
      untracked(() => this.afterRender(() => this.showCurrent()));
    });
    effect(() => {
      if (this.added() === 0) return;
      untracked(() => {
        this.text.set('');
        this.localError.set(null);
        this.afterRender(() => {
          const list = this.rowList()?.nativeElement;
          if (list) list.scrollTop = list.scrollHeight;
        });
      });
    });
    effect(() => {
      if (this.focusAdd() === 0) return;
      untracked(() => this.afterRender(() => this.field()?.nativeElement.focus()));
    });
  }

  /** The title bar: a click opens a closed list and closes an open one (not after a drag). */
  protected barClicked(): void {
    if (this.suppressClick) {
      this.suppressClick = false;
      return;
    }
    this.openChange.emit(!this.open());
  }

  protected dragStart(event: PointerEvent): void {
    if (!this.open() || event.button !== 0) return;
    this.drag = { startY: event.clientY, startHeight: this.height(), moved: false, last: this.height() };
    try {
      (event.currentTarget as Element | null)?.setPointerCapture?.(event.pointerId);
    } catch {
      // no capture (an unknown pointer): the drag still follows the moves over the element
    }
  }

  protected dragMove(event: PointerEvent): void {
    const drag = this.drag;
    if (!drag) return;
    const dy = drag.startY - event.clientY;
    if (!drag.moved && Math.abs(dy) < DRAG_START) return;
    drag.moved = true;
    drag.last = Math.min(this.maxHeight(), drag.startHeight + dy);
    this.heightChange.emit(Math.max(0, drag.last));
  }

  protected dragEnd(): void {
    const drag = this.drag;
    this.drag = null;
    if (!drag?.moved) return;
    this.suppressClick = true;
    setTimeout(() => (this.suppressClick = false));
    if (drag.last < LIST_CLOSE_BELOW) {
      // closes and keeps the height it had
      this.heightChange.emit(drag.startHeight);
      this.openChange.emit(false);
      return;
    }
    const settled = Math.max(LIST_MIN_HEIGHT, drag.last);
    this.heightChange.emit(settled);
    this.heightSettled.emit(settled);
  }

  /** Up / down on the handle: 40 px a press; under 240 the list closes and keeps its height. */
  protected handleKey(event: KeyboardEvent): void {
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
    event.preventDefault();
    event.stopPropagation();
    const next = this.height() + (event.key === 'ArrowUp' ? LIST_KEY_STEP : -LIST_KEY_STEP);
    if (next < LIST_MIN_HEIGHT) {
      this.openChange.emit(false);
      return;
    }
    const settled = Math.min(this.maxHeight(), next);
    this.heightChange.emit(settled);
    this.heightSettled.emit(settled);
  }

  protected pick(index: number): void {
    if (!this.rowDragged) this.play.emit(index);
  }

  protected removeClicked(index: number): void {
    if (!this.rowDragged) this.remove.emit(index);
  }

  protected rowDragStarted(): void {
    this.rowDragged = true;
  }

  /** The click that ends a drag comes right after it, before this timer. */
  protected rowDragEnded(): void {
    setTimeout(() => (this.rowDragged = false));
  }

  protected rowDropped(event: CdkDragDrop<unknown>): void {
    if (event.previousIndex !== event.currentIndex) {
      this.move.emit({ from: event.previousIndex, to: event.currentIndex });
    }
  }

  /** Up / down on a row's grip move it one place; the focus stays on the grip. */
  protected gripKey(event: KeyboardEvent, index: number): void {
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
    event.preventDefault();
    const to = index + (event.key === 'ArrowUp' ? -1 : 1);
    if (to < 0 || to >= this.count()) return;
    const grip = event.currentTarget as HTMLElement;
    this.move.emit({ from: index, to });
    this.afterRender(() => grip.focus());
  }

  protected typed(value: string): void {
    this.text.set(value);
    this.localError.set(null);
  }

  /** Enter adds (Shift+Enter is a line break: several links may be pasted). */
  protected fieldKey(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.submit();
    }
  }

  protected submit(event?: Event): void {
    event?.preventDefault();
    if (this.busy()) return;
    const checked = newShortLinks(
      this.text(),
      this.shorts().map((s) => s.video),
    );
    if ('error' in checked) {
      this.localError.set(checked.error);
      return;
    }
    this.localError.set(null);
    this.add.emit(checked.links);
  }

  private showCurrent(): void {
    const row = this.rowList()?.nativeElement.querySelector<HTMLElement>('.row.current');
    row?.scrollIntoView?.({ block: 'nearest' });
  }

  private afterRender(run: () => void): void {
    afterNextRender(run, { injector: this.injector });
  }
}
