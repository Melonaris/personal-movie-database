import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * Extra options of the create form (`collection-form`). The normal build has none; the full build replaces this
 * stand-in by `collection-form-options.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-collection-form-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-form-options.component.html',
  styleUrl: './collection-form-options.component.scss',
})
export class CollectionFormOptionsComponent {
  /** The parent collection a new sub-collection is created in (it presets the options), or null. */
  readonly preset = input<unknown>(null);
  /** The options can't be changed (a sub-collection takes them from its parent). */
  readonly locked = input(false);
  /** The user changed an option: the request properties to send with the create. */
  readonly changed = output<Record<string, unknown>>();
}
