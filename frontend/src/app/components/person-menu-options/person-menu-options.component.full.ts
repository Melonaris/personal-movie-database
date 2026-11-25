import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** One extra checkbox item of the Actors page's menu: its text, whether it is on, and what to save when picked. */
export interface PersonMenuOption {
  label: string;
  checked: boolean;
  /** The properties to save (`PersonOptionsService.save`) when the item is picked. */
  change: object;
}

/**
 * Full build only (step 22, plan.md → Feature 13 "Full build: hiding from the menu"): the Hidden checkbox item of the
 * Actors page's context menu (the box and the text inside the page's `mat-menu-item`). Offered only for an actor that
 * carries `hidden` (only full sessions get it); picking it saves the other value through `PersonOptionsService`
 * (`PATCH /api/people/{id}`), and the page then loads again.
 */
@Component({
  selector: 'app-person-menu-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-menu-options.component.full.html',
  styleUrl: './person-menu-options.component.full.scss',
})
export class PersonMenuOptionsComponent {
  /** The option this item shows. */
  readonly option = input<PersonMenuOption | null>(null);
}

/** The Hidden item for an actor that carries `hidden`. */
export function personMenuOptions(person: unknown): PersonMenuOption[] {
  const hidden = (person as { hidden?: unknown } | null | undefined)?.hidden;
  return typeof hidden === 'boolean' ? [{ label: 'Hidden', checked: hidden, change: { hidden: !hidden } }] : [];
}
