import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { Collection } from '../models/collection.model';
import { normalEntry } from '../testing/test-entries';
import { EntryAddedToCollection, EntryCollectionsService } from './entry-collections.service';

function col(id: string, name: string): Collection {
  return { id, name, parentIds: [], topLevel: true, memberCount: 2, childCount: 0, entryCount: 2 };
}

describe('EntryCollectionsService', () => {
  let service: EntryCollectionsService;
  let http: HttpTestingController;
  const open = vi.fn();
  const heat = normalEntry('e1', 'Heat');
  const marvel = col('c1', 'Marvel');
  const noir = col('c2', 'Noir');

  beforeEach(() => {
    open.mockReset();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: MatDialog, useValue: { open } }],
    });
    service = TestBed.inject(EntryCollectionsService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  /** Runs addTo with the dialog answering `result`, after the two reads. */
  function run(result: unknown, mine: Collection[] = [noir]): { out: EntryAddedToCollection | null | undefined } {
    open.mockReturnValue({ afterClosed: () => of(result) });
    const box: { out: EntryAddedToCollection | null | undefined } = { out: undefined };
    service.addTo(heat).subscribe((v) => (box.out = v));
    http.expectOne('/api/collections').flush([marvel, noir]);
    http.expectOne('/api/entries/e1/collections').flush(mine);
    return box;
  }

  it('offers the dialog the list without the entry own collections', () => {
    run(undefined);
    const config = open.mock.calls[0][1];
    expect(config.data.name).toBe('Heat');
    expect(config.data.collections.map((c: Collection) => c.id)).toEqual(['c1', 'c2']);
    expect(config.data.exclude).toEqual(['c2']);
  });

  it('emits null and calls nothing when the dialog is cancelled', () => {
    expect(run(undefined).out).toBeNull();
  });

  it('adds to an existing collection with a PUT; undo removes the entry again', () => {
    const box = run({ kind: 'existing', collection: marvel });
    http.expectOne({ method: 'PUT', url: '/api/collections/c1/entries/e1' }).flush(null, { status: 204, statusText: 'No Content' });
    expect(box.out?.message).toBe('Added "Heat" to Marvel.');
    box.out!.undo().subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/collections/c1/entries/e1' }).flush(null, { status: 204, statusText: 'No Content' });
  });

  it('creates a new collection with the entry as its first member; undo deletes the collection', () => {
    const box = run({ kind: 'new', name: 'Favourites', properties: {} });
    const post = http.expectOne({ method: 'POST', url: '/api/collections' });
    expect(post.request.body).toEqual({ name: 'Favourites', entryIds: ['e1'] });
    post.flush(col('c9', 'Favourites'));
    expect(box.out?.message).toBe('Added "Heat" to the new collection "Favourites".');
    box.out!.undo().subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/collections/c9' }).flush(null, { status: 204, statusText: 'No Content' });
  });

  it('reads the entry collections as none when that read fails', () => {
    open.mockReturnValue({ afterClosed: () => of(undefined) });
    service.addTo(heat).subscribe();
    http.expectOne('/api/collections').flush([marvel]);
    http.expectOne('/api/entries/e1/collections').flush(null, { status: 500, statusText: 'Server Error' });
    expect(open.mock.calls[0][1].data.exclude).toEqual([]);
  });
});
