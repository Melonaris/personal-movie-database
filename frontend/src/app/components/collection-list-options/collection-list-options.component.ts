import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * The list options of the Collections page, beside the sort (the normal build draws none; the full build replaces this
 * stand-in by `collection-list-options.component.full.ts`, docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-collection-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-list-options.component.html',
  styleUrl: './collection-list-options.component.scss',
})
export class CollectionListOptionsComponent {
  /** The options' own URL parameters in effect. */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();
}

/** Whether the options draw anything (not in this build): then the page's Sort sits beside the search. */
export const LIST_OPTIONS_OFFERED = false;
