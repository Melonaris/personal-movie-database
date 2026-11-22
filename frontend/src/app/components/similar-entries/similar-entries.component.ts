import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { SimilarEntry } from '../../models/tmdb.model';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PosterComponent } from '../poster/poster.component';

/**
 * A duplicate note of the add flow (`role="status"`): each possible duplicate with its small poster, title, type and
 * year, and "Open it" to the existing entry. A warning, never a block: on the Title step the page's own button reads
 * "This is a new entry". `strong` is the TMDB-id warning (an entry with the same TMDB id exists), which until step
 * 18.9 carries its own "Add it anyway" and "Back". Inputs and outputs only.
 */
@Component({
  selector: 'app-similar-entries',
  imports: [RouterLink, MatButtonModule, ItemBadgeComponent, PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './similar-entries.component.html',
  styleUrl: './similar-entries.component.scss',
})
export class SimilarEntriesComponent {
  readonly matches = input<SimilarEntry[]>([]);
  readonly strong = input(false);
  /** The strong warning's "Add it anyway": go on with the add flow. */
  readonly proceed = output<void>();
  /** The strong warning's "Back". */
  readonly back = output<void>();

  protected describe(m: SimilarEntry): string {
    const type = m.type === 'MOVIE' ? 'Movie' : 'Series';
    return m.year ? `${type} · ${m.year}` : type;
  }
}
