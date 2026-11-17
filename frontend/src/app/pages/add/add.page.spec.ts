import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { FieldDef } from '../../models/field.model';
import { FULL_FIELDS, NORMAL_FIELDS, normalEntry } from '../../testing/test-entries';
import { AddPage } from './add.page';

describe('AddPage', () => {
  let fixture: ComponentFixture<AddPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [AddPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(fields: FieldDef[]) {
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () =>
    fixture.debugElement.query((d) => d.componentInstance instanceof EntryFormComponent)
      .componentInstance as EntryFormComponent;

  it('renders the form from /api/fields; normal mode has no hide toggle', async () => {
    await render(NORMAL_FIELDS);
    expect(el().querySelector('[data-field=title]')).not.toBeNull();
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it('full mode offers the hide toggle', async () => {
    await render(FULL_FIELDS);
    expect(el().querySelector('.hide-toggle')).not.toBeNull();
  });

  it('asks the label service for suggestions and passes them to the form', async () => {
    await render(NORMAL_FIELDS);
    fixture.componentInstance.searchLabels({ kind: 'tag', query: 'com' });
    const req = http.expectOne((r) => r.url === '/api/tags');
    expect(req.request.params.get('q')).toBe('com');
    req.flush([{ id: '1', name: 'comfort watch' }]);
    expect(fixture.componentInstance.tagSuggestions()).toEqual([{ id: '1', name: 'comfort watch' }]);
  });

  it('posts the request and opens the new entry', async () => {
    await render(NORMAL_FIELDS);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.componentInstance.create({ type: 'MOVIE', title: 'Heat' });
    const req = http.expectOne('/api/entries');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ type: 'MOVIE', title: 'Heat' });
    req.flush(normalEntry('e1', 'Heat'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
    expect(form()).toBeTruthy();
  });

  it('shows the field errors of a 400', async () => {
    await render(NORMAL_FIELDS);
    fixture.componentInstance.create({ type: 'MOVIE' });
    http.expectOne('/api/entries').flush({ errors: { title: 'Title is required' } }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el().querySelector('[data-error-for=title]')?.textContent).toContain('Title is required');
  });
});
