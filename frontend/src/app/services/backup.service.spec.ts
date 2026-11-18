import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BackupService } from './backup.service';

describe('BackupService', () => {
  let service: BackupService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(BackupService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('downloads the export as a blob', () => {
    let result: Blob | undefined;
    service.export().subscribe((b) => (result = b));
    const req = http.expectOne('/api/export');
    expect(req.request.method).toBe('GET');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['{}']));
    expect(result).toBeInstanceOf(Blob);
  });

  it('previews with the file as the body', () => {
    service.preview({ version: 1, entries: [{ title: 'A' }] }).subscribe();
    const req = http.expectOne('/api/import/preview');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ version: 1, entries: [{ title: 'A' }] });
    req.flush({});
  });

  it('imports with the positions to skip', () => {
    service.import({ version: 1, entries: [{ title: 'A' }] }, [0]).subscribe();
    const req = http.expectOne('/api/import');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ version: 1, entries: [{ title: 'A' }], skip: [0] });
    req.flush({ imported: 0, skipped: 1 });
  });
});
