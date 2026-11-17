import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatToolbarModule, MatButtonModule],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly links = [
    { path: '/', label: 'Library', exact: true },
    { path: '/add', label: 'Add', exact: false },
    { path: '/search', label: 'Search', exact: false },
    { path: '/tasks', label: 'Tasks', exact: false },
    { path: '/trash', label: 'Trash', exact: false },
  ];
}
