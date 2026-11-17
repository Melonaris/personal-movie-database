import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { Entry } from '../../models/entry.model';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
import { DetailPage } from './detail.page';

describe('DetailPage', () => {
  let fixture: ComponentFixture<DetailPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DetailPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'e1' }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(fields: object[], entry: Entry | null) {
    fixture = TestBed.createComponent(DetailPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    const req = http.expectOne('/api/entries/e1');
    if (entry) {
      req.flush(entry);
    } else {
      req.flush(null, { status: 404, statusText: 'Not Found' });
    }
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows formatted fields, "needs input" for open tasks, and tags', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().querySelector('h2')?.textContent).toContain('Heat');
    expect(el().querySelector('[data-field=runtimeMinutes]')?.textContent).toBe('2 h 50 min');
    expect(el().querySelector('[data-field=originalTitle]')?.textContent).toBe('unknown');
    expect(el().querySelector('[data-field=description]')?.textContent).toBe('needs input');
    expect(el().querySelector('[data-label=crime]')).not.toBeNull();
  });

  it('links entries with a TMDB id to the comparison screen', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: 949 });
    expect(el().querySelector('a.refresh')?.getAttribute('href')).toBe('/entries/e1/refresh');
  });

  it('offers no refresh without a TMDB id', async () => {
    await render(NORMAL_FIELDS, { ...normalEntry('e1', 'Heat'), tmdbId: undefined });
    expect(el().querySelector('a.refresh')).toBeNull();
  });

  it('normal mode renders no hide toggle and no hidden icon', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    fixture.componentInstance.editing.set(true);
    await fixture.whenStable();
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it('full mode shows the toggle, the icon on hidden entries and hidden tags', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Secret', true));
    expect(el().querySelector('h2 .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label=secret] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-label=crime] .hidden-icon')).toBeNull();
    expect(el().querySelector('.hide-toggle')).not.toBeNull();

    fixture.componentInstance.setHidden(false);
    const req = http.expectOne('/api/entries/e1');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ hidden: false });
    req.flush(fullEntry('e1', 'Secret', false));
  });

  it('a 404 shows "not found" (hidden and missing entries look the same)', async () => {
    await render(NORMAL_FIELDS, null);
    expect(el().textContent).toContain('Not found');
  });

  it('moving to the trash calls DELETE', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    (el().querySelector('button.delete') as HTMLButtonElement).click();
    const req = http.expectOne('/api/entries/e1');
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });
});
