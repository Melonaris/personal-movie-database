import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * A small mark after an actor's name on the Actors page (step 22). The normal build has nothing to show; the full
 * build replaces this stand-in by `person-mark.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-person-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-mark.component.html',
  styleUrl: './person-mark.component.scss',
})
export class PersonMarkComponent {
  /** The Actors page's item (the actor and its counts) the mark belongs to. */
  readonly item = input<unknown>(null);
}
