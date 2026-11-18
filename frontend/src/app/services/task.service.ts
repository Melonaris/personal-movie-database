import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { EntryRequest } from '../models/entry.model';
import { Task, TaskInbox, TaskQuery } from '../models/task.model';

/** Tasks: the inbox (counts per field and a page of tasks) and answering a task's fields. */
@Injectable({ providedIn: 'root' })
export class TaskService {
  private readonly http = inject(HttpClient);

  list(query: TaskQuery = {}): Observable<TaskInbox> {
    let params = new HttpParams();
    if (query.field) params = params.set('field', query.field);
    if (query.page !== undefined) params = params.set('page', query.page);
    if (query.size !== undefined) params = params.set('size', query.size);
    return this.http.get<TaskInbox>('/api/tasks', { params });
  }

  /** Answers some fields (PATCH semantics: only the properties present change); returns what is left of the task. */
  complete(id: string, body: EntryRequest): Observable<Task> {
    return this.http.patch<Task>(`/api/entries/${encodeURIComponent(id)}/fields`, body);
  }
}
