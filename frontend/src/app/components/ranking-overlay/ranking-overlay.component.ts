import { CdkDrag, CdkDragDrop, CdkDropList, CdkDropListGroup } from '@angular/cdk/drag-drop';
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
  linkedSignal,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RankingEntry, RankingRound, RoundPlace } from '../../models/ranking.model';
import { closeGuard } from '../../utils/dialog-close';
import { typeYearText } from '../../utils/field-format';
import { askConfirm } from '../confirm-dialog/confirm-dialog.component';
import {
  Slots,
  canTie,
  clickEntry,
  dropEntry,
  emptySlots,
  isComplete,
  isTiedWithPrevious,
  moveDown,
  moveUp,
  placeOf,
  placesOf,
  slotOf,
  slotPlaces,
  toggleTie,
} from '../../utils/ranking-order';
import { PosterComponent } from '../poster/poster.component';

/** The overlay's heading, also its accessible name. */
export const RANKING_HEADING = 'Rank these 5';

/** The drop list of the entries without a place (the slots are 0 to 4). */
const POOL = -1;

/** A click this soon after a drag ended belongs to the drag, not to click-in-order. */
const CLICK_AFTER_DRAG_MS = 300;

let nextId = 0;

/**
 * The ranking overlay (step 23.7, plan.md → Feature 14 "Where rounds are asked for", ranking-spec 14.4 and 16.2): the 5
 * entries of a round (title, poster, type and year; no score), which the person puts on five places, best first, by
 * clicking them in order or dragging them onto the places (both at once), with ties (drop onto a taken place, or "same
 * place as previous"), and by keyboard (Enter places or takes out, the arrow keys move, T ties). Submit only when all
 * 5 have a place. The order lives in `utils/ranking-order`.
 *
 * Inputs and outputs only: `services/ranking-overlay.service` opens it as a Material dialog, loads the rounds, sends
 * what `submitted` emits and sets the inputs. Later, Stop, the close button and Escape close the dialog; the round on
 * screen is then never sent.
 */
