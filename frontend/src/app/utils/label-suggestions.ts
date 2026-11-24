import { DestroyRef, Signal, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, EMPTY, Observable, Subject, switchMap } from 'rxjs';
import { Label, LabelKind } from '../models/label.model';

/** Tag, genre, (step 21) studio and network, (step 15) composer and (step 20) filmmaker suggestions for autocomplete: the latest answer per kind. */
export interface LabelSuggestions {
  readonly tags: Signal<Label[]>;
  readonly genres: Signal<Label[]>;
  /** Studios and networks (step 21). */
  readonly studios: Signal<Label[]>;
  readonly networks: Signal<Label[]>;
  readonly composers: Signal<Label[]>;
  /** Directors and creators (step 20): one list for both fields. */
  readonly filmmakers: Signal<Label[]>;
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
  const lists = {
    tag: signal<Label[]>([]),
    genre: signal<Label[]>([]),
    studio: signal<Label[]>([]),
    network: signal<Label[]>([]),
    composer: signal<Label[]>([]),
    filmmaker: signal<Label[]>([]),
  };
  const queries = {
    tag: new Subject<string>(),
    genre: new Subject<string>(),
    studio: new Subject<string>(),
    network: new Subject<string>(),
    composer: new Subject<string>(),
    filmmaker: new Subject<string>(),
  };
  for (const kind of ['tag', 'genre', 'studio', 'network', 'composer', 'filmmaker'] as const) {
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
    studios: lists.studio.asReadonly(),
    networks: lists.network.asReadonly(),
    composers: lists.composer.asReadonly(),
    filmmakers: lists.filmmaker.asReadonly(),
    search: (kind, q) => queries[kind].next(q),
  };
}

/** Suggestions of one kind (step 13: the actors of the search's `actor` condition): the latest answer. */
export interface Suggestions<T> {
  readonly list: Signal<T[]>;
  search(q: string): void;
}

/**
 * Like {@link labelSuggestions} for a single list, e.g. the actor suggestions (decision D2, the page passes
 * `personService.search.bind(personService)`): an older query that hasn't answered yet is dropped; a failed search
 * leaves the list as it was.
 */
export function latestSuggestions<T>(search: (q: string) => Observable<T[]>, destroyRef?: DestroyRef): Suggestions<T> {
  const list = signal<T[]>([]);
  const queries = new Subject<string>();
  queries
    .pipe(
      switchMap((q) => search(q).pipe(catchError(() => EMPTY))),
      takeUntilDestroyed(destroyRef),
    )
    .subscribe((answer) => list.set(answer));
  return { list: list.asReadonly(), search: (q) => queries.next(q) };
}
