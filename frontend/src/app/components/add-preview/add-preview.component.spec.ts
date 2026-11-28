import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryCard } from '../entry-card/entry-card.component';
import { AddPreviewComponent } from './add-preview.component';

describe('AddPreviewComponent', () => {
  let fixture: ComponentFixture<AddPreviewComponent>;
  const played: string[] = [];
  let created = 0;
  let back = 0;

  const HEAT: EntryCard = {
    type: 'MOVIE',
    title: 'Heat',
    year: 1995,
    pill: 'watched',
    releaseDate: '15 December 1995',
    runtime: '2 h 50 min',
    trailer: '14oNcFxiVaQ',
    castCount: 3,
    genres: ['Action', 'Crime'],
    posterPath: '/heat.jpg',
  };

  async function render(card: EntryCard, errors: string[] = [], collections: string[] | null = null) {
    fixture = TestBed.createComponent(AddPreviewComponent);
    fixture.componentRef.setInput('card', card);
    fixture.componentRef.setInput('errors', errors);
    fixture.componentRef.setInput('collections', collections);
    played.length = 0;
    created = 0;
    back = 0;
    fixture.componentInstance.trailerPreview.subscribe((k) => played.push(k));
    fixture.componentInstance.created.subscribe(() => created++);
    fixture.componentInstance.back.subscribe(() => back++);
    fixture.detectChanges();
    await fixture.whenStable();
  }
  const el = () => fixture.nativeElement as HTMLElement;
  const line = (key: string) => el().querySelector(`[data-summary="${key}"] dd`) as HTMLElement;
  const labels = () => [...el().querySelectorAll('.summary dt')].map((d) => d.textContent?.trim());

  it('shows the larger card and the summary of what will be saved', async () => {
    await render(HEAT);
    expect(el().querySelector('app-entry-card .title')?.textContent).toBe('Heat');
    expect(el().querySelector('app-entry-card app-status-pill')?.textContent?.trim()).toBe('Watched');
    expect(labels()).toEqual(['Title', 'Release date', 'Runtime', 'Trailer', 'Studio', 'Cast']);
    expect(line('title').textContent?.trim()).toBe('Heat');
    expect(line('releaseDate').textContent?.trim()).toBe('15 December 1995');
    expect(line('runtime').textContent?.trim()).toBe('2 h 50 min');
    expect(line('cast').textContent?.trim()).toBe('3 roles');
  });

  it('step 21: the studios, and the networks of a series, by name; "None" without', async () => {
    await render({ ...HEAT, studios: ['Warner Bros. Pictures', 'Regency Enterprises'] });
    expect(line('studio').textContent?.trim()).toBe('Warner Bros. Pictures, Regency Enterprises');
    expect(line('network')).toBeNull();
    await render({ ...HEAT, type: 'SERIES', seasons: '1 season · 7 episodes', studios: [], networks: ['AMC'] });
    expect(line('studio').textContent?.trim()).toBe('None');
    expect(line('network').textContent?.trim()).toBe('AMC');
  });

  it('"Watch trailer" opens the overlay with the trailer', async () => {
    await render(HEAT);
    const button = line('trailer').querySelector('button.watch-trailer') as HTMLButtonElement;
    expect(button.textContent).toContain('Watch trailer');
    button.click();
    expect(played).toEqual(['14oNcFxiVaQ']);
  });

  it('"Unknown" for a missing or unknown trailer and every other empty value; "None" without cast', async () => {
    await render({ type: 'MOVIE', title: '', castCount: 0, genres: [] });
    expect(line('trailer').querySelector('button')).toBeNull();
    for (const key of ['title', 'releaseDate', 'runtime', 'trailer']) {
      expect(line(key).textContent?.trim()).toBe('Unknown');
    }
    expect(line('cast').textContent?.trim()).toBe('None');
  });

  it('a series shows its seasons instead of the runtime; one role is "1 role"', async () => {
    await render({ type: 'SERIES', title: 'Breaking Bad', seasons: '2 seasons · 20 episodes', castCount: 1, genres: [] });
    expect(labels()).toEqual(['Title', 'Release date', 'Seasons', 'Trailer', 'Studio', 'Network', 'Cast']);
    expect(line('seasons').textContent?.trim()).toBe('2 seasons · 20 episodes');
    expect(line('cast').textContent?.trim()).toBe('1 role');
  });

  it('Create is the primary button; Back goes back; a failed create shows its lines', async () => {
    await render(HEAT, ['Title is too long']);
    const create = el().querySelector('button.create') as HTMLButtonElement;
    expect(create.hasAttribute('mat-flat-button')).toBe(true);
    create.click();
    (el().querySelector('button.back') as HTMLButtonElement).click();
    expect([created, back]).toEqual([1, 1]);
    expect([...el().querySelectorAll('[role=alert]')].map((a) => a.textContent?.trim())).toEqual(['Title is too long']);
  });

  it('step 28.11: lists the chosen collections last ("None" without), and has no line without the row', async () => {
    await render(HEAT, [], ['Phase 1', 'Marvel']);
    expect(labels().at(-1)).toBe('Collections');
    expect(line('collections').textContent?.trim()).toBe('Phase 1, Marvel');
    await render(HEAT, [], []);
    expect(line('collections').textContent?.trim()).toBe('None');
    await render(HEAT);
    expect(el().querySelector('[data-summary="collections"]')).toBeNull();
  });
});
