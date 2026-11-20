import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ContinueWatchingItem } from '../../models/watch.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { fullEntry, normalEntry } from '../../testing/test-entries';
import { ContinuePage } from './continue.page';

describe('ContinuePage', () => {
  let fixture: ComponentFixture<ContinuePage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ContinuePage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const running = {
    id: 'p1',
    status: 'IN_PROGRESS' as const,
    currentSeason: 2,
    currentEpisode: 5,
    seasonEpisodes: 8,
    episodesWatched: 13,
    totalEpisodes: 24,
    createdAt: '2024-01-01T10:00:00Z',
  };

  async function render(items: ContinueWatchingItem[]) {
    fixture = TestBed.createComponent(ContinuePage);
    fixture.detectChanges();
    http.expectOne('/api/continue-watching').flush(items);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('lists the series in progress with their progress, linking to them', async () => {
    await render([{ entry: { ...normalEntry('e1', 'Lost'), type: 'SERIES' }, watchthrough: running }]);
    const row = el().querySelector('.continue-row') as HTMLElement;
    expect(row.textContent).toContain('Lost');
    expect(row.textContent).toContain('S2E5 of 8 · 13/24 episodes');
    expect(row.getAttribute('href')).toBe('/entries/e1');
    expect(el().querySelector('.hidden-icon')).toBeNull();
  });

  it.runIf(FULL_BUILD)('marks hidden series with the icon in full mode only', async () => {
    await render([{ entry: { ...fullEntry('e1', 'Secret', true), type: 'SERIES' }, watchthrough: running }]);
    expect(el().querySelector('.continue-row .hidden-icon')).not.toBeNull();
  });

  it('says so when nothing is in progress', async () => {
    await render([]);
    expect(el().querySelectorAll('.continue-row').length).toBe(0);
    expect(el().querySelector('.empty')?.textContent).toContain('Nothing in progress');
  });

  it('shows an error when loading fails', async () => {
    fixture = TestBed.createComponent(ContinuePage);
    fixture.detectChanges();
    http.expectOne('/api/continue-watching').flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(el().querySelector('.error')?.textContent).toContain('Could not load the list. The server had a problem');
  });

  it('says why when the server cannot be reached', async () => {
    fixture = TestBed.createComponent(ContinuePage);
    fixture.detectChanges();
    http.expectOne('/api/continue-watching').error(new ProgressEvent('error'));
    await fixture.whenStable();
    expect(el().querySelector('.error')?.textContent).toContain('cannot be reached');
  });
});
