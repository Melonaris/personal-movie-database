import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { FieldDef } from '../../models/field.model';
import { FilterCondition } from '../../models/search.model';
import { ParamSource } from '../../utils/library-query';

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
  /** The options' own URL parameters in effect ({@link listOptionParams}). */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();
}

/** The options' URL parameters in a URL (none in this build: any such parameter is ignored). */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The extra search conditions (combined with AND) for the options' URL parameters (none in this build). */
export function listOptionConditions(_params: Readonly<Record<string, string>>): FilterCondition[] {
  return [];
}
