import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

/** The URL parameter of the Only hidden option, and its value while on. */
const ONLY_HIDDEN = 'hidden';
const ON = '1';

/**
 * Full build only: the Only hidden chip beside the sort on the Collections page. While on, the URL has `hidden=1` and
 * the page lists only the hidden collections, flat (`utils/collection-list-options.full.ts`).
 */
@Component({
  selector: 'app-collection-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-list-options.component.full.html',
  styleUrl: './collection-list-options.component.full.scss',
})
export class CollectionListOptionsComponent {
  /** The options' own URL parameters in effect. */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();

  protected readonly on = computed(() => this.params()[ONLY_HIDDEN] === ON);

  protected toggle(): void {
    this.changed.emit({ [ONLY_HIDDEN]: this.on() ? null : ON });
  }
}

/** Whether the options draw anything (the Only hidden chip, always): then the page's Sort sits in the options' row. */
export const LIST_OPTIONS_OFFERED = true;
