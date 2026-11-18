/** Mirrors the backend's task DTOs: GET /api/tasks (TasksResponse) and PATCH /api/entries/{id}/fields (TaskResponse). */
import { Entry } from './entry.model';

/** One open task: the entry and the keys of its fields that still need input (empty once it is done). */
export interface Task {
  entry: Entry;
  missingFields: string[];
}

/** How many entries miss the field `key`. */
export interface TaskFieldCount {
  key: string;
  count: number;
}

/**
 * The inbox: counts per field (only fields with at least one missing value, never filtered by `field`), plus one page
 * of tasks and its total (only entries missing `field` when one was given).
 */
export interface TaskInbox {
  fields: TaskFieldCount[];
  items: Task[];
  total: number;
  page: number;
  size: number;
}

export interface TaskQuery {
  /** Only entries missing this field; null = all tasks. */
  field?: string | null;
  page?: number;
  size?: number;
}
