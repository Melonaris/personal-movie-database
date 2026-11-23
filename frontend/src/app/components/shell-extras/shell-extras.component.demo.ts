import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';

/**
 * Demo build only (plan.md → Feature 10): the "Demo" label in the top bar, always shown, and the Demo menu (only while
 * `loggedIn`): Reset data, Log out, Expire session. Each item emits its helper's id through `run`, which the shell hands to
 * `ShellExtrasService.run`.
 */
@Component({
  selector: 'app-shell-extras',
  imports: [MatButtonModule, MatIconModule, MatMenuModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell-extras.component.demo.html',
  styleUrl: './shell-extras.component.demo.scss',
})
export class ShellExtrasComponent {
  /** Whether a session is logged in. */
  readonly loggedIn = input(false);
  readonly run = output<string>();
}
