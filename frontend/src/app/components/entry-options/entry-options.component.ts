import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';

/**
 * Extra options of an entry, shown with the entry form, the TMDB preview and the detail page. The normal build has
 * none; the full build replaces this stand-in by `entry-options.component.full.ts` (docs/architecture.md → "Normal and
 * full build").
 *
 * A form calls {@link addTo} when it builds its request; the detail page saves what {@link changed} emits.
 */
@Component({
  selector: 'app-entry-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-options.component.html',
  styleUrl: './entry-options.component.scss',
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

  /** Adds the options' part to a create or update request. */
  addTo(_request: EntryRequest): void {}
}
