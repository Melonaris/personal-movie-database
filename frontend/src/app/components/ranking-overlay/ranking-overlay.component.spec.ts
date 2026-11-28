import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Subject, of } from 'rxjs';
import { RankingRound, RoundPlace } from '../../models/ranking.model';
import { RankingOverlayComponent } from './ranking-overlay.component';

const ROUND: RankingRound = {
  token: 't1',
  entries: [
    { id: 'a', type: 'MOVIE', title: 'Alien', year: 1979, posterPath: '/a.jpg' },
    { id: 'b', type: 'SERIES', title: 'Breaking Bad', year: 2008 },
    { id: 'c', type: 'MOVIE', title: 'Casablanca' },
    { id: 'd', type: 'MOVIE', title: 'Dune', year: 2021 },
    { id: 'e', type: 'MOVIE', title: 'Exit', year: 2019 },
  ],
};

describe('RankingOverlayComponent', () => {
  let fixture: ComponentFixture<RankingOverlayComponent>;
  let keydown: Subject<KeyboardEvent>;
  let backdrop: Subject<MouseEvent>;
  let answer: string | undefined;
  const confirmOpen = vi.fn(() => ({ afterClosed: () => of(answer) }));
  afterEach(() => vi.restoreAllMocks());
  const close = vi.fn();
  let sent: RoundPlace[][];

  beforeEach(async () => {
    close.mockReset();
    keydown = new Subject<KeyboardEvent>();
    backdrop = new Subject<MouseEvent>();
    confirmOpen.mockClear();
    answer = undefined;
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: { close, keydownEvents: () => keydown, backdropClick: () => backdrop } },
      ],
    });
    // the component's own MatDialogModule provides its MatDialog, so the confirmation is caught on the class
    vi.spyOn(MatDialog.prototype, 'open').mockImplementation(confirmOpen as never);
    fixture = TestBed.createComponent(RankingOverlayComponent);
    fixture.componentRef.setInput('round', ROUND);
    sent = [];
    fixture.componentInstance.submitted.subscribe((p) => sent.push(p));
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const pick = (id: string) =>
    el().querySelector<HTMLButtonElement>(`button.pick[data-entry="${id}"]`) as HTMLButtonElement;
  const tie = (id: string) =>
    el().querySelector<HTMLButtonElement>(`button.tie[data-entry="${id}"]`);
  const submit = () => el().querySelector('button.submit') as HTMLButtonElement;
  const poolIds = () =>
    [...el().querySelectorAll('.pool button.pick')].map((b) => b.getAttribute('data-entry'));
  const slotTexts = () =>
    [...el().querySelectorAll('.slot')].map((s) => ({
      place: s.querySelector('.place')?.textContent?.trim(),
      ids: [...s.querySelectorAll('button.pick')].map((b) => b.getAttribute('data-entry')),
    }));
  async function click(button: HTMLElement | null) {
    button?.click();
    await fixture.whenStable();
  }
  async function press(id: string, key: string) {
    pick(id).dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));
    await fixture.whenStable();
  }
  async function drop(id: string, target: number) {
    // what the CDK's drop list emits; jsdom can't drag
    (
      fixture.componentInstance as unknown as {
        dropped(e: CdkDragDrop<number, number, string>): void;
      }
    ).dropped({
      item: { data: id },
      container: { data: target },
    } as CdkDragDrop<number, number, string>);
    await fixture.whenStable();
  }

  it('shows the 5 entries in the order of the round, with title, type and year and no score', () => {
    expect(el().querySelector('.heading')?.textContent).toBe('Rank these 5');
    expect(poolIds()).toEqual(['a', 'b', 'c', 'd', 'e']);
    expect(pick('b').textContent).toContain('Breaking Bad');
    expect(pick('b').textContent).toContain('Series · 2008');
    expect(pick('c').textContent).toContain('Movie');
    expect(pick('a').getAttribute('aria-label')).toBe('Alien, Movie · 1979, no place yet');
    expect(el().textContent).not.toMatch(/score|certainty|rating/i);
    expect(el().querySelectorAll('.slot').length).toBe(5);
    expect(submit().disabled).toBe(true);
    // no Later, no progress unless asked
    expect(el().querySelector('button.later')).toBeNull();
    expect(el().querySelector('.progress')).toBeNull();
  });

  it('click in order: Submit only when all 5 have a place, sending places 1 to 5', async () => {
    for (const id of ['d', 'b', 'e', 'a']) await click(pick(id));
    expect(poolIds()).toEqual(['c']);
    expect(submit().disabled).toBe(true);
    await click(submit());
    expect(sent).toEqual([]);
    await click(pick('c'));
    expect(el().querySelector('.all-placed')?.textContent).toBe('All placed');
    expect(slotTexts().map((s) => s.place)).toEqual(['1', '2', '3', '4', '5']);
    expect(submit().disabled).toBe(false);
    await click(submit());
    expect(sent).toEqual([
      [
        { entry: 'd', place: 1 },
        { entry: 'b', place: 2 },
        { entry: 'e', place: 3 },
        { entry: 'a', place: 4 },
        { entry: 'c', place: 5 },
      ],
    ]);
  });

  it('clicking a placed entry takes it out and the ones after it move up', async () => {
    for (const id of ['a', 'b', 'c']) await click(pick(id));
    await click(pick('a'));
    expect(slotTexts().map((s) => s.ids)).toEqual([['b'], ['c'], [], [], []]);
    expect(poolIds()).toEqual(['a', 'd', 'e']);
  });

  it('drag and drop: a drop onto a taken place ties, numbered 1, 2, 2, 4, 5', async () => {
    await drop('a', 0);
    await drop('b', 1);
    await drop('c', 1);
    await drop('d', 3);
    await click(pick('e')); // both ways combine: the first free place, above d
    expect(slotTexts()).toEqual([
      { place: '1', ids: ['a'] },
      { place: '2', ids: ['b', 'c'] },
      { place: '4', ids: ['e'] },
      { place: '5', ids: ['d'] },
      { place: '', ids: [] },
    ]);
    // e onto the last place: below d, and the place it left closes
    await drop('e', 4);
    expect(slotTexts().map((s) => s.ids)).toEqual([['a'], ['b', 'c'], ['d'], ['e'], []]);
    expect(slotTexts().map((s) => s.place)).toEqual(['1', '2', '4', '5', '']);
    expect(pick('c').getAttribute('aria-label')).toBe('Casablanca, Movie, place 2, tied');
    await click(submit());
    expect(sent[0]).toEqual([
      { entry: 'a', place: 1 },
      { entry: 'b', place: 2 },
      { entry: 'c', place: 2 },
      { entry: 'd', place: 4 },
      { entry: 'e', place: 5 },
    ]);
  });

  it('drag back to the entries without a place', async () => {
    await drop('a', 0);
    await drop('a', -1);
    expect(poolIds()).toEqual(['a', 'b', 'c', 'd', 'e']);
  });

  it('"same place as previous" ties with the place above and unties again', async () => {
    for (const id of ['a', 'b', 'c', 'd', 'e']) await click(pick(id));
    expect(tie('a')?.disabled).toBe(true);
    expect(tie('c')?.getAttribute('aria-pressed')).toBe('false');
    await click(tie('c'));
    expect(slotTexts().map((s) => s.ids)).toEqual([['a'], ['b', 'c'], ['d'], ['e'], []]);
    expect(tie('c')?.getAttribute('aria-pressed')).toBe('true');
    expect(slotTexts().map((s) => s.place)).toEqual(['1', '2', '4', '5', '']);
    await click(submit());
    expect(sent[0].map((p) => p.place)).toEqual([1, 2, 2, 4, 5]);
    await click(tie('c'));
    expect(slotTexts().map((s) => s.ids)).toEqual([['a'], ['b'], ['c'], ['d'], ['e']]);
  });

  it('works by keyboard: Enter (a click) places, the arrows move, T ties, Delete takes out', async () => {
    for (const id of ['a', 'b', 'c', 'd', 'e']) await click(pick(id)); // Enter on a button is a click
    expect(slotTexts().map((s) => s.ids)).toEqual([['a'], ['b'], ['c'], ['d'], ['e']]);
    await press('c', 'ArrowUp');
    expect(slotTexts().map((s) => s.ids)).toEqual([['a'], ['c'], ['b'], ['d'], ['e']]);
    await press('a', 'ArrowDown');
    expect(slotTexts().map((s) => s.ids)).toEqual([['c'], ['a'], ['b'], ['d'], ['e']]);
    await press('b', 't');
    expect(slotTexts().map((s) => s.ids)).toEqual([['c'], ['a', 'b'], ['d'], ['e'], []]);
    expect(el().querySelector('[aria-live]')?.textContent).toBe('Breaking Bad: place 2, tied');
    await press('b', 'Delete');
    expect(poolIds()).toEqual(['b']);
    expect(el().querySelector('[aria-live]')?.textContent).toBe('Breaking Bad: no place yet');
  });

  it('keeps the focus on the entry it moved', async () => {
    for (const id of ['a', 'b']) await click(pick(id));
    pick('b').focus();
    await press('b', 'ArrowUp');
    expect(document.activeElement).toBe(pick('b'));
  });

  it('starts over with a new round', async () => {
    await click(pick('a'));
    fixture.componentRef.setInput('round', { ...ROUND, token: 't2' });
    await fixture.whenStable();
    expect(poolIds()).toEqual(['a', 'b', 'c', 'd', 'e']);
  });

  it('Submit waits while busy', async () => {
    for (const id of ['a', 'b', 'c', 'd', 'e']) await click(pick(id));
    fixture.componentRef.setInput('busy', true);
    await fixture.whenStable();
    expect(submit().disabled).toBe(true);
  });

  it('shows the progress, Later, a notice and a submit error', async () => {
    fixture.componentRef.setInput('progress', '1 of 3');
    fixture.componentRef.setInput('later', true);
    fixture.componentRef.setInput('notice', "That round couldn't be saved. Here is a new one.");
    fixture.componentRef.setInput('error', 'Could not save the round.');
    await fixture.whenStable();
    expect(el().querySelector('.progress')?.textContent).toBe('1 of 3');
    expect(el().querySelector('.notice')?.textContent).toContain("couldn't be saved");
    expect(el().querySelector('.submit-error')?.textContent).toBe('Could not save the round.');
    await click(el().querySelector('button.later'));
    expect(close).toHaveBeenCalledTimes(1);
  });

  it('closes with the close button and Escape, sending nothing', async () => {
    await click(el().querySelector('button.close'));
    const escape = new KeyboardEvent('keydown', { key: 'Escape', cancelable: true });
    keydown.next(escape);
    expect(close).toHaveBeenCalledTimes(2);
    expect(escape.defaultPrevented).toBe(true);
    keydown.next(new KeyboardEvent('keydown', { key: 'a' }));
    expect(close).toHaveBeenCalledTimes(2);
    backdrop.next(new MouseEvent('click'));
    expect(close).toHaveBeenCalledTimes(3);
    expect(confirmOpen).not.toHaveBeenCalled();
    expect(sent).toEqual([]);
  });

  it('asks before Escape or a click beside it drops a round with places filled (step 28.16)', async () => {
    await click(pick('d'));
    keydown.next(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
    expect(confirmOpen).toHaveBeenCalledTimes(1);
    expect(confirmOpen.mock.calls[0]).toBeDefined();
    expect(close).not.toHaveBeenCalled(); // Keep ranking (the safe answer)
    answer = 'stop';
    backdrop.next(new MouseEvent('click'));
    expect(confirmOpen).toHaveBeenCalledTimes(2);
    expect(close).toHaveBeenCalledTimes(1);
    expect(sent).toEqual([]);
  });

  it('the break reminder: Continue (focused) or Stop', async () => {
    let continued = 0;
    fixture.componentInstance.continued.subscribe(() => continued++);
    fixture.componentRef.setInput('pause', true);
    await fixture.whenStable();
    expect(el().querySelector('.board')).toBeNull();
    expect(el().querySelector('.break-text')?.textContent).toContain('break');
    expect(document.activeElement).toBe(el().querySelector('button.continue'));
    await click(el().querySelector('button.continue'));
    expect(continued).toBe(1);
    await click(el().querySelector('button.stop'));
    expect(close).toHaveBeenCalledTimes(1);
  });

  it('while a round loads, and after it could not', async () => {
    let retried = 0;
    fixture.componentInstance.retry.subscribe(() => retried++);
    fixture.componentRef.setInput('round', null);
    await fixture.whenStable();
    expect(el().querySelector('.loading')?.textContent).toContain('Picking a round');
    expect(el().querySelector('button.submit')).toBeNull();
    fixture.componentRef.setInput('error', 'Could not pick the next round.');
    await fixture.whenStable();
    expect(el().querySelector('.failed .error')?.textContent).toBe(
      'Could not pick the next round.',
    );
    await click(el().querySelector('button.retry'));
    expect(retried).toBe(1);
  });
});
