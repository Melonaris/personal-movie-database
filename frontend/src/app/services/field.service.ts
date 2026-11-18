import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, shareReplay, tap } from 'rxjs';
import { EntryType, FieldDef } from '../models/field.model';
import { appliesTo } from '../utils/field-values';

/**
 * The field list from GET /api/fields. The edit form, the preview and the query builder all render from it, so a
 * new backend field shows up without a frontend change. Loaded once and cached; call {@link reload} after a login
 * (the list depends on the session).
 */
@Injectable({ providedIn: 'root' })
export class FieldService {
  private readonly http = inject(HttpClient);
  private request$: Observable<FieldDef[]> | null = null;
  private readonly list = signal<FieldDef[]>([]);

  /** All fields, in display order. Empty until loaded. */
  readonly fields = this.list.asReadonly();
  readonly loaded = signal(false);
  readonly byKey = computed(() => new Map(this.list().map((f) => [f.key, f])));
  /** Fields offered in the query builder. */
  readonly searchable = computed(() => this.list().filter((f) => f.operators.length > 0));
  /**
   * Whether the `hidden` field is in the list. Only full-mode sessions get it, so this is what decides whether hide
   * toggles and the hidden filter are rendered at all.
   */
  readonly canHide = computed(() => this.byKey().has('hidden'));

  /** Loads the list (once); later calls get the cached result. */
  load(): Observable<FieldDef[]> {
    if (!this.request$) {
      const request$: Observable<FieldDef[]> = this.http.get<FieldDef[]>('/api/fields').pipe(
        tap((fields) => {
          // an answer for a session that was cleared meanwhile must not come back
          if (this.request$ === request$) {
            this.list.set(fields);
            this.loaded.set(true);
          }
        }),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
      this.request$ = request$;
    }
    return this.request$;
  }

  /**
   * Forgets the list (empty, not loaded). Called on logout, on an expired session and before a login, so a session
   * never keeps the previous one's fields (a full-mode list has `hidden`), not even when its own reload fails.
   */
  clear(): void {
    this.request$ = null;
    this.list.set([]);
    this.loaded.set(false);
  }

  /** Forgets the cached list and loads it again. */
  reload(): Observable<FieldDef[]> {
    this.clear();
    return this.load();
  }

  field(key: string): FieldDef | undefined {
    return this.byKey().get(key);
  }

  /** Fields that apply to an entry type, including read-only computed ones. */
  fieldsFor(type: EntryType): FieldDef[] {
    return this.list().filter((f) => appliesTo(f, type));
  }

  /** Fields the edit form shows inputs for: applicable and not read-only. */
  editableFieldsFor(type: EntryType): FieldDef[] {
    return this.fieldsFor(type).filter((f) => !f.readOnly);
  }
}
