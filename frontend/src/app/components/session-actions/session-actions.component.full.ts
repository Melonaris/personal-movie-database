import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/**
 * Full build: Leave full mode (back to the normal mode, on the same page) and Logout, both plain form posts that the reverse proxy hands to the single sign-on; Logout ends the session of
 * every app and leads to the login (docs/architecture.md → "Login"). `ngNoForm` keeps Angular's forms away from it.
 */
@Component({
  selector: 'app-session-actions',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './session-actions.component.full.html',
  styleUrl: './session-actions.component.full.scss',
})
export class SessionActionsComponent {}
