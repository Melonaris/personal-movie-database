import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * A slot in the top bar, before the spacer. This build has nothing to put there; another build configuration replaces
 * this stand-in (docs/architecture.md → "Frontend", the slots). `run` names a helper by its id; the shell hands it to
 * `ShellExtrasService.run`, so the component never calls a service.
 */
@Component({
  selector: 'app-shell-extras',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell-extras.component.html',
  styleUrl: './shell-extras.component.scss',
})
export class ShellExtrasComponent {
  /** Whether a session is logged in. */
  readonly loggedIn = input(false);
  readonly run = output<string>();
}
