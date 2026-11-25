import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { PersonListItem } from '../../models/cast.model';
import { entriesText, latestText } from '../../utils/people-query';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';

/** An actor of the Actors page as a row of the list or as a card of the grid. */
export type PersonItemView = 'row' | 'card';

let nextId = 0;

/**
 * One actor of the Actors page (step 22, plan.md → Feature 13 "Results"), a link to the person page: the picture
 * (lazy, no referrer, the stand-in when there is none or it fails to load: the rendering rules of
 * `components/person-picture`), the name (one line, the search's matches marked, the full name in a tooltip only when
 * it is cut, also on keyboard focus), in a row the newest entry ("Latest: <title> (<year>)") and the entry count, on a
 * card the count as a badge. Inputs only.
 */
@Component({
  selector: 'app-person-item',
  imports: [RouterLink, MatIconModule, MatTooltipModule, ClippedTextComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-item.component.html',
  styleUrl: './person-item.component.scss',
  host: { '[attr.data-view]': 'view()' },
})
export class PersonItemComponent {
  readonly item = input.required<PersonListItem>();
  readonly view = input<PersonItemView>('row');
  /** The search text, whose matches in the name are marked. */
  readonly highlight = input('');

  /** Whether the name is cut (then the link carries the tooltip). */
  protected readonly cut = signal(false);
  /** The picture failed to load (starts over when the URL changes). */
  protected readonly broken = linkedSignal({ source: () => this.item().person.pictureUrl, computation: () => false });
  protected readonly picture = computed(() => (this.broken() ? null : (this.item().person.pictureUrl ?? null)));

  private readonly id = `person-item-${nextId++}`;
  protected readonly ids = { name: `${this.id}-name`, latest: `${this.id}-latest`, count: `${this.id}-count` };

  protected readonly countText = computed(() => entriesText(this.item().entryCount));
  /** The unit after the number ("entries", "entry"): the number itself is amber. */
  protected readonly countUnit = computed(() => (this.item().entryCount === 1 ? 'entry' : 'entries'));
  protected readonly latest = computed(() => {
    const latest = this.item().latest;
    return latest ? latestText(latest) : null;
  });
  /** A row's link reads the name, then the newest entry and the count. */
  protected readonly describedBy = computed(() =>
    [this.latest() ? this.ids.latest : null, this.ids.count].filter((id) => id !== null).join(' '),
  );
  /** A card's link: "<name>, 12 entries". */
  protected readonly cardLabel = computed(() => `${this.item().person.name}, ${this.countText()}`);

  protected failed(): void {
    this.broken.set(true);
  }
}
