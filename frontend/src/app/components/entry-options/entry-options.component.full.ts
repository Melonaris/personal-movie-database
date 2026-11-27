import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { EntryMenuOption, isEntryOption } from '../../utils/entry-options';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';

/** What the full build reads and writes: only full-mode responses and requests have it. */
interface Hideable {
  hidden?: boolean;
}

/**
 * Full build only: the hide toggle (an `app-toggle-switch`, review R99). Rendered only when the session's field list
 * has the `hidden` field (only full sessions get it). It starts from the source's `hidden` (the entry being edited, or the full-mode TMDB preview, which
 * says `hidden` when TMDB flags the title adult or softcore) and starts over whenever the source changes.
 * With {@link menuItem} (step 26: the entry page's more menu, `entryMenuOptions`) it draws that checkbox item's box and
 * text instead; the hero's `mat-menu-item` around it saves the item's change.
 */
@Component({
  selector: 'app-entry-options',
  imports: [ToggleSwitchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-options.component.full.html',
  styleUrl: './entry-options.component.full.scss',
  host: { '[class.menu-item]': 'menuItem() !== null' },
})
export class EntryOptionsComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  /** What the options start from: the entry being edited or the TMDB preview; null for a new entry by hand. */
  readonly source = input<unknown>(null);
  /** A new entry: the options are always sent, not only when changed. */
  readonly creating = input(false);
  /** The user changed an option: the request properties to save. */
  readonly changed = output<EntryRequest>();
  /** Draw this item of the entry page's more menu (its box and text) instead of the toggle. */
  readonly menuItem = input<EntryMenuOption | null>(null);

  protected readonly canHide = computed(() => this.fields().some(isEntryOption));
  private readonly start = computed(() => (this.source() as Hideable | null)?.hidden === true);
  protected readonly hidden = linkedSignal({ source: this.source, computation: () => this.start() });

  protected toggle(hidden: boolean): void {
    this.hidden.set(hidden);
    this.changed.emit({ hidden } as EntryRequest);
  }

  /** Adds `hidden` to a create request, and to an update when the toggle changed. */
  addTo(request: EntryRequest): void {
    if (this.canHide() && (this.creating() || this.hidden() !== this.start())) {
      (request as Hideable).hidden = this.hidden();
    }
  }
}
