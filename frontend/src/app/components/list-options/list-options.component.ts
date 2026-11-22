import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { FieldDef } from '../../models/field.model';
import { FilterCondition } from '../../models/search.model';

/**
 * Extra filters of the library list. The normal build has none; the full build replaces this stand-in by
 * `list-options.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list-options.component.html',
  styleUrl: './list-options.component.scss',
})
export class ListOptionsComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  /** The extra search conditions (all combined with AND) after the user changed a filter. */
  readonly changed = output<FilterCondition[]>();
}
