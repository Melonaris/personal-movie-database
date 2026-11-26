import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { PersonListItem } from '../../models/cast.model';
import { entriesText, latestText } from '../../utils/people-query';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { PersonMarkComponent } from '../person-mark/person-mark.component';

/** An actor of the Actors page as a row of the list or as a card of the grid. */
export type PersonItemView = 'row' | 'card';

/**
 * The item asks for its context menu: where to open it (viewport coordinates: the pointer, or below the ⋮ button or
 * the row) and from what, so the page can put the focus back there.
 */
export interface PersonMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button, or the row / card itself (right-click, long-press, the menu key, Shift+F10). */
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
 * One actor of the Actors page (step 22, plan.md → Feature 13 "Results"), a link to the person page: the picture
 * (lazy, no referrer, the stand-in when there is none or it fails to load: the rendering rules of
 * `components/person-picture`), the name (one line, the search's matches marked, the full name in a tooltip only when
 * it is cut, also on keyboard focus; the full build's mark after it), in a row the newest entry ("Latest: <title>
 * (<year>)") and the entry count, on a card the count as a badge (a card link is named by name, mark and count, like a
 * row); and the ⋮ button "Actions for <name>".
 *
 * The context menu itself is the page's: the item only asks for it (`menuRequested`) on a right-click, a touch
 * long-press (about 500 ms; the click that follows doesn't navigate), the ⋮ button, and the menu key or Shift+F10 on
 * the focused link. Inputs and outputs only.
 */
@Component({
  selector: 'app-person-item',
  imports: [RouterLink, MatIconModule, MatTooltipModule, ClippedTextComponent, PersonMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-item.component.html',
  styleUrl: './person-item.component.scss',
  host: { '[attr.data-view]': 'view()' },
})
export class PersonItemComponent {
  readonly item = input.required<PersonListItem>();
  readonly view = input<PersonItemView>('row');
  /** The search text, whose matches in the name are marked. */
  readonly highlight = input('');
  /** The page's context menu is open for this actor (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /** The item asks for its context menu. */
  readonly menuRequested = output<PersonMenuRequest>();

  /** Whether the name is cut (then the link carries the tooltip). */
  protected readonly cut = signal(false);
  /** The picture failed to load (starts over when the URL changes). */
  protected readonly broken = linkedSignal({ source: () => this.item().person.pictureUrl, computation: () => false });
  protected readonly picture = computed(() => (this.broken() ? null : (this.item().person.pictureUrl ?? null)));

  private readonly id = `person-item-${nextId++}`;
  protected readonly ids = {
    name: `${this.id}-name`,
    latest: `${this.id}-latest`,
    count: `${this.id}-count`,
    unknown: `${this.id}-unknown`,
  };
  /** The picture was left empty on purpose (step 25): the row says so; the menu can clear it. */
  protected readonly unknown = computed(() => !this.item().person.pictureUrl && this.item().person.pictureUnknown === true);

  protected readonly countText = computed(() => entriesText(this.item().entryCount));
  /** The unit after the number ("entries", "entry"): the number itself is amber. */
  protected readonly countUnit = computed(() => (this.item().entryCount === 1 ? 'entry' : 'entries'));
  protected readonly latest = computed(() => {
    const latest = this.item().latest;
    return latest ? latestText(latest) : null;
  });
  /** A row's link reads the name, then the newest entry, the left-empty mark and the count. */
  protected readonly describedBy = computed(() =>
    [this.latest() ? this.ids.latest : null, this.unknown() ? this.ids.unknown : null, this.ids.count]
      .filter((id) => id !== null)
      .join(' '),
  );
  /** A card's link reads the name, the left-empty mark and the count. */
  protected readonly cardLabelledBy = computed(() =>
    [this.ids.name, this.unknown() ? this.ids.unknown : null, this.ids.count].filter((id) => id !== null).join(' '),
  );
  protected readonly actionsLabel = computed(() => `Actions for ${this.item().person.name}`);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private pressTimer: ReturnType<typeof setTimeout> | undefined;
  private pressStart: { x: number; y: number } | null = null;
  /** A long-press opened the menu: the click it ends with must not open the person page. */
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

  protected failed(): void {
    this.broken.set(true);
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
   * ends with doesn't navigate either.
   */
  protected onContextMenu(event: MouseEvent): void {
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
    if (event.key === 'ContextMenu' || (event.key === 'F10' && event.shiftKey)) {
      event.preventDefault();
      this.requestBelowLink();
    }
  }

  protected onPointerDown(event: PointerEvent): void {
    // a new gesture: a long-press that ended without a click leaves nothing to swallow
    this.swallowClick = false;
    if (event.pointerType !== 'touch') return;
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
    const link = this.host.nativeElement.querySelector('.person-link');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private isRepeat(): boolean {
    return Date.now() - this.lastRequest < REPEAT_MS;
  }

  private request(request: PersonMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
