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
import { isShortKey, shortEmbedUrl } from '../../utils/short-link';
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

/** How often and how long the player is asked to start talking after its frame loaded. */
const LISTEN_EVERY_MS = 250;
const LISTEN_TRIES = 40;

interface Frame {
  key: string;
  url: SafeResourceUrl;
}

/**
 * The shorts player (step 30, plan.md → Feature 22 "The dialog" and "Embeds and security"): one YouTube short in a
 * 9:16 box and a thin progress bar under it (the app's own, from the player's messages; YouTube's controls are off,
 * step 30.11). Nothing of the app's lies on the player but the dialog's list (the source button was removed in step
 * 30.12). With the trailer overlay the only component that embeds anything.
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
  /** The player's volume, 0 to 100 (held across videos like the mute). */
  readonly volume = input(100);
  /** Play, pause or restart. */
  readonly command = input<ShortsCommand | null>(null);
  /** Start the video by itself; read when its frame is built (a later change doesn't rebuild the frame). */
  readonly autoplay = input(true);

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
    return [{ key, url: this.sanitizer.bypassSecurityTrustResourceUrl(shortEmbedUrl(key, origin, untracked(this.autoplay))) }];
  });
  protected readonly frameTitle = computed(() => this.label() || 'Short');

  private readonly frame = viewChild<ElementRef<HTMLIFrameElement>>('frame');

  protected readonly progress = signal(0);
  private ready = false;
  private lastState: number | null = null;
  private time: { current?: number; duration?: number } = {};
  private pending: { func: PlayerFunction; args: unknown[] }[] = [];
  /** The mute the player last reported, and whether it caught up with the mute asked for. */
  private reportedMuted: boolean | null = null;
  private muteConfirmed = false;
  private listenTimer: ReturnType<typeof setInterval> | null = null;

  constructor() {
    const destroyRef = inject(DestroyRef);
    const view = this.document.defaultView;
    const onMessage = (event: MessageEvent) => this.onMessage(event);
    view?.addEventListener('message', onMessage);
    destroyRef.onDestroy(() => {
      view?.removeEventListener('message', onMessage);
      this.stopListening();
    });

    // a new video: a new frame, nothing known about it yet
    effect(() => {
      this.video();
      untracked(() => this.reset());
    });
    effect(() => {
      const muted = this.muted();
      untracked(() => {
        this.muteConfirmed = this.reportedMuted === muted;
        this.send(muted ? 'mute' : 'unMute');
      });
    });
    effect(() => {
      const volume = this.volume();
      untracked(() => {
        this.send('setVolume', [volume]);
        // a new volume must not end a mute
        if (this.muted()) this.send('mute');
      });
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

  private onMessage(event: MessageEvent): void {
    if (!fromPlayer(event, this.frame()?.nativeElement.contentWindow, YOUTUBE_EMBED_ORIGIN)) return;
    const info = readPlayerMessage(event.data);
    if (!info) return;
    if (!this.ready) {
      this.ready = true;
      this.stopListening();
      // what was asked before the player listened, and the volume and mute that hold for every video
      this.post(commandMessage('setVolume', [this.volume()]));
      this.post(commandMessage(this.muted() ? 'mute' : 'unMute'));
      for (const { func, args } of this.pending) {
        this.post(commandMessage(func, args));
      }
      this.pending = [];
    }
    if (info.currentTime !== undefined) this.time.current = info.currentTime;
    if (info.duration !== undefined) this.time.duration = info.duration;
    this.progress.set(progressOf(this.time.current, this.time.duration));
    this.checkMute(info);
    this.info.emit(info);
    if (info.state !== undefined && info.state !== this.lastState) {
      this.lastState = info.state;
      if (info.state === PLAYER_STATE.ENDED) {
        this.progress.set(1);
        this.ended.emit();
      }
    }
  }

  /**
   * A report of the mute that contradicts what was asked, before the player did as asked, is old news (a new player
   * starts unmuted): it is dropped. A later change is the player's own and is told.
   */
  private checkMute(info: PlayerInfo): void {
    if (info.muted === undefined) return;
    this.reportedMuted = info.muted;
    if (info.muted === this.muted()) {
      this.muteConfirmed = true;
    } else if (!this.muteConfirmed) {
      delete info.muted;
    }
  }

  /** Sends a command to the player now, or once it listens. */
  private send(func: PlayerFunction, args: unknown[] = []): void {
    if (!this.ready) {
      // volume and mute are sent on ready anyway; keep only the latest play / pause / seek
      if (func === 'seekTo') {
        this.pending = [...this.pending, { func, args }];
      } else if (func !== 'mute' && func !== 'unMute' && func !== 'setVolume') {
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
    this.reportedMuted = null;
    this.muteConfirmed = false;
    this.progress.set(0);
  }

  private stopListening(): void {
    if (this.listenTimer !== null) {
      clearInterval(this.listenTimer);
      this.listenTimer = null;
    }
  }
}
