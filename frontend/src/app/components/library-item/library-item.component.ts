import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { Entry } from '../../models/entry.model';
import { Watchthrough } from '../../models/watch.model';
import { typeYearText } from '../../utils/field-format';
import { isRankable } from '../../utils/score-format';
import { episodeFraction, episodeText } from '../../utils/watch-format';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PosterComponent } from '../poster/poster.component';
import { ProgressTrackComponent } from '../progress-track/progress-track.component';
import { ScoreBadgeComponent } from '../score-badge/score-badge.component';
import { PillStatus, StatusPillComponent } from '../status-pill/status-pill.component';

/** A library entry as a row of the list or as a card of the grid. */
export type LibraryItemView = 'row' | 'card';

/** The watch progress the item shows (from `GET /api/continue-watching`). */
export type ItemProgress = Pick<
  Watchthrough,
  'currentSeason' | 'currentEpisode' | 'seasonEpisodes' | 'episodesWatched' | 'totalEpisodes'
>;

/**
 * The item asks for its context menu: where to open it (viewport coordinates: the pointer, or below the ⋮ button or
 * the link) and from what, so the page can put the focus back there.
 */
export interface LibraryMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button of a row, or the link itself (right-click, long-press, the menu key, Shift+F10). */
  source: 'button' | 'row';
}

/** How long a touch has to rest on an item before its menu opens. */
export const LONG_PRESS_MS = 500;
/** How far a touch may move and still count as a long-press. */
const LONG_PRESS_SLOP_PX = 10;
/** A second request this soon after the first is the same gesture (a long-press also fires `contextmenu`). */
const REPEAT_MS = 600;

let nextId = 0;

/**
 * One entry of the library (plan.md → Feature 9 "Library page"), a link to its page: poster, title (one line, the full
 * title in a tooltip only when it is cut, also on keyboard focus), the item badge after it, the ranking score (step
 * 23.8: where the rating badge was; "Unranked", or nothing without watch history), type and year,
 * the status pill (Watchlist and Watching; none for Watched) and, for a series being watched, the episode and the
 * progress bar. The link's accessible name is the title; the rest is its description. A row has a ⋮ button
 * "Actions for <title>"; rows and cards ask for the page's context menu (`menuRequested`) on a right-click, a touch
 * long-press (about 500 ms; the click that follows doesn't open the entry) and the menu key or Shift+F10 on the link
 * (plan.md → Feature 15). Inputs and outputs only.
 */
