import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';

/** How the options look (the same type as the normal stand-in's). */
export type PersonOptionsVariant = 'switch' | 'button';

/** What the full build reads and writes: only full-mode responses have it. */
interface Hideable {
  hidden?: boolean;
}

/**
 * Full build only (step 13): the hide toggle of an actor (an `app-toggle-switch`, review R99). Rendered only when the actor carries `hidden` (only full
 * sessions get it); hiding an actor hides it and its roles, never the entries.
 */
@Component({
  selector: 'app-person-options',
  imports: [ToggleSwitchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-options.component.full.html',
  styleUrl: './person-options.component.full.scss',
})
export class PersonOptionsComponent {
  /** The actor the options belong to. */
  readonly person = input<unknown>(null);
  /** How the options look: `switch` (the entry page's cast) or `button`, a toggle chip (the actor page's head). */
  readonly variant = input<PersonOptionsVariant>('switch');
  /** The user changed an option: the properties to save. */
  readonly changed = output<object>();

  protected readonly canHide = computed(() => typeof (this.person() as Hideable | null)?.hidden === 'boolean');
  protected readonly hidden = linkedSignal({
    source: this.person,
    computation: () => (this.person() as Hideable | null)?.hidden === true,
  });

  protected toggle(hidden: boolean): void {
    this.hidden.set(hidden);
    this.changed.emit({ hidden });
  }
}
