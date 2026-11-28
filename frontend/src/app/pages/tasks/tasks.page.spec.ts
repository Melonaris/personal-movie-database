import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { ClippedTextComponent } from '../../components/clipped-text/clipped-text.component';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { MatDialog } from '@angular/material/dialog';
import { PictureDialogComponent } from '../../components/picture-dialog/picture-dialog.component';
import { PictureTask } from '../../models/cast.model';
import { Entry, Page } from '../../models/entry.model';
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

function actors(items: PictureTask[], total = items.length, page = 0): Page<PictureTask> {
  return { items, total, page, size: 10 };
}

function actor(id: string, name: string, extra: object = {}): PictureTask {
  return { person: { id, name, ...extra }, entryCount: 2 };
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

  afterEach(() => {
    http.verify();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const tasksRequest = (): TestRequest => http.expectOne((r) => r.url === '/api/tasks');
  const actorsRequest = (): TestRequest => http.expectOne((r) => r.url === '/api/people/picture-tasks');

  async function render(fields: object[], body: TaskInbox, actorPage: Page<PictureTask> = actors([])) {
    fixture = TestBed.createComponent(TasksPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    tasksRequest().flush(body);
    actorsRequest().flush(actorPage);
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

  describe('a 409 for an answer (step 28.9)', () => {
    const refusal = { errors: { hidden: 'x' }, collections: [{ id: 'c1', name: 'Marvel' }] };

    async function answer(): Promise<void> {
      await render(FULL_BUILD ? FULL_FIELDS : NORMAL_FIELDS, inbox([task(heat, ['description'])]));
      page().position.set(0);
      page().current.set(task(heat, ['description']));
      page().save({ description: 'x' });
      http.expectOne('/api/entries/1/fields').flush(refusal, { status: 409, statusText: 'Conflict' });
      await fixture.whenStable();
    }

    it.runIf(FULL_BUILD)('full build: the line names the collections, has no force, and the answer stays', async () => {
      await answer();
      const line = Object.values(page().errors()).join(' ');
      expect(line).toContain('"Heat" is in 1 collection that is not hidden: Marvel.');
      expect(document.querySelector('app-entry-conflict-warning')).toBeNull();
      expect(page().current()?.entry.id).toBe('1');
    });

    it.runIf(!FULL_BUILD)('normal build: an ordinary error without the collections', async () => {
      await answer();
      expect(Object.values(page().errors()).join(' ')).not.toContain('Marvel');
    });
  });

  describe('actor picture tasks (step 25)', () => {
    const section = () => el().querySelector('app-actor-picture-tasks');
    const rows = () => [...el().querySelectorAll('.actor-row')] as HTMLElement[];
    const button = (row: Element, cls: string) => row.querySelector(`.${cls}`) as HTMLButtonElement;
    const snackText = () => document.querySelector('.mat-mdc-snack-bar-container')?.textContent ?? '';

    it('lists the actors below the entry inbox and counts both kinds in the summary', async () => {
      await render(NORMAL_FIELDS, inbox([task(heat, ['description'])], 3), actors([actor('p1', 'Ann'), actor('p2', 'Bob')], 4));
      expect(page().actorPage()).toBe(0);
      expect(el().querySelector('.total')?.textContent).toBe('3 entries need input · 4 actors need a picture');
      expect(section()).not.toBeNull();
      // below the inbox
      const list = el().querySelector('.task-list')!;
      expect(list.compareDocumentPosition(section()!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(rows().map((r) => r.querySelector('.person-link')?.textContent)).toEqual(['Ann', 'Bob']);
      expect(el().textContent).not.toMatch(/hidden/i);
    });

    it('asks for the first page of 10 actors', async () => {
      fixture = TestBed.createComponent(TasksPage);
      fixture.detectChanges();
      http.expectOne('/api/fields').flush(NORMAL_FIELDS);
      tasksRequest().flush(inbox([]));
      const req = actorsRequest();
      expect(req.request.params.get('page')).toBe('0');
      expect(req.request.params.get('size')).toBe('10');
      req.flush(actors([]));
      await fixture.whenStable();
    });

    it('is hidden when no actor needs a picture', async () => {
      await render(NORMAL_FIELDS, inbox([task(heat, ['description'])]));
      expect(section()).toBeNull();
      expect(el().querySelector('.total')?.textContent).toBe('1 entry needs input');
    });

    it('the summary has only the actors when no entry needs input, and no Quick fill', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')]));
      expect(el().querySelector('.total')?.textContent).toBe('1 actor needs a picture');
      expect(el().querySelector('.quick-fill')).toBeNull();
      expect(el().textContent).not.toContain('No open tasks.');
    });

    it('Leave empty marks the picture, reloads the list and offers Undo', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann'), actor('p2', 'Bob')]));
      button(rows()[0], 'leave-empty').click();
      fixture.detectChanges();
      expect(button(rows()[0], 'leave-empty').disabled).toBe(true);
      const mark = http.expectOne({ method: 'PUT', url: '/api/people/p1/picture-unknown' });
      mark.flush(null, { status: 204, statusText: 'No Content' });
      await fixture.whenStable();
      expect(snackText()).toContain('Picture of Ann left empty.');
      actorsRequest().flush(actors([actor('p2', 'Bob')]));
      await fixture.whenStable();
      expect(rows().map((r) => r.querySelector('.person-link')?.textContent)).toEqual(['Bob']);
      await vi.waitFor(() => expect(document.activeElement).toBe(button(rows()[0], 'assign')));

      // Undo clears the mark again, and the actor is back
      const undo = document.querySelector('.mat-mdc-snack-bar-container button') as HTMLButtonElement;
      expect(undo.textContent).toContain('Undo');
      undo.click();
      http
        .expectOne({ method: 'DELETE', url: '/api/people/p1/picture-unknown' })
        .flush(null, { status: 204, statusText: 'No Content' });
      actorsRequest().flush(actors([actor('p1', 'Ann'), actor('p2', 'Bob')]));
      await fixture.whenStable();
      expect(rows()).toHaveLength(2);
    });

    it('the last actor answered hides the section and the focus goes to the heading', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')]));
      button(rows()[0], 'leave-empty').click();
      http.expectOne('/api/people/p1/picture-unknown').flush(null, { status: 204, statusText: 'No Content' });
      actorsRequest().flush(actors([]));
      await fixture.whenStable();
      expect(section()).toBeNull();
      expect(el().textContent).toContain('No open tasks.');
      await vi.waitFor(() => expect(document.activeElement).toBe(el().querySelector('h2')));
    });

    it('a failed Leave empty shows the error and keeps the row', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')]));
      button(rows()[0], 'leave-empty').click();
      http.expectOne('/api/people/p1/picture-unknown').flush(null, { status: 500, statusText: 'Server Error' });
      await fixture.whenStable();
      expect(el().querySelector('.error')?.textContent).toContain('could not be left empty');
      expect(rows()).toHaveLength(1);
      expect(button(rows()[0], 'leave-empty').disabled).toBe(false);
    });

    it('Assign a picture opens the Actors page picture dialog; a saved picture takes the actor off the list', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann', { tmdbProfilePath: '/a.jpg' }), actor('p2', 'Bob')]));
      button(rows()[0], 'assign').click();
      await fixture.whenStable();
      const dialog = document.querySelector('app-picture-dialog');
      expect(dialog).not.toBeNull();
      expect(dialog?.textContent).toContain('Picture of Ann');

      const instance = TestBed.inject(MatDialog).openDialogs.find((d) => d.componentInstance instanceof PictureDialogComponent)!.componentInstance as PictureDialogComponent;
      instance.chosen.emit('https://example.org/ann.jpg');
      const put = http.expectOne({ method: 'PUT', url: '/api/people/p1/picture' });
      expect(put.request.body).toEqual({ pictureUrl: 'https://example.org/ann.jpg' });
      put.flush({ id: 'p1', name: 'Ann', pictureUrl: 'https://example.org/ann.jpg' });
      await fixture.whenStable();
      expect(snackText()).toContain('Picture of Ann saved.');
      actorsRequest().flush(actors([actor('p2', 'Bob')]));
      await fixture.whenStable();
      expect(rows()).toHaveLength(1);
      await vi.waitFor(() => expect(document.querySelector('app-picture-dialog')).toBeNull());
    });

    it('a refused picture stays in the dialog with the error', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')]));
      button(rows()[0], 'assign').click();
      await fixture.whenStable();
      const instance = TestBed.inject(MatDialog).openDialogs[0].componentInstance as PictureDialogComponent;
      instance.chosen.emit('https://example.org/ann.jpg');
      http
        .expectOne('/api/people/p1/picture')
        .flush(
          { errors: { pictureUrl: 'must be an http or https URL of at most 2000 characters' } },
          { status: 400, statusText: 'Bad Request' },
        );
      await fixture.whenStable();
      expect(document.querySelector('app-picture-dialog')?.textContent).toContain('must be an http or https URL');
      http.expectNone('/api/people/picture-tasks');
    });

    it('pages the actors on their own', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')], 12));
      page().onActorPage({ pageIndex: 1, pageSize: 10, length: 12, previousPageIndex: 0 });
      const req = actorsRequest();
      expect(req.request.params.get('page')).toBe('1');
      req.flush(actors([actor('p11', 'Kim')], 12, 1));
      await fixture.whenStable();
      expect(page().actorPage()).toBe(1);
      expect(el().querySelector('app-actor-picture-tasks mat-paginator')).not.toBeNull();
    });

    it('an emptied last page goes back to the page before it', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Ann')], 11));
      page().onActorPage({ pageIndex: 1, pageSize: 10, length: 11, previousPageIndex: 0 });
      actorsRequest().flush(actors([actor('p11', 'Kim')], 11, 1));
      await fixture.whenStable();
      button(rows()[0], 'leave-empty').click();
      http.expectOne('/api/people/p11/picture-unknown').flush(null, { status: 204, statusText: 'No Content' });
      actorsRequest().flush(actors([], 10, 1));
      const back = actorsRequest();
      expect(back.request.params.get('page')).toBe('0');
      back.flush(actors([actor('p1', 'Ann')], 10));
      await fixture.whenStable();
      expect(page().actorPage()).toBe(0);
    });

    it.runIf(FULL_BUILD)('full mode marks a hidden actor', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Secret', { hidden: true }), actor('p2', 'Plain', { hidden: false })]));
      expect(rows()[0].querySelector('app-person-mark .hidden-mark')).not.toBeNull();
      expect(rows()[1].querySelector('app-person-mark .hidden-mark')).toBeNull();
    });

    it.runIf(!FULL_BUILD)('the normal build has no mark at all', async () => {
      await render(NORMAL_FIELDS, inbox([]), actors([actor('p1', 'Secret', { hidden: true })]));
      expect(rows()[0].querySelector('app-person-mark')?.innerHTML.trim() ?? '').not.toContain('svg');
    });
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
