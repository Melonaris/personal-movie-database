import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { GenreListItem } from '../../models/genre.model';

/**
 * Full build only: a hidden genre's card is shaded and carries an eye-off mark with its "Hidden" text (only full
 * sessions get the `hidden` property). Drawn inside the card's link, so the shade covers the whole card behind the text.
 */
@Component({
  selector: 'app-genre-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './genre-mark.component.full.html',
  styleUrl: './genre-mark.component.full.scss',
})
export class GenreMarkComponent {
  /** The genre's row. */
  readonly item = input<GenreListItem | null>(null);

  protected readonly hidden = computed(() => (this.item()?.genre as { hidden?: unknown } | undefined)?.hidden === true);
}
