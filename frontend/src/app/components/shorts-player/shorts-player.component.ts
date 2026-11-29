import { DOCUMENT } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { YOUTUBE_EMBED_ORIGIN } from '../../utils/embed-origins';
import { isShortKey, shortEmbedUrl, sourceUrl } from '../../utils/short-link';
import {
  PLAYER_STATE,
  PlayerFunction,
  PlayerInfo,
  commandMessage,
  fromPlayer,
  listeningMessage,
  progressOf,
  readPlayerMessage,
} from '../../utils/youtube-player';

/** A command for the player: a new object each time (the same kind twice is two commands). */
export interface ShortsCommand {
  kind: 'play' | 'pause' | 'restart';
  seq: number;
}

/**
 * Where the source button sits above the player's bottom edge (step 30.11, measured on the 253 × 450 player with
 * `controls=0`): YouTube draws its "Shorts" logo 24 to 47 px from the bottom (paused, ended, on hover) and, before a
 * video has started, the channel and title lines up to about 68 px from the bottom, both reaching to about 36 to 42 px
 * from the right. So the button sits just above them.
 */
export const SOURCE_BUTTON_BOTTOM = 76;

/** The source button fades out this long after the video started playing (step 30.11). */
export const SOURCE_HIDE_MS = 3000;

/** How often and how long the player is asked to start talking after its frame loaded. */
const LISTEN_EVERY_MS = 250;
const LISTEN_TRIES = 40;

interface Frame {
  key: string;
  url: SafeResourceUrl;
}

/**
 * The shorts player (step 30, plan.md → Feature 22 "The dialog" and "Embeds and security"): one YouTube short in a
 * 9:16 box, the source button on top of it (bottom right, above the player's own marks) and a thin progress bar
 * under it (the app's own, from the player's messages; YouTube's controls are off, step 30.11). The source button
 * fades out {@link SOURCE_HIDE_MS} after the video started playing and comes back when it is paused or ended, when the
 * pointer enters the player and while it has the keyboard focus (CSS). With the trailer overlay the only component
 * that embeds anything.
 *
 * YouTube's no-cookie player runs in a `credentialless` frame (no cookies, step 30.1), controlled through
 * `postMessage` without YouTube's script (`utils/youtube-player`): messages go to its origin only and are taken only
 * from that origin and the current frame. It reports its state (`info`) and when a video ended (`ended`).
 *
 * The frame is built only from a key the shorts rule accepted (`shortEmbedUrl`, under `EMBED_ORIGINS`): one of the
 * two places that bypass Angular's resource-URL sanitizing. A new video is a new frame; destroying the component
 * destroys the frame, which stops playback. Inputs and outputs only.
 */
@Component({
  selector: 'app-shorts-player',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts-player.component.html',
  styleUrl: './shorts-player.component.scss',
})
export class ShortsPlayerComponent {
  private readonly sanitizer = inject(DomSanitizer);
  private readonly document = inject(DOCUMENT);

  /** The stored key of the short to play. */
  readonly video = input.required<string>();
  /** The short's label, for the frame's title. */
  readonly label = input('');
  /** Mute the player (held across videos while the dialog is open). */
  readonly muted = input(false);
  /** Play, pause or restart. */
  readonly command = input<ShortsCommand | null>(null);

  /** What the player reported. */
  readonly info = output<PlayerInfo>();
  /** The video ended. */
  readonly ended = output<void>();

  /** Nothing is framed for a value the shorts rule doesn't accept. */
  private readonly playable = computed(() => isShortKey(this.video()));
  protected readonly frames = computed<Frame[]>(() => {
    const key = this.video();
    if (!this.playable()) {
      return [];
    }
    const origin = this.document.location?.origin ?? '';
    return [{ key, url: this.sanitizer.bypassSecurityTrustResourceUrl(shortEmbedUrl(key, origin)) }];
  });
  protected readonly source = computed(() => (this.playable() ? sourceUrl(this.video()) : null));
  protected readonly SOURCE_BUTTON_BOTTOM = SOURCE_BUTTON_BOTTOM;
  protected readonly frameTitle = computed(() => this.label() || 'Short');

  private readonly frame = viewChild<ElementRef<HTMLIFrameElement>>('frame');

  protected readonly progress = signal(0);
  /** The source button is shown (it fades out while the video plays). */
  protected readonly sourceShown = signal(true);
  private hideTimer: ReturnType<typeof setTimeout> | null = null;
  private ready = false;
  private lastState: number | null = null;
  private time: { current?: number; duration?: number } = {};
  private pending: { func: PlayerFunction; args: unknown[] }[] = [];
  private listenTimer: ReturnType<typeof setInterval> | null = null;

