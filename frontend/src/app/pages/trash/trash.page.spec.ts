import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Entry } from '../../models/entry.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { fullEntry, normalEntry, page } from '../../testing/test-entries';
import { TrashPage } from './trash.page';

describe('TrashPage', () => {
  let fixture: ComponentFixture<TrashPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [TrashPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function deleted(e: Entry): Entry {
    return { ...e, deletedAt: '2026-11-01T10:00:00Z' };
  }

  async function render(items: Entry[]) {
    fixture = TestBed.createComponent(TrashPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/trash').flush(page(items));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const reloadWith = (items: Entry[]) => http.expectOne((r) => r.url === '/api/trash').flush(page(items));

  it('lists deleted entries; no hidden icon in normal mode', async () => {
    await render([deleted(normalEntry('1', 'Heat'))]);
    expect(el().querySelectorAll('.trash-row').length).toBe(1);
    expect(el().textContent).toContain('deleted 2026-11-01');
    expect(el().querySelector('.hidden-icon')).toBeNull();
  });

  it("shows the deletion day in the user's zone, not the UTC day", async () => {
    // 00:30 local time on 2 January (in Central Europe 2026-01-01T23:30:00Z)
    const deletedAt = new Date(2026, 0, 2, 0, 30).toISOString();
    await render([{ ...normalEntry('1', 'Heat'), deletedAt }]);
    expect(el().textContent).toContain('deleted 2026-01-02');
  });

  it.runIf(FULL_BUILD)('marks hidden entries in full mode', async () => {
    await render([deleted(fullEntry('1', 'Secret', true))]);
    expect(el().querySelector('.trash-row .hidden-icon')).not.toBeNull();
  });

  it('restores', async () => {
    await render([deleted(normalEntry('1', 'Heat'))]);
    (el().querySelector('button.restore') as HTMLButtonElement).click();
    const req = http.expectOne('/api/trash/1/restore');
    expect(req.request.method).toBe('POST');
    req.flush(normalEntry('1', 'Heat'));
    reloadWith([]);
  });

  it('asks before deleting permanently', async () => {
    await render([deleted(normalEntry('1', 'Heat'))]);
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true);
    fixture.componentInstance.confirm = confirm;
    const button = el().querySelector('button.delete-permanently') as HTMLButtonElement;
    button.click();
    http.expectNone('/api/trash/1');
    button.click();
    expect(confirm).toHaveBeenCalledTimes(2);
    expect(confirm.mock.calls[0][0]).toContain("can't be undone");
    const req = http.expectOne('/api/trash/1');
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
    reloadWith([]);
  });

  it('empties the trash after confirmation', async () => {
    await render([deleted(normalEntry('1', 'Heat')), deleted(normalEntry('2', 'Ronin'))]);
    fixture.componentInstance.confirm = () => true;
    (el().querySelector('button.empty-trash') as HTMLButtonElement).click();
    const req = http.expectOne((r) => r.url === '/api/trash' && r.method === 'DELETE');
    req.flush(null);
    reloadWith([]);
    await fixture.whenStable();
    expect(el().textContent).toContain('The trash is empty.');
  });

  it('names the real total in the confirmation and pages through a long trash', async () => {
    const items = Array.from({ length: 200 }, (_, i) => deleted(normalEntry(String(i), `Film ${i}`)));
    fixture = TestBed.createComponent(TrashPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/trash').flush({ items, total: 250, page: 0, size: 200 });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(el().querySelector('mat-paginator')).not.toBeNull();
    const confirm = vi.fn().mockReturnValue(false);
    fixture.componentInstance.confirm = confirm;
    (el().querySelector('button.empty-trash') as HTMLButtonElement).click();
    expect(confirm.mock.calls[0][0]).toContain('250');
  });

  it('shows why a restore failed and reloads the list', async () => {
    await render([deleted(normalEntry('1', 'Heat'))]);
    (el().querySelector('button.restore') as HTMLButtonElement).click();
    http.expectOne({ method: 'POST', url: '/api/trash/1/restore' }).flush(null, { status: 404, statusText: 'Not Found' });
    reloadWith([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(el().querySelector('.error')?.textContent).toContain('Could not restore the entry.');
    expect(el().querySelectorAll('.trash-row').length).toBe(0);
  });

  it('shows an error when the trash cannot be loaded', () => {
    fixture = TestBed.createComponent(TrashPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/trash').flush(null, { status: 429, statusText: 'Too Many Requests' });
    fixture.detectChanges();
    expect(el().querySelector('.error')?.textContent).toContain('Could not load the trash. Too many attempts');
  });
});
