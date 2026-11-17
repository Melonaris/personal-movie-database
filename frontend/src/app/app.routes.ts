import { Routes } from '@angular/router';
import { authGuard } from './auth/auth.guard';

/** Pages are lazy-loaded; every page except login needs a session. */
export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () => import('./pages/list.page').then((m) => m.ListPage),
    title: 'Library',
    canActivate: [authGuard],
  },
  {
    path: 'entries/:id',
    loadComponent: () => import('./pages/detail.page').then((m) => m.DetailPage),
    title: 'Details',
    canActivate: [authGuard],
  },
  {
    path: 'add',
    loadComponent: () => import('./pages/add.page').then((m) => m.AddPage),
    title: 'Add',
    canActivate: [authGuard],
  },
  {
    path: 'search',
    loadComponent: () => import('./pages/search.page').then((m) => m.SearchPage),
    title: 'Search',
    canActivate: [authGuard],
  },
  {
    path: 'tasks',
    loadComponent: () => import('./pages/tasks.page').then((m) => m.TasksPage),
    title: 'Tasks',
    canActivate: [authGuard],
  },
  {
    path: 'trash',
    loadComponent: () => import('./pages/trash.page').then((m) => m.TrashPage),
    title: 'Trash',
    canActivate: [authGuard],
  },
  { path: 'login', loadComponent: () => import('./pages/login.page').then((m) => m.LoginPage), title: 'Login' },
  { path: '**', redirectTo: '' },
];
