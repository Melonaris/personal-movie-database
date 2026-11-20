import { ComponentFixture, TestBed } from '@angular/core/testing';
import { WatchEventRequest } from '../../models/watch.model';
import { WatchLogComponent } from './watch-log.component';

describe('WatchLogComponent', () => {
  let fixture: ComponentFixture<WatchLogComponent>;

  async function render(inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(WatchLogComponent);
    for (const [k, v] of Object.entries(inputs)) {
      fixture.componentRef.setInput(k, v);
    }
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  afterEach(() => vi.useRealTimers());

  it('defaults the date to the local today and emits the entered note, trimmed', async () => {
    // 00:30 local time: in Central Europe still the previous day in UTC
    vi.setSystemTime(new Date(2026, 0, 2, 0, 30));
    await render();
    const emitted: WatchEventRequest[] = [];
    fixture.componentInstance.logged.subscribe((r) => emitted.push(r));
    const date = el().querySelector('.log-date') as HTMLInputElement;
    expect(date.value).toBe('2026-01-02');
    (el().querySelector('.log-note') as HTMLInputElement).value = '  popcorn ';
    (el().querySelector('.log-button') as HTMLButtonElement).click();
    expect(emitted).toEqual([{ watchedOn: date.value, note: 'popcorn' }]);
    expect((el().querySelector('.log-note') as HTMLInputElement).value).toBe('');
  });

  it('lists the viewings and emits the id to remove', async () => {
    await render({ events: [{ id: 'w1', watchedOn: '2024-01-01', note: 'first', createdAt: '2024-01-01T00:00:00Z' }] });
    expect(el().querySelector('.event')?.textContent).toContain('first');
    let removed = '';
    fixture.componentInstance.removed.subscribe((id) => (removed = id));
    (el().querySelector('.event .remove') as HTMLButtonElement).click();
    expect(removed).toBe('w1');
  });

  it('says so when nothing is logged and shows errors', async () => {
    await render({ errors: { watchedOn: 'is required' } });
    expect(el().querySelector('.empty')?.textContent).toContain('Not logged yet');
    expect(el().querySelector('.error')?.textContent).toContain('is required');
  });
});