@Component({
  selector: 'app-ranking-overlay',
  imports: [
    CdkDropListGroup,
    CdkDropList,
    CdkDrag,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    PosterComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ranking-overlay.component.html',
  styleUrl: './ranking-overlay.component.scss',
})
export class RankingOverlayComponent {
  private readonly ref = inject<MatDialogRef<RankingOverlayComponent>>(MatDialogRef, {
    optional: true,
  });
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly dialog = inject(MatDialog);

  /** The round on screen; `null` while the first one loads (or after a load failed, with `error`). */
  readonly round = input<RankingRound | null>(null);
  /** The caller's progress: "1 of 3", "Rounds this session: 4"; nothing for a single round. */
  readonly progress = input<string | null>(null);
  /** A submit or the next round is on its way: Submit waits. */
  readonly busy = input(false);
  /** The break reminder instead of a round ("Rank entries", every 8 rounds). */
  readonly pause = input(false);
  /** Offer "Later" (the rounds at login and after an entry becomes eligible). */
  readonly later = input(false);
  /** A neutral line above the round, e.g. that the last one could not be saved. */
  readonly notice = input<string | null>(null);
  /** What went wrong with the last load or submit. */
  readonly error = input<string | null>(null);

  /** The 5 places of the round on screen, sent by the caller. */
  readonly submitted = output<RoundPlace[]>();
  /** Try again after a round could not be loaded. */
  readonly retry = output<void>();
  /** Continue after the break reminder. */
  readonly continued = output<void>();

  protected readonly heading = RANKING_HEADING;
  protected readonly ids = { hint: `ranking-hint-${nextId}`, keys: `ranking-keys-${nextId++}` };
  protected readonly poolId = POOL;

  protected readonly slots = linkedSignal<RankingRound | null, Slots>({
    source: this.round,
    computation: () => emptySlots(),
  });
  /** The last change in words, for screen readers. */
  protected readonly announcement = signal('');

  private readonly entries = computed(() => this.round()?.entries ?? []);
  private readonly byId = computed(() => new Map(this.entries().map((e) => [e.id, e])));
  protected readonly pool = computed(() =>
    this.entries().filter((e) => slotOf(this.slots(), e.id) < 0),
  );
  protected readonly rows = computed(() => {
    const slots = this.slots();
    const places = slotPlaces(slots);
    const byId = this.byId();
    return slots.map((ids, index) => ({
      index,
      place: places[index],
      entries: ids.map((id) => byId.get(id)).filter((e): e is RankingEntry => !!e),
    }));
  });
  protected readonly complete = computed(() =>
    isComplete(
      this.slots(),
      this.entries().map((e) => e.id),
    ),
  );

  private lastDragEnd = 0;

  constructor() {
    // Escape and a click beside it close it like "Later" (step 28.16), asking first when the round has places filled
    closeGuard(this.ref, () => this.attemptClose());
    // A new round, the break reminder or an error: the focus goes to its first control.
    effect(() => {
      const target = this.pause()
        ? 'button.continue'
        : this.round()
          ? 'button.pick'
          : this.error()
            ? 'button.retry'
            : null;
      if (!target) return;
      untracked(() => afterNextRender(() => this.focus(target), { injector: this.injector }));
    });
  }

  protected meta(entry: RankingEntry): string {
    return typeYearText(entry.type, entry.year);
  }

  /** The entry's accessible name: title, type and year, and its place. */
  protected label(entry: RankingEntry): string {
    return `${entry.title}, ${this.meta(entry)}, ${this.placeText(this.slots(), entry.id)}`;
  }

  protected tied(id: string): boolean {
    return isTiedWithPrevious(this.slots(), id);
  }

  protected canTie(id: string): boolean {
    return canTie(this.slots(), id);
  }

  /** Click in order: place it on the next free place, or take it back out. */
  protected pick(id: string): void {
    if (Date.now() - this.lastDragEnd < CLICK_AFTER_DRAG_MS) return;
    this.change(clickEntry(this.slots(), id), id);
  }

  protected tie(id: string): void {
    this.change(toggleTie(this.slots(), id), id, `button.tie[data-entry="${id}"]`);
  }

  protected dropped(event: CdkDragDrop<number, number, string>): void {
    const id = event.item.data;
    const target = event.container.data;
    this.change(dropEntry(this.slots(), id, target === POOL ? null : target), id, null);
  }

  protected dragEnded(): void {
    this.lastDragEnd = Date.now();
  }

  /** The keyboard: arrows move a placed entry, T or = is "same place as previous", Delete takes it out. */
  protected key(event: KeyboardEvent, id: string): void {
    const slots = this.slots();
    let next: Slots | null = null;
    if (event.key === 'ArrowUp') next = moveUp(slots, id);
    else if (event.key === 'ArrowDown') next = moveDown(slots, id);
    else if (event.key === 't' || event.key === 'T' || event.key === '=')
      next = toggleTie(slots, id);
    else if ((event.key === 'Delete' || event.key === 'Backspace') && slotOf(slots, id) >= 0) {
      next = clickEntry(slots, id);
    }
    if (next === null) return;
    event.preventDefault();
    this.change(next, id);
  }

  protected submit(): void {
    if (!this.complete() || this.busy()) return;
    this.submitted.emit(placesOf(this.slots()));
  }

  protected close(): void {
    this.ref?.close();
  }

  /** Escape, a click beside it: closes, after asking when entries of the round on screen already have a place. */
  private attemptClose(): void {
    const placed = !this.pause() && this.round() !== null && this.slots().some((slot) => slot.length > 0);
    if (!placed) {
      this.close();
      return;
    }
    askConfirm(this.dialog, {
      title: 'Stop ranking?',
      message: 'The order of this round is not saved.',
      answers: [
        { value: 'stop', label: 'Stop' },
        { value: 'keep', label: 'Keep ranking', primary: true },
      ],
      safe: 'keep',
    }).subscribe((answer) => {
      if (answer === 'stop') this.close();
    });
  }

  /**
   * Applies a change and tells screen readers the entry's new place. The entry's button moves to another list, so the
   * focus follows it (`focusOn`, by default the entry itself; `null` leaves the focus alone, as after a drag).
   */
  private change(
    next: Slots,
    id: string,
    focusOn: string | null = `button.pick[data-entry="${id}"]`,
  ): void {
    if (next === this.slots()) return;
    this.slots.set(next);
    const entry = this.byId().get(id);
    if (entry) this.announcement.set(`${entry.title}: ${this.placeText(next, id)}`);
    if (focusOn) afterNextRender(() => this.focus(focusOn), { injector: this.injector });
  }

  private placeText(slots: Slots, id: string): string {
    const place = placeOf(slots, id);
    if (place === null) return 'no place yet';
    return slots[slotOf(slots, id)].length > 1 ? `place ${place}, tied` : `place ${place}`;
  }

  private focus(selector: string): void {
    this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus();
  }
}
