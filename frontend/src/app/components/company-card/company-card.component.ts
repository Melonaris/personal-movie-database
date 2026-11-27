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
import { CompanyKind, CompanyListItem } from '../../models/company.model';
import { companyMenuOptions } from '../../utils/company-options';
import { companyEntriesText, companyLibraryParams } from '../../utils/companies-query';
import { CompanyMarkComponent } from '../company-mark/company-mark.component';

/**
 * The card asks for its menu: where to open it (viewport coordinates: the pointer, or below the link or the ⋮ button)
 * and from what, so the page can put the focus back there.
 */
export interface CompanyMenuRequest {
  x: number;
  y: number;
  /** The ⋮ button, or the card itself (right-click, the menu key, Shift+F10). */
  source: 'button' | 'row';
}

/** Within this many milliseconds a keyboard's `contextmenu` after the menu key's request is the same gesture. */
const REPEAT_MS = 600;

let nextId = 0;

/**
 * One studio or network of the Studios & Networks page as a card (the Genres page's card): a link to the library
 * filtered by it (the same link as the entry page's studio and network names) that covers the card, the name on one line, the entry count under it,
 * and the full build's mark. The menu exists only where the studio or network has menu items (`utils/company-options`: the full
 * build): then a ⋮ button sits above the link and a right-click, the menu key or Shift+F10 asks for it; otherwise the
 * browser's own menu stays. Inputs and outputs only.
 */
@Component({
  selector: 'app-company-card',
  imports: [RouterLink, MatIconModule, CompanyMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './company-card.component.html',
  styleUrl: './company-card.component.scss',
})
export class CompanyCardComponent {
  readonly item = input.required<CompanyListItem>();
  /** Which list the card belongs to: the link filters the library by this field. */
  readonly kind = input.required<CompanyKind>();
  /** The page's menu is open for this studio or network (the ⋮ button's `aria-expanded`). */
  readonly menuOpen = input(false);
  /** The card asks for its menu. */
  readonly menuRequested = output<CompanyMenuRequest>();

  /** Whether it has menu items (the full build only). */
  protected readonly canMenu = computed(() => companyMenuOptions(this.item(), this.kind()).length > 0);
  protected readonly libraryParams = computed(() => companyLibraryParams(this.kind(), this.item().label.name));
  protected readonly countText = computed(() => companyEntriesText(this.item().entryCount));
  protected readonly actionsLabel = computed(() => `Actions for ${this.item().label.name}`);

  private readonly id = `company-card-${nextId++}`;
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
    const link = this.host.nativeElement.querySelector('.company-link');
    const rect = (link ?? this.host.nativeElement).getBoundingClientRect();
    this.request({ x: rect.left, y: rect.bottom, source: 'row' });
  }

  private request(request: CompanyMenuRequest): void {
    this.lastRequest = Date.now();
    this.menuRequested.emit(request);
  }
}
