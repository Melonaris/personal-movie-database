import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** One extra checkbox item of the Actors page's menu: its text, whether it is on, and what to save when picked. */
export interface PersonMenuOption {
  label: string;
  checked: boolean;
  /** The properties to save (`PersonOptionsService.save`) when the item is picked. */
  change: object;
}

/**
 * The content of an extra item of the Actors page's context menu (step 22). The normal build has no extra items
 * ({@link personMenuOptions} lists none); the full build replaces this stand-in (the component and the function) by
 * `person-menu-options.component.full.ts` (docs/architecture.md → "Normal and full build"). The page renders each
 * listed option as a `mat-menu-item` checkbox item with this component inside, so Material's menu keyboard handling
 * covers it, and saves the option's change through `PersonOptionsService`.
 */
@Component({
  selector: 'app-person-menu-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-menu-options.component.html',
  styleUrl: './person-menu-options.component.scss',
})
export class PersonMenuOptionsComponent {
  /** The option this item shows. */
  readonly option = input<PersonMenuOption | null>(null);
}

/** The extra menu items for an actor (none in this build). */
export function personMenuOptions(_person: unknown): PersonMenuOption[] {
  return [];
}
