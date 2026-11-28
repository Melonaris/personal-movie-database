import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { PosterComponent } from '../poster/poster.component';

/** At most this many posters make the collage. */
export const COVER_POSTERS = 4;

/**
 * A collection's automatic poster collage (docs/plan.md → Feature 20 "Counts and cover"): one poster fills the box,
 * two or three split it into columns, four make a 2 × 2 grid; none shows the placeholder from the name. Decorative
 * (`aria-hidden`: the name is always next to it). It fills its host, which is 2 : 3 and the width of its parent unless
 * the page sets another size. Inputs only.
 */
@Component({
  selector: 'app-collection-cover',
  imports: [PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-cover.component.html',
  styleUrl: './collection-cover.component.scss',
  host: { 'aria-hidden': 'true', '[attr.data-count]': 'tiles().length' },
})
export class CollectionCoverComponent {
  /** TMDB poster paths of the live entries within the collection (the first four are used). */
  readonly posterPaths = input<readonly string[] | null | undefined>([]);
  /** The collection's name, for the placeholder. */
  readonly name = input('');

  /** The tiles: the poster paths, or one placeholder tile without any. */
  protected readonly tiles = computed<(string | null)[]>(() => {
    const paths = (this.posterPaths() ?? []).slice(0, COVER_POSTERS);
    return paths.length > 0 ? paths : [null];
  });
}
