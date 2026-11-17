import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TmdbSearchResult } from '../../models/tmdb.model';
import { posterUrl } from '../../utils/tmdb-values';

/** TMDB search results to pick from (poster, title, year, overview). Inputs and outputs only. */
@Component({
  selector: 'app-tmdb-results',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tmdb-results.component.html',
  styleUrl: './tmdb-results.component.scss',
})
export class TmdbResultsComponent {
  readonly results = input<TmdbSearchResult[]>([]);
  readonly picked = output<TmdbSearchResult>();

  protected poster(r: TmdbSearchResult): string | null {
    return posterUrl(r.posterPath, 'w92');
  }
}
