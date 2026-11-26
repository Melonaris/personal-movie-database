import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MatTooltip } from '@angular/material/tooltip';
import { ScoredEntry } from '../../utils/score-format';
import { ScoreBadgeComponent, ScoreBadgeVariant } from './score-badge.component';

const RANKED: ScoredEntry = { score: 7.4321, certainty: 78, scoreRange: { low: 6.912, high: 7.84 } };

describe('ScoreBadgeComponent', () => {
  let fixture: ComponentFixture<ScoreBadgeComponent>;

  async function create(entry: ScoredEntry, inLink = false, variant: ScoreBadgeVariant = 'row') {
    fixture = TestBed.createComponent(ScoreBadgeComponent);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('inLink', inLink);
    fixture.componentRef.setInput('variant', variant);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const tooltip = () => fixture.debugElement.query(By.directive(MatTooltip)).injector.get(MatTooltip);
  /** A press and its click, as a touch screen (or a mouse) sends them. */
  function press(target: HTMLElement, pointerType: string): MouseEvent {
    const down = new Event('pointerdown', { bubbles: true });
    Object.defineProperty(down, 'pointerType', { value: pointerType });
    target.dispatchEvent(down);
    const click = new MouseEvent('click', { bubbles: true, cancelable: true, detail: 1 });
    target.dispatchEvent(click);
    return click;
  }

  it('shows the score with one decimal, and the details in its popover', async () => {
    await create(RANKED);
    expect(el().querySelector('.value')?.textContent).toBe('7.4');
    expect(tooltip().message).toBe('Score 7.4\nCertainty 78 % (fairly settled)\nLikely between 6.9 and 7.8');
    expect(tooltip().tooltipClass).toBe('score-tooltip');
  });

  it('"Unranked" for an eligible entry without rounds: no certainty, no popover', async () => {
    await create({ unranked: true });
    expect(el().textContent?.trim()).toBe('Unranked');
    expect(fixture.debugElement.query(By.directive(MatTooltip))).toBeNull();
    expect(el().querySelector('button')).toBeNull();
  });

  it('nothing for an entry without watch history', async () => {
    await create({});
    expect(el().textContent?.trim()).toBe('');
  });

  it('never shows a rating, RD, round count or rank', async () => {
    await create(RANKED);
    expect(el().textContent).not.toMatch(/rating|round|rank|RD/i);
  });

  describe('on the entry page (a button)', () => {
    it('is a button named "Score 7.4"', async () => {
      await create(RANKED, false, 'page');
      const button = el().querySelector('button.score') as HTMLButtonElement;
      expect(button.textContent?.replace(/\s+/g, ' ').trim()).toBe('Score 7.4');
      expect(el().dataset['variant']).toBe('page');
    });

    it('a tap or Enter toggles the popover; a mouse click leaves it to the hover', async () => {
      await create(RANKED, false, 'page');
      const button = el().querySelector('button.score') as HTMLButtonElement;
      const toggle = vi.spyOn(tooltip(), 'toggle');
      press(button, 'touch');
      expect(toggle).toHaveBeenCalledTimes(1);
      press(button, 'mouse');
      expect(toggle).toHaveBeenCalledTimes(1);
      button.click(); // Enter or Space: a click without a press
      expect(toggle).toHaveBeenCalledTimes(2);
    });
  });

  describe('inside a link (a library row or card)', () => {
    it('is no button; a screen reader gets the details as text', async () => {
      await create(RANKED, true, 'card');
      expect(el().querySelector('button')).toBeNull();
      expect(el().querySelector('.sr-only')?.textContent).toBe(
        'Score 7.4, certainty 78 % (fairly settled), likely between 6.9 and 7.8',
      );
      expect(el().querySelector('.value')?.getAttribute('aria-hidden')).toBe('true');
      expect(el().dataset['variant']).toBe('card');
    });

    it('a tap shows the popover instead of following the link; a mouse click follows it', async () => {
      await create(RANKED, true);
      const score = el().querySelector('.score') as HTMLElement;
      const toggle = vi.spyOn(tooltip(), 'toggle');
      const followed = vi.fn();
      el().addEventListener('click', followed);
      const tap = press(score, 'touch');
      expect(tap.defaultPrevented).toBe(true);
      expect(followed).not.toHaveBeenCalled();
      expect(toggle).toHaveBeenCalledTimes(1);
      const click = press(score, 'mouse');
      expect(click.defaultPrevented).toBe(false);
      expect(followed).toHaveBeenCalledTimes(1);
      expect(toggle).toHaveBeenCalledTimes(1);
    });
  });
});
