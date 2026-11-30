import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatTooltip } from '@angular/material/tooltip';
import { Subject, of } from 'rxjs';
import { ShortsListComponent } from '../../components/shorts-list/shorts-list.component';
import { ShortsPlayerComponent } from '../../components/shorts-player/shorts-player.component';
import { EntryShort } from '../../models/short.model';
import { ShortsDialogData, ShortsPage, shortsDialogConfig } from './shorts.page';

describe('ShortsPage (the shorts dialog)', () => {
  let fixture: ComponentFixture<ShortsPage>;
  let http: HttpTestingController;
  let closed: unknown[];
  let keys: Subject<KeyboardEvent>;
  let backdrop: Subject<MouseEvent>;

  const SHORTS: EntryShort[] = [
    { id: 's1', video: 'xizCjjwdhIw', title: 'Puppies' },
    { id: 's2', video: 'dQw4w9WgXcQ' },
    { id: 's3', video: 'auQMz7wBCM0' },
  ];

  async function render(shorts: EntryShort[] = SHORTS) {
    closed = [];
    keys = new Subject();
    backdrop = new Subject();
    const ref = {
      close: (v: unknown) => closed.push(v),
      keydownEvents: () => keys,
      backdropClick: () => backdrop,
      disableClose: false,
    };
    const data: ShortsDialogData = { entryId: 'e1', title: 'Heat', shorts };
    TestBed.configureTestingModule({
      imports: [ShortsPage],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ShortsPage);
    await fixture.whenStable();
  }

  afterEach(() => http?.verify());

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const player = () => fixture.debugElement.query(By.directive(ShortsPlayerComponent))?.componentInstance as
    | ShortsPlayerComponent
    | undefined;
  const button = (cls: string) => el().querySelector(`.side-button.${cls}`) as HTMLButtonElement;
  function key(k: string, target?: Element): KeyboardEvent {
    const event = new KeyboardEvent('keydown', { key: k, cancelable: true });
    if (target) Object.defineProperty(event, 'target', { value: target });
    keys.next(event);
    return event;
  }
  async function settle() {
    await fixture.whenStable();
  }

  it('has the size and name of the plan and a full screen panel class', () => {
    const config = shortsDialogConfig({ entryId: 'e1', title: 'Heat', shorts: [] });
    expect(config.width).toBe('390px');
    expect(config.height).toBe('574px');
    expect(config.panelClass).toBe('shorts-dialog');
    expect(config.ariaLabel).toBe('Shorts: Heat');
  });

  it('opens on the first short with "1 of 3", the side buttons and the close button', async () => {
    await render();
    expect(el().querySelector('.title')?.textContent?.trim()).toBe('Shorts');
    expect(el().querySelector('.position')?.textContent?.trim()).toBe('1 of 3');
    expect(player()?.video()).toBe('xizCjjwdhIw');
    expect(el().querySelector('iframe')!.getAttribute('src')).toContain('autoplay=0');
    expect([...el().querySelectorAll('.side-button')].map((b) => b.getAttribute('aria-label'))).toEqual([
      'Play',
      'Mute',
      'Repeat',
      'Previous short',
      'Next short',
    ]);
    (el().querySelector('.dialog-close') as HTMLButtonElement).click();
    expect(closed).toEqual([SHORTS]);
  });

  it('without shorts: the player place asks for the first one and there are no side buttons', async () => {
    await render([]);
    expect(el().querySelector('.empty')?.textContent?.trim()).toBe('Add your first short');
    expect(el().querySelector('.side')).toBeNull();
    expect(el().querySelector('.position')).toBeNull();
  });

  it('up and down wrap around, also by key', async () => {
    await render();
    button('down').click();
    await settle();
    expect(el().querySelector('.position')?.textContent?.trim()).toBe('2 of 3');
    button('up').click();
    button('up').click();
    await settle();
    expect(page().index()).toBe(2);
    key('ArrowDown');
    await settle();
    expect(page().index()).toBe(0);
    key('ArrowUp');
    expect(page().index()).toBe(2);
  });

  it('play, mute and repeat follow the player; an end plays the next, repeat plays it again, the last stops', async () => {
    await render();
    const p = player()!;
    p.info.emit({ ready: true, state: 1, muted: false });
    await settle();
    expect(button('play').getAttribute('aria-label')).toBe('Pause');
    button('play').click();
    await settle();
    expect(p.command()?.kind).toBe('pause');
    p.info.emit({ ready: true, state: 2 });
    await settle();
    expect(button('play').getAttribute('aria-label')).toBe('Play');
    button('play').click();
    await settle();
    expect(p.command()?.kind).toBe('play');

    button('mute').click();
    await settle();
    expect(p.muted()).toBe(true);
    expect(button('mute').getAttribute('aria-pressed')).toBe('true');

    // ended with repeat off: the next
    p.ended.emit();
    await settle();
    expect(page().index()).toBe(1);
    expect(player()!.video()).toBe('dQw4w9WgXcQ');

    page().play(2);
    await settle();
    // mute holds for the next video
    expect(player()!.muted()).toBe(true);
    button('repeat').click();
    await settle();
    expect(button('repeat').getAttribute('aria-pressed')).toBe('true');
    player()!.ended.emit();
    await settle();
    expect(page().index()).toBe(2);
    expect(player()!.command()?.kind).toBe('restart');
    button('repeat').click();
    player()!.ended.emit();
    await settle();
    expect(page().index()).toBe(2); // the last: stops
  });

  it('every side button works on every short: none is disabled, no tooltip explains a limit', async () => {
    await render();
    for (const at of [0, 1, 2]) {
      page().play(at);
      await settle();
      for (const cls of ['play', 'mute', 'repeat', 'up', 'down']) {
        expect(button(cls).disabled).toBe(false);
      }
    }
    expect(fixture.debugElement.queryAll(By.directive(MatTooltip))).toEqual([]);
    key('m');
    key(' ');
    await settle();
    expect(page().muted()).toBe(true);
    expect(player()!.command()?.kind).toBe('play');
  });

  it('Space plays and pauses and M mutes, but not while typing, in the list or with Space on a button', async () => {
    await render();
    let e = key(' ');
    await settle();
    expect(e.defaultPrevented).toBe(true);
    expect(player()!.command()?.kind).toBe('play');
    key('M');
    await settle();
    expect(page().muted()).toBe(true);

    const input = document.createElement('input');
    const list = document.createElement('div');
    list.className = 'shorts-list';
    const inList = document.createElement('button');
    list.appendChild(inList);
    key('m', input);
    key('ArrowDown', input);
    key('ArrowDown', inList);
    await settle();
    expect(page().muted()).toBe(true);
    expect(page().index()).toBe(0);
    e = key(' ', button('down'));
    expect(e.defaultPrevented).toBe(false); // the button presses itself
  });

  it('Escape and a click beside it close the dialog', async () => {
    await render();
    key('Escape');
    expect(closed.length).toBe(1);
    backdrop.next(new MouseEvent('click'));
    expect(closed.length).toBe(2);
  });

  it('the volume slider sets the player\'s volume; slid to 0 it mutes and an unmute goes back', async () => {
    await render();
    const slider = el().querySelector('app-shorts-volume .slider') as HTMLInputElement;
    const slide = async (value: number, release = true) => {
      slider.value = String(value);
      slider.dispatchEvent(new Event('input'));
      if (release) slider.dispatchEvent(new Event('change'));
      await settle();
    };
    await slide(60);
    expect(player()!.volume()).toBe(60);
    expect(player()!.muted()).toBe(false);
    await slide(5, false);
    await slide(0);
    expect(player()!.muted()).toBe(true);
    expect(slider.value).toBe('0');
    button('mute').click();
    await settle();
    expect(player()!.muted()).toBe(false);
    expect(player()!.volume()).toBe(60);
    // sliding up while muted unmutes
    button('mute').click();
    await slide(30);
    expect(player()!.muted()).toBe(false);
    expect(player()!.volume()).toBe(30);
  });

  it('opens without playing by itself and at 50% volume; picking or paging a short starts the next ones', async () => {
    await render();
    expect(player()!.autoplay()).toBe(false);
    expect(el().querySelector('iframe')!.getAttribute('src')).toContain('autoplay=0');
    expect(player()!.volume()).toBe(50);
    expect((el().querySelector('app-shorts-volume .slider') as HTMLInputElement).value).toBe('50');
    page().page(1);
    await settle();
    expect(player()!.autoplay()).toBe(true);
    expect(el().querySelector('iframe')!.getAttribute('src')).toContain('autoplay=1');
  });

  // --- the list (step 30.7) ------------------------------------------------------------------------------------

  const list = () => fixture.debugElement.query(By.directive(ShortsListComponent)).componentInstance as ShortsListComponent;

  it('the list starts closed with shorts; Escape closes an open list first, a click beside it the dialog', async () => {
    localStorage.clear();
    await render();
    expect(list().open()).toBe(false);
    list().openChange.emit(true);
    await settle();
    expect(list().open()).toBe(true);
    expect(list().height()).toBe(300); // the first open covers half the player
    key('Escape');
    await settle();
    expect(list().open()).toBe(false);
    expect(closed).toEqual([]);
    list().openChange.emit(true);
    await settle();
    backdrop.next(new MouseEvent('click'));
    expect(closed.length).toBe(1);
  });

  it('without shorts the list is open with the field focused, and Escape closes the dialog at once', async () => {
    await render([]);
    await settle();
    expect(list().open()).toBe(true);
    expect(document.activeElement).toBe(el().querySelector('textarea.field'));
    key('Escape');
    expect(closed.length).toBe(1);
  });

  it('the height is remembered (one value) and clamped to the dialog', async () => {
    localStorage.clear();
    await render();
    list().heightSettled.emit(420);
    expect(localStorage.getItem('pmdb.shortsListHeight')).toBe('420');
    list().heightSettled.emit(9000);
    expect(Number(localStorage.getItem('pmdb.shortsListHeight'))).toBeLessThanOrEqual(574 - 56);
    TestBed.resetTestingModule();
    await render();
    list().openChange.emit(true);
    await settle();
    expect(list().height()).toBe(Number(localStorage.getItem('pmdb.shortsListHeight')));
    localStorage.clear();
  });

  it('a picked row plays and closes the list', async () => {
    await render();
    list().openChange.emit(true);
    list().play.emit(2);
    await settle();
    expect(page().index()).toBe(2);
    expect(list().open()).toBe(false);
  });

  it('a move shows at once and is saved; a failed save loads the list again with a message', async () => {
    await render();
    list().move.emit({ from: 0, to: 1 });
    await settle();
    expect(page().shorts().map((s) => s.id)).toEqual(['s2', 's1', 's3']);
    expect(page().index()).toBe(1); // the current short moved along
    const save = http.expectOne('/api/entries/e1/shorts/order');
    expect(save.request.method).toBe('PUT');
    expect(save.request.body).toEqual({ ids: ['s2', 's1', 's3'] });
    save.flush([SHORTS[1], SHORTS[0], SHORTS[2]]);

    list().move.emit({ from: 2, to: 1 });
    http.expectOne('/api/entries/e1/shorts/order').flush(
      { errors: { ids: 'The list has changed. Reload it.' } },
      { status: 400, statusText: 'Bad Request' },
    );
    http.expectOne('/api/entries/e1/shorts').flush(SHORTS);
    await settle();
    expect(page().shorts()).toEqual(SHORTS);
    expect(page().listMessage()).toMatch(/^Could not save the order\./);
  });

  it('remove asks first; removing the current short plays the one taking its place', async () => {
    await render();
    const asked: string[] = [];
    let answer = false;
    page().confirmRemove = (label) => {
      asked.push(label);
      return of(answer);
    };
    list().remove.emit(0);
    expect(asked).toEqual(['Puppies']);
    http.expectNone('/api/entries/e1/shorts/s1');
    answer = true;
    list().remove.emit(0);
    const del = http.expectOne('/api/entries/e1/shorts/s1');
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await settle();
    expect(page().shorts().map((s) => s.id)).toEqual(['s2', 's3']);
    expect(page().index()).toBe(0);
    expect(player()?.video()).toBe('dQw4w9WgXcQ');
  });

  it('adding appends the server list; a refusal shows its message; the first short ever waits for play', async () => {
    await render([]);
    list().add.emit(['https://www.youtube.com/shorts/xizCjjwdhIw']);
    const add = http.expectOne('/api/entries/e1/shorts');
    expect(add.request.method).toBe('POST');
    expect(add.request.body).toEqual({ links: ['https://www.youtube.com/shorts/xizCjjwdhIw'] });
    expect(page().addBusy()).toBe(true);
    add.flush([SHORTS[0]]);
    await settle();
    expect(page().addBusy()).toBe(false);
    expect(player()?.video()).toBe('xizCjjwdhIw');
    expect(el().querySelector('iframe')!.getAttribute('src')).toContain('autoplay=0');
    expect(el().querySelector('.position')?.textContent?.trim()).toBe('1 of 1');

    list().add.emit(['auQMz7wBCM0']);
    http.expectOne('/api/entries/e1/shorts').flush(
      { errors: { 'links[0]': '20 shorts at most. Remove one to add another.' } },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();
    expect(page().addError()).toBe('20 shorts at most. Remove one to add another.');
    expect(page().shorts().length).toBe(1);
  });

  it('step 30.12: tells every list the server answered while open (add, move, remove, the reload after a failure), none for a refusal', async () => {
    await render([]);
    const told: string[][] = [];
    page().changed.subscribe((list) => told.push(list.map((s) => s.id)));

    list().add.emit(['xizCjjwdhIw']);
    http.expectOne('/api/entries/e1/shorts').flush([SHORTS[0], SHORTS[1]]);
    expect(told).toEqual([['s1', 's2']]); // the first short added: told at once, the dialog still open
    expect(closed).toEqual([]);

    list().add.emit(['xizCjjwdhIw']);
    http.expectOne('/api/entries/e1/shorts').flush(
      { errors: { 'links[0]': 'That short is already added' } },
      { status: 400, statusText: 'Bad Request' },
    );
    expect(told.length).toBe(1); // nothing changed

    list().move.emit({ from: 0, to: 1 });
    http.expectOne('/api/entries/e1/shorts/order').flush([SHORTS[1], SHORTS[0]]);
    expect(told.at(-1)).toEqual(['s2', 's1']);

    list().move.emit({ from: 0, to: 1 });
    http.expectOne('/api/entries/e1/shorts/order').flush('', { status: 500, statusText: 'Server Error' });
    http.expectOne('/api/entries/e1/shorts').flush([SHORTS[0]]);
    expect(told.at(-1)).toEqual(['s1']); // the reload after the failure

    page().confirmRemove = () => of(true);
    list().remove.emit(0);
    http.expectOne('/api/entries/e1/shorts/s1').flush(null);
    expect(told.at(-1)).toEqual([]); // the last one removed: told at once
    expect(closed).toEqual([]);
  });
});
