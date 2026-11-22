import { inject } from '@angular/core';
import { Routes, Router, RedirectFunction } from '@angular/router';
import { authGuard } from './guards/auth.guard';

/** A redirect to the library with extra query parameters; the ones of the old URL are kept. */
function libraryRedirect(extra: Record<string, string>): RedirectFunction {
  return ({ queryParams }) => inject(Router).createUrlTree(['/'], { queryParams: { ...queryParams, ...extra } });
}

/** Pages are lazy-loaded; every page except login needs a session. */
export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () => import('./pages/list/list.page').then((m) => m.ListPage),
    title: 'Library',
    canActivate: [authGuard],
  },
  {
    path: 'entries/:id',
    loadComponent: () => import('./pages/detail/detail.page').then((m) => m.DetailPage),
    title: 'Details',
    canActivate: [authGuard],
  },
  {
    path: 'entries/:id/refresh',
    loadComponent: () => import('./pages/refresh/refresh.page').then((m) => m.RefreshPage),
    title: 'Refresh from TMDB',
    canActivate: [authGuard],
  },
  {
    path: 'people/:id',
    loadComponent: () => import('./pages/person/person.page').then((m) => m.PersonPage),
    title: 'Actor',
    canActivate: [authGuard],
  },
  {
    path: 'continue',
    loadComponent: () => import('./pages/continue/continue.page').then((m) => m.ContinuePage),
    title: 'Continue watching',
    canActivate: [authGuard],
  },
  {
    path: 'add',
    loadComponent: () => import('./pages/add/add.page').then((m) => m.AddPage),
    title: 'Add',
    canActivate: [authGuard],
  },
  // the old Search page is the library's Advanced panel (step 17)
  { path: 'search', redirectTo: libraryRedirect({ panel: 'advanced' }) },
  {
    path: 'tasks',
    loadComponent: () => import('./pages/tasks/tasks.page').then((m) => m.TasksPage),
    title: 'Tasks',
    canActivate: [authGuard],
  },
  {
    path: 'trash',
    loadComponent: () => import('./pages/trash/trash.page').then((m) => m.TrashPage),
    title: 'Trash',
    canActivate: [authGuard],
  },
  {
    path: 'export',
    loadComponent: () => import('./pages/export/export.page').then((m) => m.ExportPage),
    title: 'Export',
    canActivate: [authGuard],
  },
  {
    path: 'import',
    loadComponent: () => import('./pages/import/import.page').then((m) => m.ImportPage),
    title: 'Import',
    canActivate: [authGuard],
  },
  { path: 'login', loadComponent: () => import('./pages/login/login.page').then((m) => m.LoginPage), title: 'Login' },
  { path: '**', redirectTo: '' },
];
