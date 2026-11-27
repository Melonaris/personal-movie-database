import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  inject,
  input,
  output,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TagListItem } from '../../models/tag.model';
import { tagMenuOptions } from '../../utils/tag-options';
import { tagEntriesText, tagLibraryParams } from '../../utils/tags-query';
import { TagMarkComponent } from '../tag-mark/tag-mark.component';

/**
 * The card asks for its menu: where to open it (viewport coordinates: the pointer, or below the link or the ⋮ button)
 * and from what, so the page can put the focus back there.
 */
export interface TagMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button, or the card itself (right-click, the menu key, Shift+F10). */
  source: 'button' | 'row';
}

/** Within this many milliseconds a keyboard's `contextmenu` after the menu key's request is the same gesture. */
const REPEAT_MS = 600;

let nextId = 0;

/**
 * One tag of the Tags page as a card (docs/drafts/tags-page.md): a link to the library filtered by the tag
 * (the same link as the entry page's tag chips) that covers the card, the name on one line, the entry count under it,
 * and the full build's mark. The menu exists only where the tag has menu items (`utils/tag-options`: the full
 * build): then a ⋮ button sits above the link and a right-click, the menu key or Shift+F10 asks for it; otherwise the
 * browser's own menu stays. Inputs and outputs only.
 */
@Component({
  selector: 'app-tag-card',
  imports: [RouterLink, MatIconModule, TagMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tag-card.component.html',
  styleUrl: './tag-card.component.scss',
})
export class TagCardComponent {
  readonly item = input.required<TagListItem>();
  /** The page's menu is open for this tag (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /** The card asks for its menu. */
  readonly menuRequested = output<TagMenuRequest>();

  /** Whether the tag has menu items (the full build only). */
  protected readonly canMenu = computed(() => tagMenuOptions(this.item()).length > 0);
  protected readonly libraryParams = computed(() => tagLibraryParams(this.item().tag.name));
  protected readonly countText = computed(() => tagEntriesText(this.item().entryCount));
  protected readonly actionsLabel = computed(() => `Actions for ${this.item().tag.name}`);

  private readonly id = `tag-card-${nextId++}`;
  protected readonly ids = { name: `${this.id}-name`, count: `${this.id}-count` };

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
    if (!this.canMenu()) return;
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
    if (!this.canMenu()) return;
    if (event.key === 'ContextMenu' || (event.key === 'F10' && event.shiftKey)) {
      event.preventDefault();
      this.requestBelowLink();
    }
  }

  private recentlyAsked(): boolean {
    return Date.now() - this.lastRequest < REPEAT_MS;
  }

  private requestBelowLink(): void {
    const link = this.host.nativeElement.querySelector('.tag-link');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private request(request: TagMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
