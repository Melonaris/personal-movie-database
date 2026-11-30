import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Observable, map } from 'rxjs';
import { askConfirm } from '../../components/confirm-dialog/confirm-dialog.component';
import { ShortMove, ShortsListComponent } from '../../components/shorts-list/shorts-list.component';
import { ShortsCommand, ShortsPlayerComponent } from '../../components/shorts-player/shorts-player.component';
import { ShortsVolumeComponent } from '../../components/shorts-volume/shorts-volume.component';
import { EntryShort } from '../../models/short.model';
import { ShortService } from '../../services/short.service';
import { failureMessage, fieldErrorsOf } from '../../utils/api-error';
import { closeGuard } from '../../utils/dialog-close';
import { shortLabel } from '../../utils/short-link';
import { LIST_FIRST_HEIGHT, clampListHeight, readListHeight, writeListHeight } from '../../utils/shorts-list-height';
import { afterEnd, indexAfterMove, indexAfterRemove, moveItem, step } from '../../utils/shorts-queue';
import { PlayerInfo, isPlayingState } from '../../utils/youtube-player';

/** What the entry page hands the shorts dialog. */
export interface ShortsDialogData {
  entryId: string;
  /** The entry's title, for the dialog's accessible name. */
  title: string;
  /** The entry's shorts as the page loaded them. */
  shorts: EntryShort[];
}

/** The dialog's head (the list grows to just below it). */
const HEAD_HEIGHT = 56;

/** The dialog's size (plan.md → Feature 22 "The dialog"; full screen on a phone, `styles.scss`). */
export function shortsDialogConfig(data: ShortsDialogData): MatDialogConfig<ShortsDialogData> {
  return {
    data,
    panelClass: 'shorts-dialog',
    width: '390px',
    height: '574px',
    maxWidth: 'calc(100vw - 32px)',
    maxHeight: 'calc(100dvh - 32px)',
    ariaLabel: `Shorts: ${data.title}`,
    autoFocus: 'dialog',
    restoreFocus: true,
  };
}

/**
 * The shorts dialog (step 30, plan.md → Feature 22 "The dialog"): dialog content that calls services, opened by the
 * entry page. The head ("Shorts", "N of M", close), the player (`components/shorts-player`) and the side buttons
 * (play / pause, mute with its volume slider (`components/shorts-volume`), repeat; up, down). It opens on the first short and plays it; a YouTube video that ends plays
 * again (repeat on) or the next one, stopping after the last; up and down wrap around; volume, mute and repeat
 * hold while the dialog is open. Keys (not while typing or in the list): up / down page, Space play / pause, M mute. Escape and a
 * click beside it close it (`utils/dialog-close`); closing destroys the frame, which stops playback.
 *
 * The list (`components/shorts-list`, step 30.7) lies over the player at the bottom: Escape closes an open list first;
 * without shorts the dialog opens with the list open and the add field focused. Moves show at once and are saved (a
 * failed save loads the list again with a message); Remove asks first; added links append and the first short ever
 * added goes on the player, waiting for play. The list's height is remembered in the browser (`utils/shorts-list-height`).
 *
 * Every list the server answered while the dialog is open (an add, a move, a remove, the reload after a failed change)
 * is told through {@link changed} (step 30.12), so the entry page's button follows at once; the dialog's result on
 * close is the list as well.
 */
@Component({
  selector: 'app-shorts-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    ShortsListComponent,
    ShortsPlayerComponent,
    ShortsVolumeComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts.page.html',
  styleUrl: './shorts.page.scss',
})
export class ShortsPage {
  private readonly ref = inject<MatDialogRef<ShortsPage, EntryShort[]>>(MatDialogRef);
  protected readonly data = inject<ShortsDialogData>(MAT_DIALOG_DATA);
  private readonly service = inject(ShortService);
  private readonly dialog = inject(MatDialog);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Asks before a short is removed (D5; replaceable in specs). */
  confirmRemove: (label: string) => Observable<boolean> = (label) =>
    askConfirm(this.dialog, {
      title: 'Remove this short?',
      message: `"${label}" leaves this entry's shorts.`,
      answers: [
        { value: 'cancel', label: 'Cancel' },
        { value: 'remove', label: 'Remove', primary: true },
      ],
      safe: 'cancel',
    }).pipe(map((answer) => answer === 'remove'));

  /** The list as the server has it now, after each change while the dialog is open (step 30.12; the page subscribes). */
  readonly changed = output<EntryShort[]>();

