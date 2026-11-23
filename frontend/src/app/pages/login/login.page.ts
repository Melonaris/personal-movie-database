import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LoginExtrasComponent } from '../../components/login-extras/login-extras.component';
import { AuthService } from '../../services/auth.service';

/**
 * One password field. Either password logs in; the page looks and behaves the same for both. After a login the app is
 * loaded again (`AuthService`).
 */
@Component({
  selector: 'app-login-page',
  imports: [MatFormFieldModule, MatInputModule, MatButtonModule, LoginExtrasComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login.page.html',
  styleUrl: './login.page.scss',
})
export class LoginPage {
  private readonly auth = inject(AuthService);

  protected readonly password = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  /** A password from the slot above the field: into the field, then the same login as typing it (`submit`). */
  protected submitWith(password: string): Promise<void> {
    this.password.set(password);
    return this.submit();
  }

  async submit(): Promise<void> {
    if (this.password() === '') {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const result = await this.auth.login(this.password());
    this.busy.set(false);
    this.password.set('');
    switch (result) {
      case 'ok':
        // the app is being loaded again
        return;
      case 'wrong':
        this.error.set('Wrong password.');
        return;
      case 'limited':
        this.error.set('Too many failed attempts. Try again in a minute.');
        return;
      default:
        this.error.set('Login failed. Is the backend running?');
    }
  }
}
