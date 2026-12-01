import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { FieldDef } from '../../models/field.model';
import { FilterCondition } from '../../models/search.model';
import { isEntryOption } from '../../utils/entry-options';
import { ParamSource } from '../../utils/library-query';

/** The URL parameter of the Only hidden filter, and its value while on. */
const PARAM = 'hidden';
const ON = '1';

/**
 * Full build only: the "Only hidden" filter of the library list, a toggle button (the `.pmdb-chip` with
 * `aria-pressed`, like the Actors and Genres pages' Only hidden), its state is the URL parameter `hidden=1` (back / forward, reload and links restore it), which the page turns into
 * the search condition `hidden EQ true` ({@link listOptionConditions}).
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
  /** The options' own URL parameters in effect ({@link listOptionParams}). */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();

  protected readonly canHide = computed(() => this.fields().some(isEntryOption));
  protected readonly onlyHidden = computed(() => this.params()[PARAM] === ON);

  protected toggle(): void {
    this.changed.emit({ [PARAM]: this.onlyHidden() ? null : ON });
  }
}

/** The options' URL parameters in a URL: `hidden=1` while Only hidden is on. */
export function listOptionParams(url: ParamSource): Record<string, string> {
  return url.get(PARAM) === ON ? { [PARAM]: ON } : {};
}

/** The extra search conditions for the options' URL parameters: `hidden EQ true` while Only hidden is on. */
export function listOptionConditions(params: Readonly<Record<string, string>>): FilterCondition[] {
  return params[PARAM] === ON ? [{ field: 'hidden', cmp: 'EQ', value: true }] : [];
}
