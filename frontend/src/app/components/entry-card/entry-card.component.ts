import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { EntryType } from '../../models/field.model';
import { typeYearText } from '../../utils/field-format';
import { PosterComponent } from '../poster/poster.component';
import { PillStatus, StatusPillComponent } from '../status-pill/status-pill.component';

/**
 * A new entry as the add flow's Preview step shows it (step 18.10); every text is already formatted. The card uses
 * `type` to `genres` and `posterPath`; the summary list (`add-preview`) the rest.
 */
export interface EntryCard {
  type: EntryType;
  title: string;
  year?: number;
  /** The status pill on the poster (Watched included here; Watching for a series with Watching picked). */
  pill?: PillStatus;
  /** The rating as text ("8"), when known. */
  rating?: string;
  /** The add flow's Last watched date in full ("1 January 2000"), with Watched only (the Preview's summary list). */
  lastWatched?: string;
  /** The release date in full ("15 December 1995"). */
  releaseDate?: string;
  /** A movie's runtime ("2 h 50 min"). */
  runtime?: string;
  /** A series' seasons ("5 seasons · 62 episodes"), when taken. */
  seasons?: string;
  /** The trailer's YouTube key, when known. */
  trailer?: string;
  /** The number of picked cast roles. */
  castCount: number;
  genres: string[];
  /** The studios' names (step 21; the summary list), absent or empty when none. */
  studios?: string[];
  /** A series' networks' names (step 21), absent for a movie. */
  networks?: string[];
  posterPath?: string;
}

/**
 * The larger card of the Preview step (plan.md → Feature 9 "Add dialog" 4): the poster (or its placeholder) with the
 * status pill top left and the rating top right, the title, type and year, the genres. Inputs only.
 */
@Component({
  selector: 'app-entry-card',
  imports: [MatIconModule, PosterComponent, StatusPillComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-card.component.html',
  styleUrl: './entry-card.component.scss',
})
export class EntryCardComponent {
  readonly card = input.required<EntryCard>();

  protected readonly typeYear = computed(() => {
    const c = this.card();
    return typeYearText(c.type, c.year);
  });
}
