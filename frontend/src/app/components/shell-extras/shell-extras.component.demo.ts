import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * Demo build only (plan.md → Feature 10): the "Demo" label in the top bar, always shown. The Demo menu (only while
 * `loggedIn`) follows in step 19.6; each item emits its helper's id through `run`, which the shell hands to
 * `ShellExtrasService.run`.
 */
@Component({
  selector: 'app-shell-extras',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell-extras.component.demo.html',
  styleUrl: './shell-extras.component.demo.scss',
})
export class ShellExtrasComponent {
  /** Whether a session is logged in. */
  readonly loggedIn = input(false);
  readonly run = output<string>();
}
