import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { ClippedTextComponent } from '../../components/clipped-text/clipped-text.component';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { Entry } from '../../models/entry.model';
import { Task, TaskInbox } from '../../models/task.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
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

  it('lists the tasks with a chip per missing field, without any hidden trace', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    const rows = [...el().querySelectorAll('.task-row')];
    expect(rows.length).toBe(2);
    const chips = (row: Element) => [...row.querySelectorAll('.chip')].map((c) => c.textContent?.trim());
    expect(chips(rows[0])).toEqual(['Description', 'Release date']);
    expect(chips(rows[1])).toEqual(['Description']);
    expect(rows[0].querySelector('.chip')?.getAttribute('data-missing')).toBe('description');
    expect(rows[0].querySelector('.refresh')?.getAttribute('href')).toBe('/entries/1/refresh');
    expect(rows[1].querySelector('.refresh')).toBeNull();
    expect(rows[0].querySelector('.title')?.getAttribute('href')).toBe('/entries/1');
    expect(rows[0].querySelector('.title')?.textContent).toContain('Heat');
    expect(el().textContent).toContain('2 entries need input');
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it('the title link carries the tooltip only while the title is cut', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description'])]));
    const link = fixture.debugElement.query(By.css('.task-row .title'));
    const tooltip = link.injector.get(MatTooltip);
    expect(tooltip.message).toBe('Heat');
    expect(tooltip.disabled).toBe(true);
    link.query(By.directive(ClippedTextComponent)).componentInstance.cut.emit(true);
    fixture.detectChanges();
    expect(tooltip.disabled).toBe(false);
    link.query(By.directive(ClippedTextComponent)).componentInstance.cut.emit(false);
    fixture.detectChanges();
    expect(tooltip.disabled).toBe(true);
  });

  it('has no filter bar and no per-field counts, and always asks for all tasks', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    expect(el().querySelector('.field-filter')).toBeNull();
    expect(el().querySelector('mat-button-toggle-group, [data-field]')).toBeNull();
    expect(el().textContent).not.toMatch(/Description · d/);
    expect(el().textContent).not.toContain('Release date · ');
    page().onPage({ pageIndex: 1, pageSize: 25, length: 100, previousPageIndex: 0 });
    const req = tasksRequest();
    expect(req.request.params.has('field')).toBe(false);
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('size')).toBe('25');
    req.flush(inbox([]));
  });

  it('shows a poster in every row and Quick fill as a primary button with the bolt icon', async () => {
    await render(NORMAL_FIELDS, inbox([task({ ...heat, posterPath: '/h.jpg' }, ['description']), task(ronin, ['description'])]));
    const rows = [...el().querySelectorAll('.task-row')];
    expect(rows[0].querySelector('app-poster img')?.getAttribute('src')).toContain('/h.jpg');
    expect(rows[1].querySelector('app-poster')).not.toBeNull();
    const button = el().querySelector('.quick-fill')!;
    expect(button.className).toContain('mat-mdc-unelevated-button');
    expect(button.querySelector('mat-icon')?.textContent).toBe('bolt');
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

  it('quick fill shows one task with only its missing fields: save goes to the next one', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description', 'releaseDate']), task(ronin, ['description'])]));
    el().querySelector<HTMLButtonElement>('.quick-fill')!.click();
    let req = tasksRequest();
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('size')).toBe('1');
    await flush(req, inbox([task(heat, ['description', 'releaseDate'])], 2));

    expect(el().textContent).toContain('Task 1 of 2');
    const track = el().querySelector('app-progress-track')!;
    expect(track.getAttribute('role')).toBe('progressbar');
    expect(track.getAttribute('aria-valuenow')).toBe('0');
    expect(track.getAttribute('aria-valuemax')).toBe('2');
    expect(track.getAttribute('aria-valuetext')).toBe('0 of 2 tasks done');
    expect(el().querySelector('.fill-entry app-poster')).not.toBeNull();
    expect(el().querySelector('.refresh')).not.toBeNull();
    expect(el().querySelector('.field-filter, mat-button-toggle-group')).toBeNull();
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
    expect(el().textContent).toContain('Task 2 of 2');
    expect(el().querySelector('app-progress-track')?.getAttribute('aria-valuenow')).toBe('1');
    expect(el().querySelector('app-progress-track')?.getAttribute('aria-valuemax')).toBe('2');
  });

  it('quick fill counts up while the saved tasks leave the list, and the track is full only at the end', async () => {
    const alien = normalEntry('3', 'Alien');
    const tasks = [task(heat, ['description']), task(ronin, ['description']), task(alien, ['description'])];
    await render(NORMAL_FIELDS, inbox(tasks));
    page().startQuickFill();
    await flush(tasksRequest(), inbox([tasks[0]], 3));

    for (let n = 0; n < 3; n++) {
      const track = el().querySelector('app-progress-track')!;
      expect(el().querySelector('.position')?.textContent).toBe(`Task ${n + 1} of 3`);
      expect(track.getAttribute('aria-valuenow')).toBe(String(n));
      expect(track.getAttribute('aria-valuemax')).toBe('3');
      form().set('description', { state: 'KNOWN', value: 'Text' });
      form().submit();
      const patch = http.expectOne(`/api/entries/${tasks[n].entry.id}/fields`);
      await flush(patch, { entry: tasks[n].entry, missingFields: [] });
      const req = tasksRequest();
      expect(req.request.params.get('page')).toBe('0');
      await flush(req, inbox(tasks.slice(n + 1, n + 2), 2 - n));
    }
    expect(el().textContent).toContain('No more tasks to fill in.');
    expect(el().querySelector('app-progress-track')).toBeNull();
  });

  it('a skip keeps the total, and starting again counts from the first task', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description']), task(ronin, ['description'])]));
    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['description'])], 2));

    page().skip();
    await flush(tasksRequest(), inbox([task(ronin, ['description'])], 2));
    expect(el().querySelector('.position')?.textContent).toBe('Task 2 of 2');
    expect(el().querySelector('app-progress-track')?.getAttribute('aria-valuenow')).toBe('1');

    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['description'])], 2));
    expect(el().querySelector('.position')?.textContent).toBe('Task 1 of 2');
    expect(el().querySelector('app-progress-track')?.getAttribute('aria-valuenow')).toBe('0');
  });

  it('the counter changes only with the next task, not while it loads', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description']), task(ronin, ['description'])]));
    page().startQuickFill();
    await flush(tasksRequest(), inbox([task(heat, ['description'])], 2));

    page().skip();
    fixture.detectChanges();
    expect(el().querySelector('.position')?.textContent).toBe('Task 1 of 2');
    await flush(tasksRequest(), inbox([task(ronin, ['description'])], 2));
    expect(el().querySelector('.position')?.textContent).toBe('Task 2 of 2');
  });

  it('the end text and its check mark wait until the next task has loaded', async () => {
    await render(NORMAL_FIELDS, inbox([task(heat, ['description'])]));
    page().startQuickFill();
    fixture.detectChanges();
    expect(el().querySelector('.done')).toBeNull();
    await flush(tasksRequest(), inbox([], 0));
    expect(el().querySelector('.done')).not.toBeNull();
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
    expect(el().querySelector('.done .done-mark')?.textContent).toBe('check_circle');

    el().querySelector<HTMLButtonElement>('.stop')!.click();
    await flush(tasksRequest(), inbox([task(heat, ['releaseDate']), task(ronin, ['description'])]));
    expect(el().querySelectorAll('.task-row').length).toBe(2);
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
