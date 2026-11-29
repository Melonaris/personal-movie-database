import { CdkDrag, CdkDropList } from '@angular/cdk/drag-drop';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { EntryShort } from '../../models/short.model';
import { ShortMove, ShortsListComponent } from './shorts-list.component';

describe('ShortsListComponent', () => {
  let fixture: ComponentFixture<ShortsListComponent>;
  let out: {
    open: boolean[];
    height: number[];
    settled: number[];
    play: number[];
    move: ShortMove[];
    remove: number[];
    add: string[][];
  };

  const SHORTS: EntryShort[] = [
    { id: 's1', video: 'xizCjjwdhIw', title: 'Puppies' },
    { id: 's2', video: 'dQw4w9WgXcQ' },
    { id: 's3', video: 'auQMz7wBCM0' },
  ];

  async function render(inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(ShortsListComponent);
    fixture.componentRef.setInput('shorts', SHORTS);
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    out = { open: [], height: [], settled: [], play: [], move: [], remove: [], add: [] };
    const c = fixture.componentInstance;
    c.openChange.subscribe((v) => out.open.push(v));
    c.heightChange.subscribe((v) => out.height.push(v));
    c.heightSettled.subscribe((v) => out.settled.push(v));
    c.play.subscribe((v) => out.play.push(v));
    c.move.subscribe((v) => out.move.push(v));
    c.remove.subscribe((v) => out.remove.push(v));
    c.add.subscribe((v) => out.add.push(v));
    await fixture.whenStable();
  }

  async function set(inputs: Record<string, unknown>) {
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const q = <T extends Element = HTMLElement>(s: string) => el().querySelector(s) as T;
  const all = (s: string) => [...el().querySelectorAll(s)] as HTMLElement[];
  const text = (s: string) => q(s)?.textContent?.replace(/\s+/g, ' ').trim();
  function pointer(target: Element, type: string, clientY: number) {
    const e = new MouseEvent(type, { bubbles: true, clientY, button: 0 }) as unknown as PointerEvent;
    Object.defineProperty(e, 'pointerId', { value: 1 });
    target.dispatchEvent(e);
  }

  it('closed: one bar with the count (no handle, no rows); a click opens it', async () => {
    await render();
    expect(text('.bar-text')).toBe('All shorts · 3');
    expect(q('.handle')).toBeNull();
    expect(q('.rows')).toBeNull();
    expect(q('.bar').getAttribute('aria-expanded')).toBe('false');
    q<HTMLButtonElement>('.bar').click();
    expect(out.open).toEqual([true]);
    await set({ shorts: [] });
    expect(text('.bar-text')).toBe('Add a short');
  });

  it('open: the handle, the rows with YouTube and "now showing" on the current one, at the given height', async () => {
    await render({ open: true, current: 1, height: 320 });
    expect(el().style.height).toBe('320px');
    expect(q('.handle').getAttribute('aria-label')).toBe('Resize the list');
    const rows = all('.row');
    expect(rows.map((r) => r.querySelector('.name')?.textContent)).toEqual(['Puppies', 'YouTube short', 'YouTube short']);
    expect(rows.map((r) => r.querySelector('.sub')?.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'YouTube',
      'YouTube · now showing',
      'YouTube',
    ]);
    expect(rows[1].classList).toContain('current');
    expect(rows[1].querySelector('.pick')?.getAttribute('aria-current')).toBe('true');
    // a click on the open bar closes it
    q<HTMLButtonElement>('.bar').click();
    expect(out.open).toEqual([false]);
  });

  it('a row plays its short and remove emits; there are no up and down buttons', async () => {
    await render({ open: true });
    (all('.row')[2].querySelector('.pick') as HTMLButtonElement).click();
    expect(out.play).toEqual([2]);
    expect(q('.move-up, .move-down')).toBeNull();
    (all('.remove')[1] as HTMLButtonElement).click();
    expect(out.remove).toEqual([1]);
  });

  it('a dropped row moves; the click ending the drag plays and removes nothing', async () => {
    await render({ open: true });
    expect(all('.row.cdk-drag').length).toBe(3);
    const rows = fixture.debugElement.queryAll(By.directive(CdkDrag));
    const list = fixture.debugElement.query(By.directive(CdkDropList));
    rows[0].triggerEventHandler('cdkDragStarted', {});
    list.triggerEventHandler('cdkDropListDropped', { previousIndex: 0, currentIndex: 2 });
    rows[0].triggerEventHandler('cdkDragEnded', {});
    (all('.pick')[0] as HTMLButtonElement).click();
    (all('.remove')[0] as HTMLButtonElement).click();
    expect(out.move).toEqual([{ from: 0, to: 2 }]);
    expect(out.play).toEqual([]);
    expect(out.remove).toEqual([]);
    // dropped where it was: no move; the next click works again
    list.triggerEventHandler('cdkDropListDropped', { previousIndex: 1, currentIndex: 1 });
    await new Promise((done) => setTimeout(done));
    (all('.pick')[0] as HTMLButtonElement).click();
    expect(out.move.length).toBe(1);
    expect(out.play).toEqual([0]);
  });

  it('up and down on a grip move its row; the ends can not move further', async () => {
    await render({ open: true });
    const grips = all('.grip-button');
    expect(grips[0].getAttribute('aria-label')).toBe('Move: Puppies');
    const press = (grip: HTMLElement, key: string) =>
      grip.dispatchEvent(new KeyboardEvent('keydown', { key, cancelable: true }));
    press(grips[0], 'ArrowUp');
    press(grips[2], 'ArrowDown');
    expect(out.move).toEqual([]);
    press(grips[1], 'ArrowUp');
    press(grips[0], 'ArrowDown');
    expect(out.move).toEqual([
      { from: 1, to: 0 },
      { from: 0, to: 1 },
    ]);
  });

  it('the add field checks the links first and sends one or several', async () => {
    await render({ open: true });
    const field = q<HTMLTextAreaElement>('textarea.field');
    expect(field.getAttribute('placeholder')).toBe('Paste a Shorts link');
    q<HTMLButtonElement>('.add-button').click();
    await fixture.whenStable();
    expect(text('.error')).toBe('Paste a link first');
    for (const [value, message] of [
      ['https://vimeo.com/1', 'Not a YouTube Short link'],
      ['https://www.instagram.com/reel/DAZrdwpMEiv', 'Not a YouTube Short link'],
      ['https://youtu.be/xizCjjwdhIw', 'That short is already added'],
    ]) {
      field.value = value;
      field.dispatchEvent(new Event('input'));
      field.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
      await fixture.whenStable();
      expect(text('.error')).toBe(message);
    }
    expect(out.add).toEqual([]);
    field.value = 'https://www.youtube.com/shorts/aaaaaaaaaaa\nhttps://youtu.be/bbbbbbbbbbb';
    field.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(q('.error')).toBeNull();
    q<HTMLButtonElement>('.add-button').click();
    expect(out.add).toEqual([['https://www.youtube.com/shorts/aaaaaaaaaaa', 'https://youtu.be/bbbbbbbbbbb']]);

    // the server's refusal shows under the field; a saved add clears it
    await set({ addError: '20 shorts at most. Remove one to add another.' });
    expect(text('.error')).toBe('20 shorts at most. Remove one to add another.');
    await set({ addError: null, added: 1 });
    await fixture.whenStable();
    expect(q<HTMLTextAreaElement>('textarea.field').value).toBe('');
    // busy: no second add
    await set({ busy: true });
    expect(q<HTMLButtonElement>('.add-button').disabled).toBe(true);
  });

  it('twenty shorts: the field says so before sending', async () => {
    const twenty = Array.from({ length: 20 }, (_, i) => ({ id: `s${i}`, video: `twenty-sh${String(i).padStart(2, '0')}` }));
    await render({ open: true, shorts: twenty });
    const field = q<HTMLTextAreaElement>('textarea.field');
    field.value = 'xizCjjwdhIw';
    field.dispatchEvent(new Event('input'));
    q<HTMLButtonElement>('.add-button').click();
    await fixture.whenStable();
    expect(text('.error')).toBe('20 shorts at most. Remove one to add another.');
    expect(out.add).toEqual([]);
  });

  it('dragging the handle resizes it; under 190 it closes and keeps the height it had', async () => {
    await render({ open: true, height: 300, maxHeight: 518 });
    const handle = q('.handle');
    pointer(handle, 'pointerdown', 400);
    pointer(handle, 'pointermove', 350);
    pointer(handle, 'pointerup', 350);
    expect(out.height).toEqual([350, 350]);
    expect(out.settled).toEqual([350]);
    // never past the maximum; settles at 240 at least
    pointer(handle, 'pointerdown', 400);
    pointer(handle, 'pointermove', 0);
    pointer(handle, 'pointerup', 0);
    expect(out.settled.at(-1)).toBe(518);
    pointer(handle, 'pointerdown', 400);
    pointer(handle, 'pointermove', 480);
    pointer(handle, 'pointerup', 480);
    expect(out.settled.at(-1)).toBe(240);
    // dragged under 190: closed, the height it had
    out.height = [];
    pointer(handle, 'pointerdown', 400);
    pointer(handle, 'pointermove', 550);
    pointer(handle, 'pointerup', 550);
    expect(out.open).toEqual([false]);
    expect(out.height.at(-1)).toBe(300);
  });

  it('dragging the title bar resizes it too, and that is no click', async () => {
    await render({ open: true, height: 300 });
    const bar = q<HTMLButtonElement>('.bar');
    pointer(bar, 'pointerdown', 400);
    pointer(bar, 'pointermove', 380);
    pointer(bar, 'pointerup', 380);
    bar.click();
    expect(out.settled).toEqual([320]);
    expect(out.open).toEqual([]);
  });

  it('up / down on the handle change it by 40 px; under 240 it closes', async () => {
    await render({ open: true, height: 280, maxHeight: 340 });
    const handle = q('.handle');
    handle.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', cancelable: true }));
    expect(out.settled).toEqual([320]);
    await set({ height: 320 });
    handle.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', cancelable: true }));
    expect(out.settled.at(-1)).toBe(340);
    await set({ height: 270 });
    handle.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', cancelable: true }));
    expect(out.open).toEqual([false]);
  });

  it('a message about the list shows above the field', async () => {
    await render({ open: true, message: 'Could not save the order.' });
    expect(text('.message')).toBe('Could not save the order.');
  });
});
