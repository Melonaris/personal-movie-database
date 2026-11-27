import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { EntryType, FieldDef } from '../../models/field.model';
import {
  FIELD_SORTS,
  RECENT_SORTS,
  defaultSortDir,
  fieldSortKey,
  fieldSortOf,
  sortOffered,
} from '../../utils/library-query';

/**
 * The library's sort (plan.md → Feature 8): one select, "Recently added / changed / started" first and then the
 * sortable fields, joined to one icon button that flips the direction (an arrow down for descending, up for ascending,
 * turned around by a rotation). Inputs and outputs only (review R70): the page puts the key into the URL.
 */
@Component({
  selector: 'app-library-sort',
  imports: [MatFormFieldModule, MatSelectModule, MatIconModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './library-sort.component.html',
  styleUrl: './library-sort.component.scss',
})
export class LibrarySortComponent {
  /** The sort key in effect: `<field>.asc|desc` (`utils/library-query`). */
  readonly sortKey = input.required<string>();
  /** The fields the session can sort by (from /api/fields): the Hidden field is only there for a full session. */
  readonly fields = input<FieldDef[]>([]);
  /** The type the library shows (null = All): Recently started, Type and Runtime only make sense for some. */
  readonly type = input<EntryType | null>(null);
  /** The sort key the user picked. */
  readonly changed = output<string>();

  /** The "Recently ..." options for the type shown. */
  protected readonly recent = computed(() => RECENT_SORTS.filter((o) => sortOffered(o.field, this.type())));
  /** The "Field" options: the ones the session can sort by (the sort-only `score` always) that fit the type shown. */
  protected readonly fieldOptions = computed(() => {
    const keys = new Set(this.fields().map((f) => f.key));
    return FIELD_SORTS.filter((o) => (o.field === 'score' || keys.has(o.field)) && sortOffered(o.field, this.type()));
  });

  protected readonly fieldSort = computed(() => fieldSortOf(this.sortKey()));
  /** The select's value: the field being sorted by. */
  protected readonly sortChoice = computed(() => this.fieldSort()?.field ?? null);
  protected readonly dir = computed(() => this.fieldSort()?.dir ?? 'ASC');
  /** What a click on the direction button does, as the tooltip and the label say it. */
  protected readonly flipText = computed(() => (this.dir() === 'ASC' ? 'Switch to descending' : 'Switch to ascending'));
  protected readonly dirLabel = computed(
    () => `Sort direction: ${this.dir() === 'ASC' ? 'ascending' : 'descending'}. ${this.flipText()}`,
  );

  /**
   * The select: a field starts in its own natural direction (`defaultSortDir`: newest, latest and best first, the
   * others A to Z), not in the direction of the field before it.
   */
  setSortField(field: string): void {
    this.changed.emit(fieldSortKey(field, defaultSortDir(field)));
  }

  /** The direction button: the same field the other way round. */
  flipDir(): void {
    const sort = this.fieldSort();
    if (sort) this.changed.emit(fieldSortKey(sort.field, sort.dir === 'ASC' ? 'DESC' : 'ASC'));
  }
}
