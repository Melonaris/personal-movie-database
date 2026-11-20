import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';

/**
 * Full build only. The full-mode marker on hidden entries, tags and genres (an eye-off icon). Renders nothing unless
 * the item has `hidden: true`, which only full-mode responses can contain.
 */
@Component({
  selector: 'app-item-badge',
  imports: [MatIconModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './item-badge.component.full.html',
  styleUrl: './item-badge.component.full.scss',
})
export class ItemBadgeComponent {
  /** The entry, tag or genre the badge belongs to. */
  readonly item = input<unknown>(null);
  protected readonly show = computed(() => (this.item() as { hidden?: boolean } | null | undefined)?.hidden === true);
}
