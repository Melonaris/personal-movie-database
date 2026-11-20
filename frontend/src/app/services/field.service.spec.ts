import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { FieldService } from './field.service';
import { ALL_FIELDS } from '../testing/test-fields';

describe('FieldService', () => {
  let service: FieldService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(FieldService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads /api/fields once and caches it', async () => {
    const first = firstValueFrom(service.load());
    const second = firstValueFrom(service.load());
    http.expectOne('/api/fields').flush(ALL_FIELDS);
    expect(await first).toEqual(ALL_FIELDS);
    expect(await second).toEqual(ALL_FIELDS);
    expect(service.loaded()).toBe(true);
    expect(service.fields().map((f) => f.key)).toContain('releaseDate');

    await firstValueFrom(service.load());
    http.expectNone('/api/fields');
  });

  it('clear forgets the list, so the next load fetches again', async () => {
    const first = firstValueFrom(service.load());
    http.expectOne('/api/fields').flush(ALL_FIELDS);
    await first;
    service.clear();
    expect(service.fields()).toEqual([]);
    expect(service.loaded()).toBe(false);
    const again = firstValueFrom(service.load());
    http.expectOne('/api/fields').flush(ALL_FIELDS.slice(0, 1));
    expect((await again).length).toBe(1);
    expect(service.fields().length).toBe(1);
  });

  it('filters by entry type, editability and searchability', async () => {
    const done = firstValueFrom(service.load());
    http.expectOne('/api/fields').flush(ALL_FIELDS);
    await done;

    const movie = service.fieldsFor('MOVIE').map((f) => f.key);
    expect(movie).toContain('runtimeMinutes');
    expect(movie).toContain('lastWatched');
    expect(movie).not.toContain('seriesStatus');

    const series = service.fieldsFor('SERIES').map((f) => f.key);
    expect(series).toContain('seriesStatus');
    expect(series).not.toContain('runtimeMinutes');

    expect(service.searchable().map((f) => f.key)).not.toContain('posterPath');
    expect(service.field('status')?.options.length).toBe(2);
  });
});
