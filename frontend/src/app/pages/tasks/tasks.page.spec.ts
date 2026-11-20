import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { Entry } from '../../models/entry.model';
import { Task, TaskInbox } from '../../models/task.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
import { RATING } from '../../testing/test-fields';
import { TasksPage } from './tasks.page';

/** A task: the entry with `missing` set to MISSING in its field states. */
function task(entry: Entry, missing: string[]): Task {
  const fieldStates = { ...entry.fieldStates };
  for (const key of missing) {
    fieldStates[key] = 'MISSING';
  }
  return { entry: { ...entry, fieldStates }, missingFields: missing };
}

function inbox(items: Task[], total = items.length): TaskInbox {
  const counts = new Map<string, number>();
  items.flatMap((t) => t.missingFields).forEach((k) => counts.set(k, (counts.get(k) ?? 0) + 1));
  return { fields: [...counts].map(([key, count]) => ({ key, count })), items, total, page: 0, size: 50 };
}

describe('TasksPage', () => {
  let fixture: ComponentFixture<TasksPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [TasksPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const tasksRequest = (): TestRequest => http.expectOne((r) => r.url === '/api/tasks');

  async function render(fields: object[], body: TaskInbox) {
    fixture = TestBed.createComponent(TasksPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    tasksRequest().flush(body);
    await fixture.whenStable();
  }

  async function flush(req: TestRequest, body: object) {
    req.flush(body);
    await fixture.whenStable();
  }

  function form(): EntryFormComponent {
    return fixture.debugElement.query(By.directive(EntryFormComponent)).componentInstance as EntryFormComponent;
  }

  const heat = { ...normalEntry('1', 'Heat'), tmdbId: 949 };
  const ronin = normalEntry('2', 'Ronin');

  it('lists the tasks with their missing fields and the counts per field, without any hidden trace', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    const rows = [...el().querySelectorAll('.task-row')];
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('Needs input: Description, Release date');
    expect(rows[0].querySelector('.refresh')?.getAttribute('href')).toBe('/entries/1/refresh');
    expect(rows[1].querySelector('.refresh')).toBeNull();
    expect(el().querySelector('[data-field="description"]')?.textContent).toContain('Description · 2');
    expect(el().querySelector('[data-field="releaseDate"]')?.textContent).toContain('Release date · 1');
    expect(el().textContent).toContain('2 entries need input');
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it('says so when there are no tasks', async () => {
    await render(NORMAL_FIELDS, inbox([]));
    expect(el().textContent).toContain('No open tasks.');
    expect(el().querySelector('.quick-fill')).toBeNull();
  });

  it.runIf(FULL_BUILD)('full mode marks hidden entries with the icon', async () => {
    await render(FULL_FIELDS, inbox([task(fullEntry('3', 'Secret', true), ['description'])]));
    expect(el().querySelector('.task-row .hidden-icon')).not.toBeNull();
  });

  it('a field filters the list and starts again on the first page; the last request wins', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    page().onPage({ pageIndex: 1, pageSize: 50, length: 100, previousPageIndex: 0 });
    tasksRequest().flush(inbox([]));
    page().setField('releaseDate');
    page().setField('description');
    const [older, latest] = http.match((r) => r.url === '/api/tasks');
    expect(latest.request.params.get('field')).toBe('description');
    expect(latest.request.params.get('page')).toBe('0');
    latest.flush(inbox([task(ronin, ['description'])]));
    if (!older.cancelled) older.flush(inbox([task(heat, ['releaseDate'])]));
    await fixture.whenStable();
    expect(page().tasks().map((t) => t.entry.title)).toEqual(['Ronin']);
    page().setField(null);
    expect(tasksRequest().request.params.has('field')).toBe(false);
  });

  it('quick fill shows one task with only its missing fields: save goes to the next one', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    el().querySelector<HTMLButtonElement>('.quick-fill')!.click();
    let req = tasksRequest();
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('size')).toBe('1');
    await flush(req, inbox([task(heat, ['description', 'releaseDate'])], 2));

    expect(el().textContent).toContain('Task 1 of 2');
    expect(el().querySelector('.refresh')).not.toBeNull();
    expect(form().formFields().map((f) => f.key)).toEqual(['description', 'releaseDate']);
    form().set('description', { state: 'KNOWN', value: 'A heist' });
    form().set('releaseDate', { state: 'UNKNOWN' });
    form().submit();
    const patch = http.expectOne('/api/entries/1/fields');
    expect(patch.request.method).toBe('PATCH');
    expect(patch.request.body).toEqual({ description: 'A heist', unknownFields: ['releaseDate'] });
    await flush(patch, { entry: heat, missingFields: [] });

    // the done task left the list, so the next one is at the same position
    req = tasksRequest();
    expect(req.request.params.get('page')).toBe('0');
    await flush(req, inbox([task(ronin, ['description'])], 1));
    expect(el().querySelector('h3')?.textContent).toContain('Ronin');
    expect(el().textContent).toContain('Task 1 of 1');
  });

  it('a partly answered or skipped task stays, so quick fill moves past it', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['description', 'releaseDate'])], 2));

    form().set('description', { state: 'KNOWN', value: 'A heist' });
    form().submit();
    await flush(http.expectOne('/api/entries/1/fields'), { entry: heat, missingFields: ['releaseDate'] });
    let req = tasksRequest();
    expect(req.request.params.get('page')).toBe('1');
    await flush(req, inbox([task(ronin, ['description'])], 2));
    expect(el().textContent).toContain('Task 2 of 2');

    // Skip
    el().querySelector<HTMLButtonElement>('app-entry-form button[type="button"]')!.click();
    req = tasksRequest();
    expect(req.request.params.get('page')).toBe('2');
    await flush(req, inbox([], 2));
    expect(el().textContent).toContain('No more tasks to fill in.');

    el().querySelector<HTMLButtonElement>('.stop')!.click();
    await flush(tasksRequest(), inbox([task(heat, ['releaseDate']), task(ronin, ['description'])]));
    expect(el().querySelectorAll('.task-row').length).toBe(2);
  });

  it('with a field filter, a task that no longer misses that field leaves the list, so quick fill stays put', async () => {
    await render([...NORMAL_FIELDS, RATING], inbox([task(heat, ['rating', 'description']), task(ronin, ['rating'])]));
    page().setField('rating');
    await flush(tasksRequest(), inbox([task(heat, ['rating', 'description']), task(ronin, ['rating'])]));
    page().startQuickFill();
    let req = tasksRequest();
    expect(req.request.params.get('field')).toBe('rating');
    await flush(req, inbox([task(heat, ['rating', 'description'])], 2));

    form().set('rating', { state: 'KNOWN', value: 8 });
    form().submit();
    // the description is still missing, but Heat no longer misses a rating, so it left the filtered list
    await flush(http.expectOne('/api/entries/1/fields'), { entry: heat, missingFields: ['description'] });
    req = tasksRequest();
    expect(req.request.params.get('field')).toBe('rating');
    expect(req.request.params.get('page')).toBe('0');
    await flush(req, inbox([task(ronin, ['rating'])], 1));
    expect(el().querySelector('h3')?.textContent).toContain('Ronin');
    expect(page().position()).toBe(0);
  });

  it('saving without any answer just skips, and a rejected answer stays on the task with the error', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['runtimeMinutes'])]));
    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['runtimeMinutes'])]));

    form().submit();
    let req = tasksRequest();
    expect(req.request.params.get('page')).toBe('1');
    await flush(req, inbox([], 1));

    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['runtimeMinutes'])]));
    form().set('runtimeMinutes', { state: 'KNOWN', value: 5000 });
    form().submit();
    http
      .expectOne('/api/entries/1/fields')
      .flush({ errors: { runtimeMinutes: 'Runtime is too long' } }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el().querySelector('[data-error-for="runtimeMinutes"]')?.textContent).toContain('Runtime is too long');
    expect(page().position()).toBe(0);
  });
});
