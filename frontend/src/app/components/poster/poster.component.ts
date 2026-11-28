import { ChangeDetectionStrategy, Component, computed, effect, input, signal } from '@angular/core';
import { posterInitials, posterTone } from '../../utils/poster-placeholder';
import { posterUrl } from '../../utils/tmdb-values';

/**
 * Where a poster is shown, which sets its box (plan.md → Feature 9): `row` 46 × 68 (library list), `card` the card's
 * width × 170 (library cards), `thumb` 32 × 48 (duplicate notes), `result` the card's width at 2 : 3 (TMDB results),
 * `preview` 120 × 180 (the add flow's Preview card), `page` 200 × 300 (the entry page), `fill` the whole box of its parent (a collection's collage).
 */
export type PosterSize = 'thumb' | 'row' | 'card' | 'result' | 'preview' | 'page' | 'fill';

/** The TMDB image width loaded per size: about twice the box's width, for sharp images on high-density screens. */
const IMAGE_WIDTH: Record<PosterSize, string> = {
  thumb: 'w92',
  row: 'w92',
  card: 'w342',
  result: 'w342',
  preview: 'w342',
  page: 'w342',
  fill: 'w342',
};

/**
 * An entry's poster: the TMDB image, or (without a poster path, or when the image fails to load) the placeholder with
 * the title's initials on its colour pair. Decorative either way (`alt=""`; the title is always next to it).
 * Inputs only.
 */
@Component({
  selector: 'app-poster',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './poster.component.html',
  styleUrl: './poster.component.scss',
  host: { '[attr.data-size]': 'size()' },
})
export class PosterComponent {
  /** TMDB's poster path (`/abc.jpg`), or nothing. */
  readonly path = input<string | null | undefined>();
  /** The entry's title, for the placeholder. */
  readonly title = input<string | null | undefined>('');
  readonly size = input<PosterSize>('row');

  /** The image failed to load (reset when the path changes). */
  private readonly failed = signal(false);

  protected readonly src = computed(() => (this.failed() ? null : posterUrl(this.path(), IMAGE_WIDTH[this.size()])));
  protected readonly initials = computed(() => posterInitials(this.title()));
  protected readonly tone = computed(() => posterTone(this.title()));

  constructor() {
    effect(() => {
      this.path();
      this.failed.set(false);
    });
  }

  protected onError(): void {
    this.failed.set(true);
  }
}
