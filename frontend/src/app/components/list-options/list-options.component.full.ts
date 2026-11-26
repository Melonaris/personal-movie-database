import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { FieldDef } from '../../models/field.model';
import { FilterCondition } from '../../models/search.model';
import { isEntryOption } from '../../utils/entry-options';

/**
 * Full build only: the "Only hidden" filter of the library list, a toggle button (the `.pmdb-chip` with
 * `aria-pressed`, like the Actors and Genres pages' Only hidden), emitted as the search condition `hidden EQ true`.
 * Rendered only when the session's field list has the `hidden` field (only full sessions get it).
 */
@Component({
  selector: 'app-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list-options.component.full.html',
  styleUrl: './list-options.component.full.scss',
})
export class ListOptionsComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  /** The extra search conditions (all combined with AND) after the user changed a filter. */
  readonly changed = output<FilterCondition[]>();

  protected readonly canHide = computed(() => this.fields().some(isEntryOption));
  protected readonly onlyHidden = signal(false);

  protected toggle(): void {
    const onlyHidden = !this.onlyHidden();
    this.onlyHidden.set(onlyHidden);
    this.changed.emit(onlyHidden ? [{ field: 'hidden', cmp: 'EQ', value: true }] : []);
  }
}
