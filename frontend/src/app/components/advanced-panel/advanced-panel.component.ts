import { ChangeDetectionStrategy, Component, computed, input, model, output } from '@angular/core';
import { FieldDef } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { QueryGroup, SavedSearch } from '../../models/search.model';
import { incompleteCount } from '../../utils/search-query';
import { LabelSearch, QueryGroupComponent } from '../query-group/query-group.component';
import { SavedSearchesComponent } from '../saved-searches/saved-searches.component';

/** The fields whose suggestions are actors, with the picture on request (review R55b). */
const PICTURE_FIELDS: readonly string[] = ['actor'];

/**
 * The library's Advanced panel (plan.md → Feature 8): the saved searches and the query builder, and how many
 * conditions are incomplete and left out. Inputs and outputs only (review R70): the page holds the query, loads and
 * saves the saved searches and asks the services for the suggestions.
 */
@Component({
  selector: 'app-advanced-panel',
  imports: [QueryGroupComponent, SavedSearchesComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './advanced-panel.component.html',
  styleUrl: './advanced-panel.component.scss',
})
export class AdvancedPanelComponent {
  /** The builder's query, ahead of the URL while it is edited (incomplete conditions live only here). */
  readonly query = model.required<QueryGroup>();
  /** The fields the builder offers: the session's searchable fields. */
  readonly fields = input.required<FieldDef[]>();
  readonly saved = input<SavedSearch[]>([]);
  /** Field key → suggestions for tag / genre / composer / director / creator / actor values. */
  readonly suggestions = input<Record<string, Suggestion[]>>({});
  /** Condition id → the backend's rejection of it in the last search, shown under its row. */
  readonly errors = input<Record<number, string>>({});
  /** A saved search to load. */
  readonly load = output<SavedSearch>();
  readonly remove = output<SavedSearch>();
  /** Save the current search under this name. */
  readonly save = output<string>();
  /** A tag, genre, composer or actor value is being typed. */
  readonly labelSearch = output<LabelSearch>();

  protected readonly pictureFields = PICTURE_FIELDS;
  private readonly byKey = computed(() => new Map(this.fields().map((f) => [f.key, f])));
  protected readonly incomplete = computed(() => incompleteCount(this.query(), this.byKey()));
}
