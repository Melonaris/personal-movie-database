import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { Entry, EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { heroMeta, shownInHero } from '../../utils/entry-hero';
import { entryMenuOptions } from '../../utils/entry-options';
import { DEFAULT_STATE, toLibraryParams } from '../../utils/library-query';
import { HeroActionId, heroAction } from '../../utils/quick-actions';
import { isRankable } from '../../utils/score-format';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { EntryOptionsComponent } from '../entry-options/entry-options.component';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PosterComponent } from '../poster/poster.component';
import { ScoreBadgeComponent } from '../score-badge/score-badge.component';
import { PillStatus, StatusPillComponent } from '../status-pill/status-pill.component';

/**
 * The head of the entry page (step 26, plan.md → Feature 18 "Hero"): the poster, the title with its badge and the
 * ranking score, a meta line (year, runtime or seasons, the status pill), the genre chips (each opens the library
 * filtered by it), the overview cut after 3 lines (with More / Less when it is longer), and the action bar: Trailer
 * (only with one), the primary action following the state (`quick-actions.heroAction`), Edit, and the more menu
 * (Refresh from TMDB with a TMDB id, Add to collection…, the extra items of `entryMenuOptions`, Move to trash last). No backdrop.
 * Inputs and outputs only: the page plays the trailer, opens the forms and saves.
 */
@Component({
  selector: 'app-entry-hero',
  imports: [
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
    ClippedTextComponent,
    EntryOptionsComponent,
    ItemBadgeComponent,
    PosterComponent,
    ScoreBadgeComponent,
    StatusPillComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-hero.component.html',
  styleUrl: './entry-hero.component.scss',
})
export class EntryHeroComponent {
  readonly entry = input.required<Entry>();
  /** All fields from /api/fields (they decide the more menu's extra items). */
  readonly fields = input<FieldDef[]>([]);

  /** Play the entry's trailer (its key). */
  readonly trailer = output<string>();
  /** The primary action was picked: open its form (on the Watching tab). */
  readonly primary = output<HeroActionId>();
  /** Edit the entry. */
  readonly edit = output<void>();
  /** Move the entry to the trash. */
  readonly trash = output<void>();
  /** Add to collection… was picked (step 28.9): the page opens the pick dialog. */
  readonly addToCollection = output<void>();
  /** An extra item of the more menu was picked: the request properties to save. */
  readonly optionChanged = output<EntryRequest>();

  /** The entry takes part in the ranking: it shows its score or "Unranked" (step 23.8). */
  protected readonly ranked = computed(() => isRankable(this.entry()));
  protected readonly meta = computed(() => heroMeta(this.entry()));
  /** Watching for a series being watched, else Watchlist or Watched by the status. */
  protected readonly pill = computed<PillStatus | null>(() => {
    const e = this.entry();
    if (e.watchthroughStatus === 'IN_PROGRESS') return 'watching';
    if (!shownInHero(e, 'status')) return null;
    if (e.status === 'WANT_TO_WATCH') return 'watchlist';
    return e.status === 'WATCHED' ? 'watched' : null;
  });
  protected readonly overview = computed(() => {
    const e = this.entry();
    return shownInHero(e, 'description') && e.description ? e.description : null;
  });
  protected readonly action = computed(() => heroAction(this.entry()));
  protected readonly menuOptions = computed(() => entryMenuOptions(this.fields(), this.entry()));

  /** The overview is longer than its 3 lines. */
  protected readonly overviewCut = signal(false);
  /** The whole overview is shown (More). */
  protected readonly expanded = signal(false);

  /** The library's query parameters for "entries with this genre" (the `adv` filter, Feature 8). */
  protected genreParams(name: string): Record<string, string> {
    return toLibraryParams({ ...DEFAULT_STATE, adv: { field: 'genre', cmp: 'IN', value: [name] } });
  }
}