  /** The entry's shorts, in order (changed by the list, step 30.7). */
  readonly shorts = signal<EntryShort[]>([...this.data.shorts]);
  /** The index of the short on the player. */
  readonly index = signal(0);
  readonly current = computed(() => this.shorts()[this.index()] ?? null);
  protected readonly label = computed(() => {
    const c = this.current();
    return c ? shortLabel(c) : '';
  });
  protected readonly position = computed(() =>
    this.shorts().length > 0 ? `${this.index() + 1} of ${this.shorts().length}` : '',
  );

  /** The player's reported state, null until it reported one for this video. */
  readonly state = signal<number | null>(null);
  readonly playing = computed(() => isPlayingState(this.state()));
  readonly muted = signal(false);
  /** The volume to play at, 0 to 100; a mute keeps it for the unmute. */
  readonly volume = signal(50);
  /** The level the slider was last let go at above 0: restored when it is slid down to 0. */
  private settledVolume = 50;
  /** Nothing plays by itself when the dialog opens; once a short was picked or paged to, the next ones do. */
  readonly autoplay = signal(false);
  readonly repeat = signal(false);
  protected readonly command = signal<ShortsCommand | null>(null);
  private seq = 0;

  /** The list is open: always at first without shorts (plan.md: the field focused). */
  readonly listOpen = signal(this.data.shorts.length === 0);
  /** The list's open height before clamping: the remembered one, else half the player. */
  readonly listHeight = signal(readListHeight() ?? LIST_FIRST_HEIGHT);
  /** The dialog's own height (the list grows to just below the head). */
  private readonly hostHeight = signal(574);
  protected readonly listMax = computed(() => this.hostHeight() - HEAD_HEIGHT);
  protected readonly listShownHeight = computed(() => clampListHeight(this.listHeight(), this.listMax()));
  readonly addBusy = signal(false);
  readonly addError = signal<string | null>(null);
  readonly listMessage = signal<string | null>(null);
  protected readonly added = signal(0);
  protected readonly focusAdd = signal(this.data.shorts.length === 0 ? 1 : 0);

