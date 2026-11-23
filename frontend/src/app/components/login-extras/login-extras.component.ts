import { ChangeDetectionStrategy, Component, output } from '@angular/core';

/**
 * A slot above the login page's password field. This build has nothing to put there; another build configuration
 * replaces this stand-in (docs/architecture.md → "Frontend", the slots). `submitWith` hands the page a password,
 * which the page puts into its field and submits through its own login.
 */
@Component({
  selector: 'app-login-extras',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login-extras.component.html',
  styleUrl: './login-extras.component.scss',
})
export class LoginExtrasComponent {
  readonly submitWith = output<string>();
}
