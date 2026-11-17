import { Routes } from '@angular/router';
import { AddPage } from './pages/add.page';
import { DetailPage } from './pages/detail.page';
import { ListPage } from './pages/list.page';
import { LoginPage } from './pages/login.page';
import { SearchPage } from './pages/search.page';
import { TasksPage } from './pages/tasks.page';
import { TrashPage } from './pages/trash.page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', component: ListPage, title: 'Library' },
  { path: 'entries/:id', component: DetailPage, title: 'Details' },
  { path: 'add', component: AddPage, title: 'Add' },
  { path: 'search', component: SearchPage, title: 'Search' },
  { path: 'tasks', component: TasksPage, title: 'Tasks' },
  { path: 'trash', component: TrashPage, title: 'Trash' },
  { path: 'login', component: LoginPage, title: 'Login' },
  { path: '**', redirectTo: '' },
];
