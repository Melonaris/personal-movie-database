import { ChangeDetectionStrategy, Component, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/** The demo backend's passwords (`DemoPasswordGuard`: the hashes in docker/demo.env match them). */
export const DEMO_NORMAL_PASSWORD = 'demo-normal';
export const DEMO_FULL_PASSWORD = 'demo-full';
/** Matches neither hash: the "Unauthenticated" button gets the normal wrong-password result. */
export const DEMO_WRONG_PASSWORD = 'wrong-password';
/** The demo database (docker/demo.env: POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD; a Node check compares them). */
export const DEMO_DB_NAME = 'pmdb_demo';
export const DEMO_DB_USER = 'pmdb_demo';
export const DEMO_DB_PASSWORD = 'pmdb_demo';

/**
 * Demo build only (plan.md → Feature 10): the "Demo" label, the three login shortcuts and the "Demo credentials" box
 * above the login page's password field. Each shortcut emits its password through `submitWith`; the login page puts it
 * into its field and submits through its own login, so the normal request, error and rate limit apply.
 */
@Component({
  selector: 'app-login-extras',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login-extras.component.demo.html',
  styleUrl: './login-extras.component.demo.scss',
})
export class LoginExtrasComponent {
  readonly submitWith = output<string>();

  protected readonly normal = DEMO_NORMAL_PASSWORD;
  protected readonly full = DEMO_FULL_PASSWORD;
  protected readonly wrong = DEMO_WRONG_PASSWORD;
  protected readonly dbName = DEMO_DB_NAME;
  protected readonly dbUser = DEMO_DB_USER;
  protected readonly dbPassword = DEMO_DB_PASSWORD;
}
