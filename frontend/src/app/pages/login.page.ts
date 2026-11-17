import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';

/** One password field. Either password logs in; the page looks and behaves the same for both. */
@Component({
  selector: 'app-login-page',
  imports: [MatFormFieldModule, MatInputModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Login</h2>
    <form class="login" (submit)="$event.preventDefault(); submit()">
      <mat-form-field appearance="outline">
        <mat-label>Password</mat-label>
        <input
          matInput
          type="password"
          name="password"
          autocomplete="current-password"
          [value]="password()"
          (input)="password.set($any($event.target).value)"
          (keydown.enter)="$event.preventDefault(); submit()"
        />
      </mat-form-field>
      @if (error(); as message) {
        <div class="login-error" role="alert">{{ message }}</div>
      }
      <button mat-flat-button type="submit" [disabled]="busy() || password() === ''">Log in</button>
    </form>
  `,
  styles: `
    .login {
      display: flex;
      flex-direction: column;
      max-width: 320px;
      gap: 8px;
    }
    .login-error {
      color: var(--mat-sys-error);
    }
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly password = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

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
        await this.router.navigateByUrl('/');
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
