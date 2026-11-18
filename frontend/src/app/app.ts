import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatToolbarModule } from '@angular/material/toolbar';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './services/auth.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatToolbarModule, MatButtonModule],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly loggedIn = this.auth.loggedIn;
  protected readonly links = [
    { path: '/', label: 'Library', exact: true },
    { path: '/continue', label: 'Continue watching', exact: false },
    { path: '/add', label: 'Add', exact: false },
    { path: '/search', label: 'Search', exact: false },
    { path: '/tasks', label: 'Tasks', exact: false },
    { path: '/trash', label: 'Trash', exact: false },
    { path: '/export', label: 'Export', exact: false },
    { path: '/import', label: 'Import', exact: false },
  ];

  protected async logout(): Promise<void> {
    await this.auth.logout();
    await this.router.navigateByUrl('/login');
  }
}