  constructor() {
    const destroyRef = inject(DestroyRef);
    const view = this.document.defaultView;
    const onMessage = (event: MessageEvent) => this.onMessage(event);
    view?.addEventListener('message', onMessage);
    destroyRef.onDestroy(() => {
      view?.removeEventListener('message', onMessage);
      this.stopListening();
      this.clearHide();
    });

    // a new video: a new frame, nothing known about it yet
    effect(() => {
      this.video();
      untracked(() => this.reset());
    });
    effect(() => {
      const muted = this.muted();
      untracked(() => this.send(muted ? 'mute' : 'unMute'));
    });
    effect(() => {
      const command = this.command();
      if (!command) return;
      untracked(() => {
        if (command.kind === 'restart') {
          this.send('seekTo', [0, true]);
          this.send('playVideo');
        } else {
          this.send(command.kind === 'play' ? 'playVideo' : 'pauseVideo');
        }
      });
    });
  }

  /** The frame loaded: the player is asked to start talking until it answers. */
  protected frameLoaded(): void {
    this.stopListening();
    let tries = 0;
    const ask = () => {
      if (this.ready || ++tries > LISTEN_TRIES) {
        this.stopListening();
        return;
      }
      this.post(listeningMessage());
    };
    ask();
    this.listenTimer = setInterval(ask, LISTEN_EVERY_MS);
  }

  /** The pointer entered the player: the source button shows (and fades again while the video plays). */
  protected pointerEntered(): void {
    this.showSource();
  }

  /** The source button: the page opens in a new tab (the link itself); the video pauses. */
  protected sourceOpened(): void {
    this.send('pauseVideo');
  }

  private onMessage(event: MessageEvent): void {
    if (!fromPlayer(event, this.frame()?.nativeElement.contentWindow, YOUTUBE_EMBED_ORIGIN)) return;
    const info = readPlayerMessage(event.data);
    if (!info) return;
    if (!this.ready) {
      this.ready = true;
      this.stopListening();
      // what was asked before the player listened, and the mute that holds for every video
      this.post(commandMessage(this.muted() ? 'mute' : 'unMute'));
      for (const { func, args } of this.pending) {
        this.post(commandMessage(func, args));
      }
      this.pending = [];
    }
    if (info.currentTime !== undefined) this.time.current = info.currentTime;
    if (info.duration !== undefined) this.time.duration = info.duration;
    this.progress.set(progressOf(this.time.current, this.time.duration));
    this.info.emit(info);
    if (info.state !== undefined && info.state !== this.lastState) {
      this.lastState = info.state;
      if (info.state === PLAYER_STATE.ENDED) {
        this.progress.set(1);
        this.ended.emit();
      }
      if (info.state === PLAYER_STATE.PLAYING) {
        // the fade starts once (also after buffering at the start); playing on after buffering keeps it faded
        if (this.sourceShown() && this.hideTimer === null) this.showSource();
      } else if (info.state !== PLAYER_STATE.BUFFERING) {
        this.clearHide();
        this.sourceShown.set(true);
      }
    }
  }

  /** Sends a command to the player now, or once it listens. */
  private send(func: PlayerFunction, args: unknown[] = []): void {
    if (!this.ready) {
      // mute / unMute is sent on ready anyway; keep only the latest play / pause / seek
      if (func === 'seekTo') {
        this.pending = [...this.pending, { func, args }];
      } else if (func !== 'mute' && func !== 'unMute') {
        this.pending = [...this.pending.filter((p) => p.func === 'seekTo'), { func, args }];
      }
      return;
    }
    this.post(commandMessage(func, args));
  }

  private post(message: string): void {
    this.frame()?.nativeElement.contentWindow?.postMessage(message, YOUTUBE_EMBED_ORIGIN);
  }

  private reset(): void {
    this.stopListening();
    this.ready = false;
    this.lastState = null;
    this.time = {};
    this.pending = [];
    this.progress.set(0);
    this.clearHide();
    this.sourceShown.set(true);
  }

  /** Shows the source button; while the video plays it fades out again after {@link SOURCE_HIDE_MS}. */
  private showSource(): void {
    this.clearHide();
    this.sourceShown.set(true);
    if (this.lastState === PLAYER_STATE.PLAYING) {
      this.hideTimer = setTimeout(() => {
        this.hideTimer = null;
        this.sourceShown.set(false);
      }, SOURCE_HIDE_MS);
    }
  }

  private clearHide(): void {
    if (this.hideTimer !== null) {
      clearTimeout(this.hideTimer);
      this.hideTimer = null;
    }
  }

  private stopListening(): void {
    if (this.listenTimer !== null) {
      clearInterval(this.listenTimer);
      this.listenTimer = null;
    }
  }
}
