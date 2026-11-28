import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { Collection } from '../../models/collection.model';
import { membersText, trailState } from '../../utils/collection-graph';
import { CollectionCoverComponent } from '../collection-cover/collection-cover.component';
import { CollectionMarkComponent } from '../collection-mark/collection-mark.component';

/**
 * The card asks for its menu: where to open it (viewport coordinates: the pointer, or below the link or the ⋮ button)
 * and from what, so the page can put the focus back there.
 */
export interface CollectionMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button, or the card itself (right-click, the menu key, Shift+F10). */
  source: 'button' | 'row';
}

/** Within this many milliseconds a keyboard's `contextmenu` after the menu key's request is the same gesture. */
const REPEAT_MS = 600;

let nextId = 0;

/**
 * One collection as a card (docs/plan.md → Feature 20 "Collections page"): the collage, the name with the mark, an
 * optional line of its parents ("in Marvel, Favourites") and "8 members", all one link to the collection's page named
 * by name, mark and member count. `trail` is the breadcrumb trail the link carries in its navigation state (the page
 * passes its trail plus itself for a child card; none for a card elsewhere). A ⋮ button sits above the link; it, a
 * right-click, the menu key or Shift+F10 ask for the page's menu. Inputs and outputs only.
 */
@Component({
  selector: 'app-collection-card',
  imports: [RouterLink, MatIconModule, CollectionCoverComponent, CollectionMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-card.component.html',
  styleUrl: './collection-card.component.scss',
  host: { '[class.row]': "view() === 'row'" },
})
export class CollectionCardComponent {
  readonly collection = input.required<Collection>();
  /** A card (the default) or a row of a list (the collection page's list view, step 28.17). */
  readonly view = input<'card' | 'row'>('card');
  /** The line under the name ("in Marvel, Favourites", "Top level"); none leaves it out. */
  readonly parentsLine = input<string | null>(null);
  /** The collections the user came through to this card, oldest first: the link's navigation state (none when empty). */
  readonly trail = input<readonly string[]>([]);
  /** Whether the card has a menu (a ⋮ button, right-click, the menu key). */
  readonly menu = input(true);
  /** The page's menu is open for this collection (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /** The card asks for its menu. */
  readonly menuRequested = output<CollectionMenuRequest>();

  protected readonly linkState = computed(() => trailState(this.trail()));
  protected readonly countText = computed(() => membersText(this.collection()));
  protected readonly actionsLabel = computed(() => `Actions for ${this.collection().name}`);

  private readonly id = `collection-card-${nextId++}`;
  protected readonly ids = { mark: `${this.id}-mark`, name: `${this.id}-name`, count: `${this.id}-count` };

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private lastRequest = 0;

  /** The ⋮ button: the menu opens below it. */
  protected openFromButton(event: MouseEvent): void {
    event.preventDefault();
    event.stopPropagation();
    const rect = (event.currentTarget as HTMLElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'button' });
  }

  /** A right-click opens the menu at the pointer; without a position (a keyboard's) below the link. */
  protected onContextMenu(event: MouseEvent): void {
    if (!this.menu()) return;
    event.preventDefault();
    if (event.clientX === 0 && event.clientY === 0) {
      // the menu key already asked for the menu (keydown comes first): this is the same gesture
      if (!this.recentlyAsked()) this.requestBelowLink();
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

  private recentlyAsked(): boolean {
    return Date.now() - this.lastRequest < REPEAT_MS;
  }

  private requestBelowLink(): void {
    const link = this.host.nativeElement.querySelector('.collection-link');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private request(request: CollectionMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
