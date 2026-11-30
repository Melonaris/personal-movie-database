import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { SimilarMedia } from '../../models/tmdb.model';
import { typeYearText } from '../../utils/field-format';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { PosterComponent } from '../poster/poster.component';

/** How many skeleton cards stand in for the list while it loads. */
export const SIMILAR_SKELETONS = 8;

/** A card's accessible name: the title and the year ("The Heat, 2013"), or the title alone. */
export function similarLabel(item: SimilarMedia): string {
  return item.year ? `${item.title}, ${item.year}` : item.title;
}

/**
 * The entry page's Similar tab (step 33, plan.md → Feature 24): TMDB's recommendations as a grid of cards with the
 * library card view's size and grid (`library-item`'s card, the library's `.cards`): the poster, the title on one
 * line and "Movie · 2014". No pill, no buttons on a card: the whole card is one button, named by its title and year,
 * and a click emits `picked` (the page opens the overlay). While `loading`, poster-shaped skeleton cards stand in.
 */
@Component({
  selector: 'app-similar-media',
  imports: [ClippedTextComponent, PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './similar-media.component.html',
  styleUrl: './similar-media.component.scss',
})
export class SimilarMediaComponent {
  readonly items = input<readonly SimilarMedia[]>([]);
  readonly loading = input(false);
  readonly picked = output<SimilarMedia>();

  protected readonly skeletons = Array.from({ length: SIMILAR_SKELETONS }, (_, i) => i);

  protected label(item: SimilarMedia): string {
    return similarLabel(item);
  }

  protected meta(item: SimilarMedia): string {
    return typeYearText(item.type, item.year);
  }
}
