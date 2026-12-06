import { Routes } from '@angular/router';
import { REMOUNT_ON_PARAM_CHANGE } from './app.route-reuse';
import { authGuard } from './guards/auth.guard';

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
    // step 33: another entry's page (the Similar tab's Open in library) is a new page, not the old one reused
    data: { [REMOUNT_ON_PARAM_CHANGE]: true },
  },
  {
    path: 'entries/:id/refresh',
    loadComponent: () => import('./pages/refresh/refresh.page').then((m) => m.RefreshPage),
    title: 'Refresh from TMDB',
    canActivate: [authGuard],
  },
  {
    path: 'people',
    loadComponent: () => import('./pages/people/people.page').then((m) => m.PeoplePage),
    title: 'Actors',
    canActivate: [authGuard],
  },
  {
    path: 'people/:id',
    loadComponent: () => import('./pages/person/person.page').then((m) => m.PersonPage),
    title: 'Actor',
    canActivate: [authGuard],
  },
  {
    path: 'studios',
    loadComponent: () => import('./pages/studios-networks/studios-networks.page').then((m) => m.StudiosNetworksPage),
    title: 'Studios & Networks',
    canActivate: [authGuard],
  },
  {
    path: 'genres',
    loadComponent: () => import('./pages/genres/genres.page').then((m) => m.GenresPage),
    title: 'Genres',
    canActivate: [authGuard],
  },
  {
    path: 'collections',
    loadComponent: () => import('./pages/collections/collections.page').then((m) => m.CollectionsPage),
    title: 'Collections',
    canActivate: [authGuard],
  },
  {
    path: 'collections/:id',
    loadComponent: () => import('./pages/collection/collection.page').then((m) => m.CollectionPage),
    title: 'Collection',
    canActivate: [authGuard],
  },
  {
    path: 'tags',
    loadComponent: () => import('./pages/tags/tags.page').then((m) => m.TagsPage),
    title: 'Tags',
    canActivate: [authGuard],
  },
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
  {
    path: 'changelog',
    loadComponent: () => import('./pages/changelog/changelog.page').then((m) => m.ChangelogPage),
    title: 'Changelog',
    canActivate: [authGuard],
  },
  { path: 'login', loadComponent: () => import('./pages/login/login.page').then((m) => m.LoginPage), title: 'Login' },
  { path: '**', redirectTo: '' },
];
