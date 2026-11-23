import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';

/**
 * A take switch (step 18.9, plan.md → Feature 9 "Add dialog"): a `button` with `role="switch"` and `aria-checked`,
 * named by `label` ("Take Title from TMDB"). On shows the amber track, off a track with the editable input border's
 * outline, so the state never depends on colour alone. Optional visible text goes into the content. Not Material's
 * slide toggle, whose CSS custom properties carry a marker word the normal build's check refuses (architecture.md →
 * "Restyle (step 18)"). Inputs and outputs only: `checked` is two-way.
 */
@Component({
  selector: 'app-toggle-switch',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './toggle-switch.component.html',
  styleUrl: './toggle-switch.component.scss',
})
export class ToggleSwitchComponent {
  readonly checked = model(false);
  /** The accessible name; contains the visible text, if any. */
  readonly label = input.required<string>();
  readonly disabled = input(false);

  protected toggle(): void {
    this.checked.set(!this.checked());
  }
}
