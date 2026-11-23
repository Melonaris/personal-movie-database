import { ChangeDetectionStrategy, Component, output } from '@angular/core';

/**
 * Demo build only (plan.md → Feature 10): the "Demo" label above the login page's password field. The login shortcuts
 * and the "Demo credentials" box follow in step 19.6; each shortcut emits its password through `submitWith`, and the
 * login page submits it through its own login.
 */
@Component({
  selector: 'app-login-extras',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login-extras.component.demo.html',
  styleUrl: './login-extras.component.demo.scss',
})
export class LoginExtrasComponent {
  readonly submitWith = output<string>();
}
