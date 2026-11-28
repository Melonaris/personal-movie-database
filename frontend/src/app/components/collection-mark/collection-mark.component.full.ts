import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Collection } from '../../models/collection.model';

/**
 * Full build only: a hidden collection carries an eye-off mark with its "Hidden" text (only full sessions get the
 * `hidden` property). Drawn beside the name, inside the card's link.
 */
@Component({
  selector: 'app-collection-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-mark.component.full.html',
  styleUrl: './collection-mark.component.full.scss',
})
export class CollectionMarkComponent {
  /** The collection. */
  readonly collection = input<Collection | null>(null);

  protected readonly hidden = computed(() => (this.collection() as { hidden?: unknown } | null)?.hidden === true);
}
