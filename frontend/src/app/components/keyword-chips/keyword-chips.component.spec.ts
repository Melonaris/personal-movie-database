import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TmdbKeyword } from '../../models/tmdb.model';
import { TEST_KEYWORDS } from '../../testing/test-tmdb';
import { firstTicked } from '../../utils/keyword-ticks';
import { KeywordChipsComponent, KeywordToggle } from './keyword-chips.component';

describe('KeywordChipsComponent', () => {
  let fixture: ComponentFixture<KeywordChipsComponent>;
  let emitted: KeywordToggle[];

  async function render(keywords: TmdbKeyword[] = TEST_KEYWORDS, ticked = firstTicked(keywords)) {
    fixture = TestBed.createComponent(KeywordChipsComponent);
    fixture.componentRef.setInput('keywords', keywords);
    fixture.componentRef.setInput('ticked', ticked);
    emitted = [];
    fixture.componentInstance.toggled.subscribe((t) => emitted.push(t));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const chips = () => Array.from(el().querySelectorAll<HTMLButtonElement>('.keyword'));
  const chip = (id: number) => el().querySelector<HTMLButtonElement>(`[data-keyword="${id}"]`);
  const more = () => el().querySelector<HTMLButtonElement>('.show-more');

  it('shows the first 15 as pressed toggle buttons and the rest behind Show more', async () => {
    await render();
    expect(chips().length).toBe(15);
    expect(chips().map((c) => c.textContent?.trim().replace(/^check\s*/, ''))[0]).toBe('heist');
    expect(chips().every((c) => c.getAttribute('aria-pressed') === 'true')).toBe(true);
    expect(chip(116)).toBeNull();
    expect(more()?.textContent?.trim()).toBe('Show 3 more');
    expect(el().querySelector('ul')?.getAttribute('aria-label')).toBe('Keywords from TMDB');
  });

  it('shows the rest unticked after Show more, and no button then', async () => {
    await render();
    more()!.click();
    fixture.detectChanges();
    expect(chips().length).toBe(18);
    expect(chip(116)?.getAttribute('aria-pressed')).toBe('false');
    expect(chip(116)?.classList).not.toContain('ticked');
    expect(more()).toBeNull();
  });

  it('emits the clicked keyword with its new state', async () => {
    await render();
    chip(101)!.click();
    expect(emitted).toEqual([{ keyword: TEST_KEYWORDS[0], ticked: false }]);
    fixture.componentRef.setInput('ticked', [102]);
    fixture.detectChanges();
    chip(101)!.click();
    expect(emitted.at(-1)).toEqual({ keyword: TEST_KEYWORDS[0], ticked: true });
    expect(chip(101)?.getAttribute('aria-pressed')).toBe('false');
    expect(chip(102)?.getAttribute('aria-pressed')).toBe('true');
  });

  it('has no Show more for 15 or fewer, and a new list hides the rest again', async () => {
    await render(TEST_KEYWORDS.slice(0, 15));
    expect(chips().length).toBe(15);
    expect(more()).toBeNull();
    fixture.componentRef.setInput('keywords', TEST_KEYWORDS);
    fixture.detectChanges();
    more()!.click();
    fixture.detectChanges();
    expect(chips().length).toBe(18);
    fixture.componentRef.setInput('keywords', [...TEST_KEYWORDS]);
    fixture.detectChanges();
    expect(chips().length).toBe(15);
  });
});
