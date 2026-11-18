import { DestroyRef, Signal, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, EMPTY, Observable, Subject, switchMap } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';

/** Tag and genre suggestions for autocomplete: the latest answer per kind. */
export interface LabelSuggestions {
  readonly tags: Signal<Label[]>;
  readonly genres: Signal<Label[]>;
  /** Asks for suggestions; an older query of the same kind that hasn't answered yet is dropped. */
  search(kind: LabelKind, q: string): void;
}

/**
 * Suggestions backed by `switchMap` per kind, so typing "dr" then "dra" never ends with the "dr" answer. The page
 * passes the label service's search (`labelService.search.bind(labelService)`), so this stays free of `HttpClient`.
 * Needs an injection context (a field initializer) unless a `DestroyRef` is given; a failed search leaves the
 * suggestions as they were.
 */
export function labelSuggestions(
  search: (kind: LabelKind, q: string) => Observable<Label[]>,
  destroyRef?: DestroyRef,
): LabelSuggestions {
  const lists = { tag: signal<Label[]>([]), genre: signal<Label[]>([]) };
  const queries = { tag: new Subject<string>(), genre: new Subject<string>() };
  for (const kind of ['tag', 'genre'] as const) {
    queries[kind]
      .pipe(
        switchMap((q) => search(kind, q).pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(destroyRef),
      )
      .subscribe((list) => lists[kind].set(list));
  }
  return {
    tags: lists.tag.asReadonly(),
    genres: lists.genre.asReadonly(),
    search: (kind, q) => queries[kind].next(q),
  };
}
