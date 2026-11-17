import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { SimilarEntry } from '../../models/tmdb.model';
import { HiddenIconComponent } from '../hidden-icon/hidden-icon.component';

/**
 * The duplicate warning of the add flow: the possible duplicates, each linking to the existing entry, and "This is a
 * new entry" to go on. `strong` is the TMDB-id warning (an entry with the same TMDB id exists). A warning, never a
 * block. Inputs and outputs only.
 */
@Component({
  selector: 'app-similar-entries',
  imports: [RouterLink, MatButtonModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './similar-entries.component.html',
  styleUrl: './similar-entries.component.scss',
})
export class SimilarEntriesComponent {
  readonly matches = input<SimilarEntry[]>([]);
  readonly strong = input(false);
  /** "This is a new entry": go on with the add flow. */
  readonly proceed = output<void>();
  readonly back = output<void>();

  protected describe(m: SimilarEntry): string {
    const type = m.type === 'MOVIE' ? 'Movie' : 'Series';
    return m.year ? `${type} · ${m.year}` : type;
  }
}