  constructor() {
    // before the close guard: an open list takes Escape first (the guard skips a handled key)
    this.ref.keydownEvents?.().subscribe((event) => this.onKey(event));
    closeGuard(this.ref, () => this.close());
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const el = this.host.nativeElement;
      const measure = () => {
        if (el.clientHeight > 0) this.hostHeight.set(el.clientHeight);
      };
      measure();
      if (typeof ResizeObserver === 'undefined') return;
      const observer = new ResizeObserver(measure);
      observer.observe(el);
      destroyRef.onDestroy(() => observer.disconnect());
    });
  }

  /** Plays the short at `index` (a new frame; it starts by itself). */
  play(index: number): void {
    if (index === this.index()) {
      this.send('restart');
      return;
    }
    this.autoplay.set(true);
    this.state.set(null);
    this.index.set(index);
  }

  /** Up (-1) and down (+1), wrapping around. */
  page(delta: -1 | 1): void {
    const count = this.shorts().length;
    if (count > 1) {
      this.play(step(this.index(), count, delta));
    }
  }

  togglePlay(): void {
    this.send(this.playing() ? 'pause' : 'play');
  }

  toggleMute(): void {
    this.muted.update((m) => !m);
  }

  /** The slider moves: 0 mutes (keeping the volume), anything above sets the volume and unmutes. */
  protected slideVolume(level: number): void {
    if (level > 0) this.volume.set(level);
    this.muted.set(level === 0);
  }

  /** The slider was let go. Left at 0, an unmute goes back to where it was before this slide. */
  protected settleVolume(level: number): void {
    if (level > 0) {
      this.settledVolume = level;
    } else {
      this.volume.set(this.settledVolume);
    }
  }

  toggleRepeat(): void {
    this.repeat.update((r) => !r);
  }

  protected onInfo(info: PlayerInfo): void {
    if (info.state !== undefined) this.state.set(info.state);
    if (info.muted !== undefined) this.muted.set(info.muted);
  }

  /** The video ended: repeat, the next, or stop after the last. */
  protected onEnded(): void {
    const next = afterEnd(this.index(), this.shorts().length, this.repeat());
    if (next.kind === 'replay') {
      this.send('restart');
    } else if (next.kind === 'play') {
      this.play(next.index);
    }
  }

  // --- the list (step 30.7) ---------------------------------------------------------------------------------------

  protected setListOpen(open: boolean): void {
    this.listOpen.set(open);
    if (!open) this.listMessage.set(null);
  }

  protected listResized(height: number): void {
    this.listHeight.set(height);
  }

  protected listSettled(height: number): void {
    const clamped = clampListHeight(height, this.listMax());
    this.listHeight.set(clamped);
    writeListHeight(clamped);
  }

  /** A row was picked: it plays and the list closes. */
  protected picked(index: number): void {
    this.play(index);
    this.setListOpen(false);
  }

  /** A move shows at once and is saved; a failed save loads the list again with a message. */
  protected moved(move: ShortMove): void {
    const before = this.shorts();
    const list = moveItem(before, move.from, move.to);
    this.index.set(indexAfterMove(this.index(), move.from, move.to));
    this.shorts.set(list);
    this.listMessage.set(null);
    this.service.order(this.data.entryId, list.map((s) => s.id)).subscribe({
      next: (saved) => this.replaceList(saved),
      error: (err: unknown) => this.reload(failureMessage(err, 'Could not save the order.')),
    });
  }

  /** Remove asks first (D5); removing the current short plays the one that takes its place. */
  protected removeAt(index: number): void {
    const target = this.shorts()[index];
    if (!target) return;
    this.confirmRemove(shortLabel(target)).subscribe((yes) => {
      if (!yes) return;
      this.service.remove(this.data.entryId, target.id).subscribe({
        next: () => {
          const at = this.shorts().findIndex((s) => s.id === target.id);
          if (at < 0) return;
          const list = this.shorts().filter((s) => s.id !== target.id);
          const current = this.index();
          if (at === current) this.state.set(null);
          this.shorts.set(list);
          this.index.set(indexAfterRemove(current, at, list.length));
          this.listMessage.set(null);
          this.changed.emit(list);
          if (list.length === 0) this.focusAdd.update((n) => n + 1);
        },
        error: (err: unknown) => this.reload(failureMessage(err, 'Could not remove the short.')),
      });
    });
  }

  /** Appends the links (all or none); the first short ever added goes on the player, waiting for play. */
  protected addLinks(links: string[]): void {
    const wasEmpty = this.shorts().length === 0;
    this.addBusy.set(true);
    this.addError.set(null);
    this.service.add(this.data.entryId, links).subscribe({
      next: (list) => {
        this.addBusy.set(false);
        this.replaceList(list);
        if (wasEmpty && list.length > 0) {
          this.state.set(null);
          this.index.set(0);
        }
        this.added.update((n) => n + 1);
      },
      error: (err: unknown) => {
        this.addBusy.set(false);
        const errors = fieldErrorsOf(err);
        const first = errors ? Object.values(errors)[0] : undefined;
        this.addError.set(first ?? failureMessage(err, 'Could not add the short.'));
      },
    });
  }

  /** The server's list, keeping the current short on the player when it is still there; told to the page. */
  private replaceList(list: EntryShort[]): void {
    const currentId = this.current()?.id;
    this.shorts.set(list);
    const at = list.findIndex((s) => s.id === currentId);
    if (at >= 0) {
      this.index.set(at);
    } else if (this.index() >= list.length) {
      this.index.set(Math.max(0, list.length - 1));
    }
    this.changed.emit(list);
  }

  /** Loads the list again after a failed change, with the message why. */
  private reload(message: string): void {
    this.listMessage.set(message);
    this.service.list(this.data.entryId).subscribe({
      next: (list) => this.replaceList(list),
      error: () => undefined,
    });
  }

  protected close(): void {
    this.ref.close(this.shorts());
  }

  private send(kind: ShortsCommand['kind']): void {
    this.command.set({ kind, seq: ++this.seq });
  }

  /**
   * The dialog's keys; not while typing, in the list, or (Space) on a button, which Space presses itself. Escape
   * closes an open list first (with shorts; without any the dialog closes at once, through the close guard).
   */
  private onKey(event: KeyboardEvent): void {
    if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return;
    if (event.key === 'Escape') {
      if (this.listOpen() && this.shorts().length > 0 && !event.shiftKey) {
        event.preventDefault();
        this.setListOpen(false);
      }
      return;
    }
    const target = event.target instanceof Element ? event.target : null;
    if (target?.closest('input, textarea, select, [contenteditable=""], [contenteditable="true"], .shorts-list')) {
      return;
    }
    if (this.shorts().length === 0) return;
    if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
      event.preventDefault();
      this.page(event.key === 'ArrowUp' ? -1 : 1);
    } else if (event.key === ' ' || event.key === 'Spacebar') {
      if (target?.closest('button, a, [role=button]')) return;
      event.preventDefault();
      this.togglePlay();
    } else if (event.key === 'm' || event.key === 'M') {
      event.preventDefault();
      this.toggleMute();
    }
  }
}