@Component({
  selector: 'app-library-item',
  imports: [
    RouterLink,
    MatIconModule,
    MatTooltipModule,
    ClippedTextComponent,
    ItemBadgeComponent,
    PosterComponent,
    ProgressTrackComponent,
    ScoreBadgeComponent,
    StatusPillComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './library-item.component.html',
  styleUrl: './library-item.component.scss',
  host: {
    '[attr.data-view]': 'view()',
    '(contextmenu)': 'onContextMenu($event)',
    '(pointerdown)': 'onPointerDown($event)',
    '(pointermove)': 'onPointerMove($event)',
    '(pointerup)': 'cancelPress()',
    '(pointercancel)': 'cancelPress()',
    '(pointerleave)': 'cancelPress()',
  },
})
export class LibraryItemComponent {
  readonly entry = input.required<Entry>();
  readonly view = input<LibraryItemView>('row');
  /** The progress of the running watchthrough of a series being watched, when the list has it. */
  readonly progress = input<ItemProgress | null | undefined>(null);
  /** The page's context menu is open for this entry (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /**
   * Whether the item asks for a context menu at all (right-click, long-press, menu key); false where the page has none
   * (an actor's page), so the browser's own menu shows and a long-press is an ordinary tap.
   */
  readonly menu = input(true);
  /** An extra line of a card below the type and year (an actor's roles on the actor page). */
  readonly note = input<string | null | undefined>(null);
  /** The item asks for its context menu. */
  readonly menuRequested = output<LibraryMenuRequest>();

  /** Whether the title is cut (then the link carries the tooltip). */
  protected readonly cut = signal(false);

  private readonly id = `library-item-${nextId++}`;
  protected readonly ids = {
    name: `${this.id}-name`,
    meta: `${this.id}-meta`,
    episode: `${this.id}-episode`,
    note: `${this.id}-note`,
    pill: `${this.id}-pill`,
    score: `${this.id}-score`,
  };

  protected readonly watching = computed(() => this.entry().watchthroughStatus === 'IN_PROGRESS');
  /** Watching for a series being watched, Watchlist for an entry on the watchlist; none for Watched (or no status). */
  protected readonly pill = computed<PillStatus | null>(() => {
    if (this.watching()) return 'watching';
    return this.entry().status === 'WANT_TO_WATCH' ? 'watchlist' : null;
  });
  /** The entry takes part in the ranking: it shows its score or "Unranked". */
  protected readonly ranked = computed(() => isRankable(this.entry()));
  /** "Series · 2022". */
  protected readonly typeYear = computed(() => {
    const e = this.entry();
    return typeYearText(e.type, e.releaseDate?.slice(0, 4));
  });
  private readonly running = computed(() => (this.watching() ? (this.progress() ?? null) : null));
  /** "S2E5 of 10" for a series being watched (nothing before the first progress update). */
  protected readonly episode = computed(() => {
    const p = this.running();
    return p ? episodeText(p) : null;
  });
  /** A row's second line: "Series · 2022 · S2E5 of 10". */
  protected readonly rowMeta = computed(() => {
    const ep = this.episode();
    return ep ? `${this.typeYear()} · ${ep}` : this.typeYear();
  });
  /** Episodes watched of all episodes, for a series being watched with season data. */
  protected readonly fraction = computed(() => {
    const p = this.running();
    return p ? episodeFraction(p) : null;
  });

  /** What is read after the title: type and year (and in a row the episode), the episode of a card, pill, score. */
  protected readonly describedBy = computed(() => {
    const ids = [this.ids.meta];
    if (this.view() === 'card' && this.episode()) ids.push(this.ids.episode);
    if (this.view() === 'card' && this.note()) ids.push(this.ids.note);
    if (this.pill()) ids.push(this.ids.pill);
    if (this.ranked()) ids.push(this.ids.score);
    return ids.join(' ');
  });
  protected readonly actionsLabel = computed(() => `Actions for ${this.entry().title}`);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private pressTimer: ReturnType<typeof setTimeout> | undefined;
  private pressStart: { x: number; y: number } | null = null;
  /** A long-press opened the menu: the click it ends with must not open the entry. */
  private swallowClick = false;
  private lastRequest = 0;

  constructor() {
    // capture phase: before the router link's own click handler
    const onClick = (event: MouseEvent) => {
      if (!this.swallowClick) return;
      this.swallowClick = false;
      event.preventDefault();
      event.stopImmediatePropagation();
    };
    this.host.nativeElement.addEventListener('click', onClick, true);
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.pressTimer);
      this.host.nativeElement.removeEventListener('click', onClick, true);
    });
  }

  /** The ⋮ button: the menu opens below it. */
  protected openFromButton(event: MouseEvent): void {
    event.preventDefault();
    event.stopPropagation();
    const rect = (event.currentTarget as HTMLElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'button' });
  }

  /**
   * A right-click opens the menu at the pointer; a keyboard's `contextmenu` (no position) below the link. A touch
   * long-press can fire it before the press timer: the gesture is handled then, so the timer stops, and the click it
   * ends with doesn't open the entry either.
   */
  protected onContextMenu(event: MouseEvent): void {
    if (!this.menu()) return;
    event.preventDefault();
    if (this.pressStart) this.swallowClick = true;
    this.cancelPress();
    if (this.isRepeat()) return;
    if (event.clientX === 0 && event.clientY === 0) {
      this.requestBelowLink();
      return;
    }
    this.request({ x: event.clientX, y: event.clientY, source: 'row' });
  }

  /** The menu key or Shift+F10 on the focused link. */
  protected onKeydown(event: KeyboardEvent): void {
    if (!this.menu()) return;
    if (event.key === 'ContextMenu' || (event.key === 'F10' && event.shiftKey)) {
      event.preventDefault();
      this.requestBelowLink();
    }
  }

  protected onPointerDown(event: PointerEvent): void {
    // a new gesture: a long-press that ended without a click leaves nothing to swallow
    this.swallowClick = false;
    if (!this.menu() || event.pointerType !== 'touch') return;
    this.cancelPress();
    this.pressStart = { x: event.clientX, y: event.clientY };
    this.pressTimer = setTimeout(() => {
      const at = this.pressStart;
      this.pressStart = null;
      if (!at) return;
      this.swallowClick = true;
      if (this.isRepeat()) return;
      this.request({ x: at.x, y: at.y, source: 'row' });
    }, LONG_PRESS_MS);
  }

  protected onPointerMove(event: PointerEvent): void {
    const at = this.pressStart;
    if (at && Math.hypot(event.clientX - at.x, event.clientY - at.y) > LONG_PRESS_SLOP_PX) this.cancelPress();
  }

  protected cancelPress(): void {
    clearTimeout(this.pressTimer);
    this.pressStart = null;
  }

  private requestBelowLink(): void {
    const link = this.host.nativeElement.querySelector('.entry-row');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private isRepeat(): boolean {
    return Date.now() - this.lastRequest < REPEAT_MS;
  }

  private request(request: LibraryMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
