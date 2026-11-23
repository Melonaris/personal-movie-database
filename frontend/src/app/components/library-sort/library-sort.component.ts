import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { FieldDef } from '../../models/field.model';
import { SortDir } from '../../models/search.model';
import { SORT_PRESETS, fieldSortKey, fieldSortOf } from '../../utils/library-query';
import { SegmentedOption, SegmentedControlComponent } from '../segmented-control/segmented-control.component';
import { fieldLabel } from '../../utils/search-query';

/**
 * The library's sort (plan.md → Feature 8): one select with the presets and every sortable field, and an Ascending /
 * Descending toggle for a field sort. Inputs and outputs only (review R70): the page puts the key into the URL.
 */
@Component({
  selector: 'app-library-sort',
  imports: [MatFormFieldModule, MatSelectModule, SegmentedControlComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './library-sort.component.html',
  styleUrl: './library-sort.component.scss',
})
export class LibrarySortComponent {
  /** The sort key in effect: a preset key or `<field>.asc|desc` (`utils/library-query`). */
  readonly sortKey = input.required<string>();
  /** The fields the session can sort by (from /api/fields). */
  readonly fields = input<FieldDef[]>([]);
  /** The sort key the user picked. */
  readonly changed = output<string>();

  protected readonly presets = SORT_PRESETS;
  protected readonly dirOptions: SegmentedOption<SortDir>[] = [
    { value: 'ASC', label: 'Ascending' },
    { value: 'DESC', label: 'Descending' },
  ];
  /** The fields the select offers next to the presets. */
  protected readonly sortFields = computed(() => this.fields().map((f) => ({ key: f.key, label: fieldLabel(f) })));
  protected readonly fieldSort = computed(() => fieldSortOf(this.sortKey()));
  /** The select's value: a preset key, or `field:<key>` for a field sort. */
  protected readonly sortChoice = computed(() => {
    const field = this.fieldSort();
    return field ? `field:${field.field}` : this.sortKey();
  });

  /** The select: a preset, or a field (ascending until the direction is changed; another field keeps the direction). */
  setSortChoice(choice: string): void {
    if (choice.startsWith('field:')) {
      const field = choice.slice('field:'.length);
      this.changed.emit(fieldSortKey(field, this.fieldSort()?.dir ?? 'ASC'));
    } else {
      this.changed.emit(choice);
    }
  }

  setSortDir(dir: SortDir): void {
    const field = this.fieldSort();
    if (field) this.changed.emit(fieldSortKey(field.field, dir));
  }
}
