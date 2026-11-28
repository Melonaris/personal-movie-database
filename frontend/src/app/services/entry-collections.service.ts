import { Injectable, inject } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { Observable, catchError, forkJoin, map, of, switchMap } from 'rxjs';
import {
  CollectionPickDialogComponent,
  CollectionPickResult,
  collectionPickDialogConfig,
} from '../components/collection-pick-dialog/collection-pick-dialog.component';
import { Collection } from '../models/collection.model';
import { Entry } from '../models/entry.model';
import { CollectionService } from './collection.service';

/** What "Add to collection…" did, for the message that follows it. */
export interface EntryAddedToCollection {
  /** The collection the entry is in now (the existing one, or the one just created). */
  collection: Collection;
  /** `Added "Dune" to Phase 1.` */
  message: string;
  /** Takes the entry out again (an existing collection), or deletes the collection just made. */
  undo: () => Observable<unknown>;
}

/**
 * "Add to collection…" for one entry (docs/plan.md → Feature 20), shared by the library's row menu, the collection
 * page's entry rows and the entry page: it reads the collections the session sees and the ones the entry is in, opens
 * the pick dialog (the entry's own collections are not offered, and in the full build only the ones it fits), then
 * makes the call: PUT for an existing collection, or a POST that creates a new one with the entry as its first member
 * (in the full build with the entry's flag). Emits null when the dialog was cancelled; a failed call errors, and the
 * page shows it.
 */
@Injectable({ providedIn: 'root' })
export class EntryCollectionsService {
  private readonly collections = inject(CollectionService);
  private readonly dialog = inject(MatDialog);

  addTo(entry: Entry): Observable<EntryAddedToCollection | null> {
    return forkJoin({
      all: this.collections.list(),
      mine: this.collections.ofEntry(entry.id).pipe(catchError(() => of<Collection[]>([]))),
    }).pipe(
      switchMap(({ all, mine }) =>
        this.dialog
          .open<CollectionPickDialogComponent, unknown, CollectionPickResult>(
            CollectionPickDialogComponent,
            collectionPickDialogConfig({
              name: entry.title,
              subject: { kind: 'entry', item: entry },
              collections: all,
              exclude: mine.map((c) => c.id),
            }),
          )
          .afterClosed(),
      ),
      switchMap((result) => (result ? this.run(entry, result) : of(null))),
    );
  }

  private run(entry: Entry, result: CollectionPickResult): Observable<EntryAddedToCollection> {
    if (result.kind === 'existing') {
      const target = result.collection;
      return this.collections.addEntry(target.id, entry.id).pipe(
        map(() => ({
          collection: target,
          message: `Added "${entry.title}" to ${target.name}.`,
          undo: () => this.collections.removeEntry(target.id, entry.id),
        })),
      );
    }
    return this.collections.create({ ...result.properties, name: result.name, entryIds: [entry.id] }).pipe(
      map((created) => ({
        collection: created,
        message: `Added "${entry.title}" to the new collection "${created.name}".`,
        undo: () => this.collections.remove(created.id),
      })),
    );
  }
}
