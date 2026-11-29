import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ShortsCommand, ShortsPlayerComponent } from '../../components/shorts-player/shorts-player.component';
import { EntryShort } from '../../models/short.model';
import { closeGuard } from '../../utils/dialog-close';
import { shortLabel, shortSite } from '../../utils/short-link';
import { afterEnd, step } from '../../utils/shorts-queue';
import { PlayerInfo, isPlayingState } from '../../utils/youtube-player';

/** What the entry page hands the shorts dialog. */
export interface ShortsDialogData {
  entryId: string;
  /** The entry's title, for the dialog's accessible name. */
  title: string;
  /** The entry's shorts as the page loaded them. */
  shorts: EntryShort[];
}

/** The tooltip of the buttons Instagram's player can't follow. */
export const INSTAGRAM_CONTROLS_HINT = "Instagram's player can't be controlled from here";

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
 * (play / pause, mute, repeat; up, down). It opens on the first short and plays it; a YouTube video that ends plays
 * again (repeat on) or the next one, stopping after the last; up and down wrap around; mute and repeat hold while the
 * dialog is open. Instagram's player can't be controlled: its play, mute and repeat are disabled with a hint, nothing
 * advances by itself. Keys (not while typing or in the list): up / down page, Space play / pause, M mute. Escape and a
 * click beside it close it (`utils/dialog-close`); closing destroys the frame, which stops playback.
 */
@Component({
  selector: 'app-shorts-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, MatTooltipModule, ShortsPlayerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts.page.html',
  styleUrl: './shorts.page.scss',
})
export class ShortsPage {
  private readonly ref = inject<MatDialogRef<ShortsPage, EntryShort[]>>(MatDialogRef);
  protected readonly data = inject<ShortsDialogData>(MAT_DIALOG_DATA);

  /** The entry's shorts, in order (changed by the list, step 30.7). */
  readonly shorts = signal<EntryShort[]>([...this.data.shorts]);
  /** The index of the short on the player. */
  readonly index = signal(0);
  readonly current = computed(() => this.shorts()[this.index()] ?? null);
  protected readonly site = computed(() => shortSite(this.current()?.video));
  protected readonly label = computed(() => {
    const c = this.current();
    return c ? shortLabel(c) : '';
  });
  protected readonly position = computed(() =>
    this.shorts().length > 0 ? `${this.index() + 1} of ${this.shorts().length}` : '',
  );

  /** The player's reported state (YouTube), null until it reported one for this video. */
  readonly state = signal<number | null>(null);
  readonly playing = computed(() => isPlayingState(this.state()));
  readonly muted = signal(false);
  readonly repeat = signal(false);
  /** Instagram's player can't follow play, mute and repeat. */
  protected readonly controllable = computed(() => this.site() === 'YOUTUBE');
  protected readonly INSTAGRAM_CONTROLS_HINT = INSTAGRAM_CONTROLS_HINT;
  protected readonly command = signal<ShortsCommand | null>(null);
  private seq = 0;

  constructor() {
    closeGuard(this.ref, () => this.attemptClose());
    this.ref.keydownEvents?.().subscribe((event) => this.onKey(event));
  }

  /** Plays the short at `index` (a new frame; it starts by itself). */
  play(index: number): void {
    if (index === this.index()) {
      this.send('restart');
      return;
    }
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
    if (this.controllable()) {
      this.send(this.playing() ? 'pause' : 'play');
    }
  }

  toggleMute(): void {
    if (this.controllable()) {
      this.muted.update((m) => !m);
    }
  }

  toggleRepeat(): void {
    if (this.controllable()) {
      this.repeat.update((r) => !r);
    }
  }

  protected onInfo(info: PlayerInfo): void {
    if (info.state !== undefined) this.state.set(info.state);
    if (info.muted !== undefined) this.muted.set(info.muted);
  }

  /** A YouTube video ended: repeat, the next, or stop after the last. */
  protected onEnded(): void {
    const next = afterEnd(this.index(), this.shorts().length, this.repeat());
    if (next.kind === 'replay') {
      this.send('restart');
    } else if (next.kind === 'play') {
      this.play(next.index);
    }
  }

  /** Escape and a click beside the dialog. */
  protected attemptClose(): void {
    this.close();
  }

  protected close(): void {
    this.ref.close(this.shorts());
  }

  private send(kind: ShortsCommand['kind']): void {
    this.command.set({ kind, seq: ++this.seq });
  }

  /** The dialog's keys; not while typing, in the list, or (Space) on a button, which Space presses itself. */
  private onKey(event: KeyboardEvent): void {
    if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return;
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
