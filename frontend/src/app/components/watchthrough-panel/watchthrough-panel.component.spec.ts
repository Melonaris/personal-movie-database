import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Watchthrough } from '../../models/watch.model';
import { ProgressUpdate, WatchthroughPanelComponent } from './watchthrough-panel.component';

describe('WatchthroughPanelComponent', () => {
  let fixture: ComponentFixture<WatchthroughPanelComponent>;

  const seasons = [
    { seasonNumber: 1, episodeCount: 8 },
    { seasonNumber: 2, episodeCount: 8 },
  ];
  const running: Watchthrough = {
    id: 'p1',
    status: 'IN_PROGRESS',
    startedOn: '2024-01-01',
    currentSeason: 2,
    currentEpisode: 5,
    seasonEpisodes: 8,
    episodesWatched: 13,
    totalEpisodes: 16,
    createdAt: '2024-01-01T10:00:00Z',
  };

  async function render(inputs: Record<string, unknown>) {
    fixture = TestBed.createComponent(WatchthroughPanelComponent);
    for (const [k, v] of Object.entries(inputs)) {
      fixture.componentRef.setInput(k, v);
    }
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const click = (selector: string) => (el().querySelector(selector) as HTMLButtonElement).click();

  afterEach(() => vi.useRealTimers());

  it('shows "Start watching" when nothing is running, and emits the local date and the optional progress', async () => {
    // 00:30 local time: in Central Europe still the previous day in UTC
    vi.setSystemTime(new Date(2026, 0, 2, 0, 30));
    await render({ seasons, items: [] });
    expect(el().querySelector('.running')).toBeNull();
    const started: object[] = [];
    fixture.componentInstance.started.subscribe((r) => started.push(r));
    click('button.start');
    expect(started).toEqual([{ startedOn: '2026-01-02', currentSeason: undefined, currentEpisode: undefined }]);
    (el().querySelector('.season') as HTMLInputElement).value = '1';
    (el().querySelector('.episode') as HTMLInputElement).value = '3';
    click('button.start');
    expect(started[1]).toEqual({ startedOn: '2026-01-02', currentSeason: 1, currentEpisode: 3 });
  });

  it('shows the running watchthrough with its progress and emits update, finish and abandon', async () => {
    await render({ seasons, items: [running] });
    expect(el().querySelector('.progress')?.textContent).toBe('S2E5 of 8 · 13/16 episodes');
    expect(el().querySelector('button.start')).toBeNull();
    const updates: ProgressUpdate[] = [];
    const finished: string[] = [];
    const abandoned: string[] = [];
    fixture.componentInstance.progressSet.subscribe((u) => updates.push(u));
    fixture.componentInstance.finished.subscribe((id) => finished.push(id));
    fixture.componentInstance.abandoned.subscribe((id) => abandoned.push(id));
    (el().querySelector('.episode') as HTMLInputElement).value = '6';
    click('button.update');
    click('button.finish');
    click('button.abandon');
    expect(updates).toEqual([{ id: 'p1', progress: { currentSeason: 2, currentEpisode: 6 } }]);
    expect(finished).toEqual(['p1']);
    expect(abandoned).toEqual(['p1']);
  });

  it('does not emit a progress beyond the season and shows why', async () => {
    await render({ seasons, items: [running] });
    const updates: ProgressUpdate[] = [];
    fixture.componentInstance.progressSet.subscribe((u) => updates.push(u));
    (el().querySelector('.episode') as HTMLInputElement).value = '9';
    click('button.update');
    await fixture.whenStable();
    expect(updates).toEqual([]);
    expect(el().querySelector('.problem')?.textContent).toContain('Season 2 has only 8 episodes');
  });

  it('lists earlier watchthroughs, which can be removed', async () => {
    await render({
      seasons,
      items: [
        { ...running, id: 'p2', status: 'ABANDONED', finishedOn: '2024-03-01' },
        { ...running, id: 'p3', status: 'FINISHED', finishedOn: '2023-03-01' },
      ],
    });
    const rows = Array.from(el().querySelectorAll('.past')).map((r) => r.textContent ?? '');
    expect(rows[0]).toContain('Abandoned');
    expect(rows[1]).toContain('Finished');
    expect(el().querySelector('button.start')).not.toBeNull();
    let removed = '';
    fixture.componentInstance.removed.subscribe((id) => (removed = id));
    click('.past .remove');
    expect(removed).toBe('p2');
  });
});
