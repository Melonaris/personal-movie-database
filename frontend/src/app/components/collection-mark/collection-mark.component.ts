import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Collection } from '../../models/collection.model';

/**
 * A collection's mark beside its name on a card, the header and the lists. The normal build draws none; the full build
 * replaces this stand-in by `collection-mark.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-collection-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-mark.component.html',
  styleUrl: './collection-mark.component.scss',
})
export class CollectionMarkComponent {
  /** The collection. */
  readonly collection = input<Collection | null>(null);
}
