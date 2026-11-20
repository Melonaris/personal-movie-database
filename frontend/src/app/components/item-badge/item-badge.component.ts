import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * A small badge after an entry's, tag's or genre's name. The normal build has nothing to show; the full build replaces
 * this stand-in by `item-badge.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-item-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './item-badge.component.html',
  styleUrl: './item-badge.component.scss',
})
export class ItemBadgeComponent {
  /** The entry, tag or genre the badge belongs to. */
  readonly item = input<unknown>(null);
}
