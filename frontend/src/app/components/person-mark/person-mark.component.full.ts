import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';

/** What the full build reads: only full-mode answers of `GET /api/people/browse` have these properties. */
interface MarkedItem {
  person?: { hidden?: boolean };
  hasHiddenEntries?: boolean;
}

/**
 * Full build only (step 22, plan.md → Feature 13 "Full-mode marks"): at most one mark after an actor's name on the
 * Actors page. The amber eye for a hidden actor ("Hidden", or "Hidden, has hidden entries" when it also has a role on
 * a live hidden entry); the muted eye for an actor that is not hidden but has such a role ("Has hidden entries").
 * Renders nothing for normal-mode data, which has neither property.
 */
@Component({
  selector: 'app-person-mark',
  imports: [MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-mark.component.full.html',
  styleUrl: './person-mark.component.full.scss',
})
export class PersonMarkComponent {
  /** The Actors page's item (the actor and its counts) the mark belongs to. */
  readonly item = input<unknown>(null);

  /** `amber` (hidden actor), `muted` (not hidden, has hidden entries) or null (no mark), with its text. */
  protected readonly mark = computed<{ tone: 'amber' | 'muted'; text: string } | null>(() => {
    const item = this.item() as MarkedItem | null | undefined;
    const onHidden = item?.hasHiddenEntries === true;
    if (item?.person?.hidden === true) {
      return { tone: 'amber', text: onHidden ? 'Hidden, has hidden entries' : 'Hidden' };
    }
    return onHidden ? { tone: 'muted', text: 'Has hidden entries' } : null;
  });
}
