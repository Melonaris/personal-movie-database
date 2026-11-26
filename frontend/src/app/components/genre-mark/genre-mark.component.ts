import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { GenreListItem } from '../../models/genre.model';

/**
 * A genre's mark on its card of the Genres page. The normal build draws none; the full build replaces this stand-in
 * by `genre-mark.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-genre-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './genre-mark.component.html',
  styleUrl: './genre-mark.component.scss',
})
export class GenreMarkComponent {
  /** The genre's row. */
  readonly item = input<GenreListItem | null>(null);
}
