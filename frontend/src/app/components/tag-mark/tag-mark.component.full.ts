import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { TagListItem } from '../../models/tag.model';

/**
 * Full build only: a hidden tag's card is shaded and carries an eye-off mark with its "Hidden" text (only full
 * sessions get the `hidden` property). Drawn inside the card's link, so the shade covers the whole card behind the text.
 */
@Component({
  selector: 'app-tag-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tag-mark.component.full.html',
  styleUrl: './tag-mark.component.full.scss',
})
export class TagMarkComponent {
  /** The tag's row. */
  readonly item = input<TagListItem | null>(null);

  protected readonly hidden = computed(() => (this.item()?.tag as { hidden?: unknown } | undefined)?.hidden === true);
}
