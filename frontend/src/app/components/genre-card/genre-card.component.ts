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
import { GenreListItem } from '../../models/genre.model';
import { genreMenuOptions } from '../../utils/genre-options';
import { genreEntriesText, genreLibraryParams } from '../../utils/genres-query';
import { GenreMarkComponent } from '../genre-mark/genre-mark.component';

/**
 * The card asks for its menu: where to open it (viewport coordinates: the pointer, or below the link or the ⋮ button)
 * and from what, so the page can put the focus back there.
 */
export interface GenreMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button, or the card itself (right-click, the menu key, Shift+F10). */
  source: 'button' | 'row';
}

/** Within this many milliseconds a keyboard's `contextmenu` after the menu key's request is the same gesture. */
const REPEAT_MS = 600;

let nextId = 0;

/**
 * One genre of the Genres page as a card (docs/drafts/genres-page.md): a link to the library filtered by the genre
 * (the same link as the entry page's genre chips) that covers the card, the name on one line, the entry count under it,
 * and the full build's mark. The menu exists only where the genre has menu items (`utils/genre-options`: the full
 * build): then a ⋮ button sits above the link and a right-click, the menu key or Shift+F10 asks for it; otherwise the
 * browser's own menu stays. Inputs and outputs only.
 */
@Component({
  selector: 'app-genre-card',
  imports: [RouterLink, MatIconModule, GenreMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './genre-card.component.html',
  styleUrl: './genre-card.component.scss',
})
export class GenreCardComponent {
  readonly item = input.required<GenreListItem>();
  /** The page's menu is open for this genre (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /** The card asks for its menu. */
  readonly menuRequested = output<GenreMenuRequest>();

  /** Whether the genre has menu items (the full build only). */
  protected readonly canMenu = computed(() => genreMenuOptions(this.item()).length > 0);
  protected readonly libraryParams = computed(() => genreLibraryParams(this.item().genre.name));
  protected readonly countText = computed(() => genreEntriesText(this.item().entryCount));
  protected readonly actionsLabel = computed(() => `Actions for ${this.item().genre.name}`);

  private readonly id = `genre-card-${nextId++}`;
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
    const link = this.host.nativeElement.querySelector('.genre-link');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private request(request: GenreMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
