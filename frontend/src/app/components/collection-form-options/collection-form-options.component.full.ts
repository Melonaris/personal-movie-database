import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { createProperties } from '../../utils/collection-flag';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';

/**
 * Full build only: the create form's Hidden switch (a collection's flag is chosen at creation and never changed, so
 * the edit form has none). It starts from the parent a new sub-collection is created in, which also locks it: hidden
 * and normal collections are never linked (docs/plan.md → Feature 20, decision 4). It emits the request properties
 * to send with the create (`hidden: true`, or none).
 */
@Component({
  selector: 'app-collection-form-options',
  imports: [ToggleSwitchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-form-options.component.full.html',
  styleUrl: './collection-form-options.component.full.scss',
})
export class CollectionFormOptionsComponent {
  /** The parent collection a new sub-collection is created in (it presets the options), or null. */
  readonly preset = input<unknown>(null);
  /** The options can't be changed (a sub-collection takes them from its parent). */
  readonly locked = input(false);
  /** The user changed an option: the request properties to send with the create. */
  readonly changed = output<Record<string, unknown>>();

  private readonly start = computed(() => createProperties({ kind: 'collection', item: this.preset() })['hidden'] === true);
  protected readonly hidden = linkedSignal({ source: this.preset, computation: () => this.start() });

  protected toggle(hidden: boolean): void {
    if (this.locked()) return;
    this.hidden.set(hidden);
    this.changed.emit(hidden ? { hidden: true } : {});
  }
}
