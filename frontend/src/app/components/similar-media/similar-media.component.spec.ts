import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SimilarMedia } from '../../models/tmdb.model';
import { SIMILAR_SKELETONS, SimilarMediaComponent, similarLabel } from './similar-media.component';

describe('SimilarMediaComponent', () => {
  let fixture: ComponentFixture<SimilarMediaComponent>;

  const theHeat: SimilarMedia = { tmdbId: 136795, type: 'MOVIE', title: 'The Heat', year: 2013, posterPath: '/heat.jpg', entryId: 'e2' };
  const show: SimilarMedia = { tmdbId: 100088, type: 'SERIES', title: 'The Last of Us', year: 2023 };
  const noYear: SimilarMedia = { tmdbId: 7, type: 'MOVIE', title: 'Untitled' };

  async function render(items: SimilarMedia[], loading = false) {
    fixture = TestBed.createComponent(SimilarMediaComponent);
    fixture.componentRef.setInput('items', items);
    fixture.componentRef.setInput('loading', loading);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const card = (id: number) => el().querySelector(`[data-tmdb-id="${id}"]`) as HTMLButtonElement;

  it('shows each title as a card like the library card view: poster, title, "Movie · 2013"', async () => {
    await render([theHeat, show, noYear]);
    expect(el().querySelectorAll('ul.cards > li > button.card').length).toBe(3);
    const first = card(136795);
    expect(first.querySelector('app-poster')?.getAttribute('data-size')).toBe('card');
    expect(first.querySelector('img')?.getAttribute('src')).toContain('/heat.jpg');
    expect(first.querySelector('.title')?.textContent).toContain('The Heat');
    expect(first.querySelector('.meta')?.textContent).toBe('Movie · 2013');
    expect(card(100088).querySelector('.meta')?.textContent).toBe('Series · 2023');
    expect(card(7).querySelector('.meta')?.textContent).toBe('Movie');
    expect(card(7).querySelector('img')).toBeNull();
  });

  it('has no pill and no other button on a card: the card itself is the button, named by title and year', async () => {
    await render([theHeat, noYear]);
    expect(el().querySelectorAll('button').length).toBe(2);
    expect(el().querySelector('app-status-pill')).toBeNull();
    expect(el().textContent).not.toContain('In library');
    expect(card(136795).type).toBe('button');
    expect(card(136795).getAttribute('aria-label')).toBe('The Heat, 2013');
    expect(card(7).getAttribute('aria-label')).toBe('Untitled');
    expect(similarLabel(show)).toBe('The Last of Us, 2023');
  });

  it('emits the picked title on a click', async () => {
    await render([theHeat, show]);
    const picked: SimilarMedia[] = [];
    fixture.componentInstance.picked.subscribe((m) => picked.push(m));
    card(100088).click();
    expect(picked).toEqual([show]);
  });

  it('shows poster-shaped skeletons while loading, hidden from screen readers and not focusable', async () => {
    await render([theHeat], true);
    const skeletons = el().querySelectorAll('.card.skeleton');
    expect(skeletons.length).toBe(SIMILAR_SKELETONS);
    expect(skeletons[0].querySelector('.cover')).not.toBeNull();
    expect(el().querySelector('ul.cards')?.getAttribute('aria-hidden')).toBe('true');
    expect(el().querySelector('button')).toBeNull();
  });
});
