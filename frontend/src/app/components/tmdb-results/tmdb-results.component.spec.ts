import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';
import { TmdbSearchResult } from '../../models/tmdb.model';
import { HEAT_RESULT } from '../../testing/test-tmdb';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { TmdbResultsComponent } from './tmdb-results.component';

describe('TmdbResultsComponent', () => {
  let fixture: ComponentFixture<TmdbResultsComponent>;

  async function render(results: TmdbSearchResult[], pickedId: number | null = null) {
    fixture = TestBed.createComponent(TmdbResultsComponent);
    fixture.componentRef.setInput('results', results);
    fixture.componentRef.setInput('pickedId', pickedId);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const card = (id: number) => el().querySelector(`[data-tmdb-id="${id}"]`) as HTMLButtonElement;
  const heat2: TmdbSearchResult = { tmdbId: 2, type: 'MOVIE', title: 'Heat 2' };

  it('shows each result as a poster card with title and year (a placeholder without a poster)', async () => {
    await render([HEAT_RESULT, heat2]);
    expect(el().querySelectorAll('ul.results > li > button.result').length).toBe(2);
    const first = card(949);
    expect(first.querySelector('.title')?.textContent).toContain('Heat');
    expect(first.querySelector('.year')?.textContent).toBe('1995');
    expect(first.querySelector('app-poster')?.getAttribute('data-size')).toBe('result');
    expect(first.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w342/heat.jpg');
    expect(card(2).querySelector('img')).toBeNull();
    expect(card(2).querySelector('.placeholder')?.textContent).toContain('H2');
    expect(card(2).querySelector('.year')).toBeNull();
  });

  it('each card is a button named "Pick <title>, <year>"', async () => {
    await render([HEAT_RESULT, heat2]);
    expect(card(949).tagName).toBe('BUTTON');
    expect(card(949).type).toBe('button');
    expect(card(949).getAttribute('aria-label')).toBe('Pick Heat, 1995');
    expect(card(2).getAttribute('aria-label')).toBe('Pick Heat 2');
  });

  it('emits the result picked by click', async () => {
    await render([HEAT_RESULT, heat2]);
    const picked: TmdbSearchResult[] = [];
    fixture.componentInstance.picked.subscribe((r) => picked.push(r));
    card(949).click();
    expect(picked).toEqual([HEAT_RESULT]);
  });

  it('is picked by keyboard: the cards are native buttons in the tab order', async () => {
    await render([HEAT_RESULT, heat2]);
    const picked: TmdbSearchResult[] = [];
    fixture.componentInstance.picked.subscribe((r) => picked.push(r));
    card(2).focus();
    expect(document.activeElement).toBe(card(2));
    expect(card(2).tabIndex).toBe(0);
    // Enter and Space on a native button fire its click (jsdom does not synthesize that part)
    (document.activeElement as HTMLButtonElement).click();
    expect(picked).toEqual([heat2]);
  });

  it('the picked card is aria-pressed, the others are not', async () => {
    await render([HEAT_RESULT, heat2], 949);
    expect(card(949).getAttribute('aria-pressed')).toBe('true');
    expect(card(2).getAttribute('aria-pressed')).toBe('false');
    fixture.componentRef.setInput('pickedId', null);
    await fixture.whenStable();
    expect(card(949).getAttribute('aria-pressed')).toBe('false');
  });

  it('the full title is in a tooltip only while it is cut', async () => {
    await render([HEAT_RESULT]);
    const tooltip = fixture.debugElement.query(By.css('button.result')).injector.get(MatTooltip);
    expect(tooltip.message).toBe('Heat');
    expect(tooltip.disabled).toBe(true);
    const clipped = fixture.debugElement.query(By.directive(ClippedTextComponent)).componentInstance as ClippedTextComponent;
    clipped.cut.emit(true);
    await fixture.whenStable();
    expect(tooltip.disabled).toBe(false);
    clipped.cut.emit(false);
    await fixture.whenStable();
    expect(tooltip.disabled).toBe(true);
  });

  it('says so when TMDB found nothing', async () => {
    await render([]);
    expect(el().querySelector('.none')?.textContent).toBe('TMDB found nothing for this title.');
    expect(el().querySelector('ul.results')).toBeNull();
  });
});
