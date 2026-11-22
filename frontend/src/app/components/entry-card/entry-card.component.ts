import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { EntryType } from '../../models/field.model';
import { posterUrl } from '../../utils/tmdb-values';

/** What the card shows; every text is already formatted. */
export interface EntryCard {
  type: EntryType;
  title: string;
  year?: number;
  status?: string;
  runtime?: string;
  seasons?: string;
  airing?: string;
  /** The composer's name (step 15). */
  composer?: string;
  genres: string[];
  tags: string[];
  posterPath?: string;
  description?: string;
}

/** A compact card of an entry (the live preview of the add flow). Inputs only. */
@Component({
  selector: 'app-entry-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-card.component.html',
  styleUrl: './entry-card.component.scss',
})
export class EntryCardComponent {
  readonly card = input.required<EntryCard>();

  protected readonly poster = computed(() => posterUrl(this.card().posterPath, 'w154'));
  protected readonly facts = computed(() => {
    const c = this.card();
    return [c.type === 'MOVIE' ? 'Movie' : 'Series', c.year, c.runtime, c.seasons, c.airing, c.status].filter(
      (x) => x !== undefined && x !== '',
    );
  });
}
