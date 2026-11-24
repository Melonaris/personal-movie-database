import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';

/** What the full build reads and writes: only full-mode responses have it. */
interface Hideable {
  name?: string;
  hidden?: boolean;
}

/**
 * Full build only (review R113): the hide toggle of a studio or network (an `app-toggle-switch`, like an actor's in
 * `person-options`). Rendered only when the label carries `hidden` (only full sessions get it); hiding a studio or
 * network hides only the label, never its entries.
 */
@Component({
  selector: 'app-label-options',
  imports: [ToggleSwitchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './label-options.component.full.html',
  styleUrl: './label-options.component.full.scss',
})
export class LabelOptionsComponent {
  /** The label the options belong to. */
  readonly label = input<unknown>(null);
  /** The user changed an option: the properties to save. */
  readonly changed = output<object>();

  protected readonly canHide = computed(() => typeof (this.label() as Hideable | null)?.hidden === 'boolean');
  /** The switch's accessible name: there is one per chip, so it names the label. */
  protected readonly switchName = computed(() => `Hidden: ${(this.label() as Hideable | null)?.name ?? ''}`);
  protected readonly hidden = linkedSignal({
    source: this.label,
    computation: () => (this.label() as Hideable | null)?.hidden === true,
  });

  protected toggle(hidden: boolean): void {
    this.hidden.set(hidden);
    this.changed.emit({ hidden });
  }
}
