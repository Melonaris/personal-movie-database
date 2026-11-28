import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { CoverEntry } from '../../models/collection.model';
import { PosterComponent } from '../poster/poster.component';

/** At most this many entries make the collage. */
export const COVER_POSTERS = 4;

/**
 * A collection's automatic collage (docs/plan.md → Feature 20 "Counts and cover"): the first entries within it, one
 * tile each (one fills the box, two or three split it into columns, four make a 2 × 2 grid). A tile is its entry's
 * poster or, without one (or when it fails to load), **that entry's** placeholder (step 28.17); a collection without
 * entries shows the placeholder from its own name. Decorative (`aria-hidden`: the name is always next to it). It fills
 * its host, which is 2 : 3 and the width of its parent unless the page sets another size. Inputs only.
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
  /** The entries of the cover (the first four are used). */
  readonly cover = input<readonly CoverEntry[] | null | undefined>([]);
  /** The collection's name, for the placeholder without any entry. */
  readonly name = input('');

  /** The tiles: the entries, or one placeholder tile from the name without any. */
  protected readonly tiles = computed<{ title: string; path: string | null }[]>(() => {
    const entries = (this.cover() ?? []).slice(0, COVER_POSTERS);
    return entries.length > 0
      ? entries.map((e) => ({ title: e.title, path: e.posterPath ?? null }))
      : [{ title: this.name(), path: null }];
  });
}
