import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/**
 * The top bar's Logout: a plain form post that the reverse proxy hands to the single sign-on, which ends the session of
 * every app and leads to the login (docs/architecture.md → "Login"). `ngNoForm` keeps Angular's forms away from it.
 */
@Component({
  selector: 'app-session-actions',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './session-actions.component.html',
  styleUrl: './session-actions.component.scss',
})
export class SessionActionsComponent {}
