import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatTooltip } from '@angular/material/tooltip';
import { Subject } from 'rxjs';
import { ShortsPlayerComponent } from '../../components/shorts-player/shorts-player.component';
import { EntryShort } from '../../models/short.model';
import { INSTAGRAM_CONTROLS_HINT, ShortsDialogData, ShortsPage, shortsDialogConfig } from './shorts.page';

describe('ShortsPage (the shorts dialog)', () => {
  let fixture: ComponentFixture<ShortsPage>;
  let http: HttpTestingController;
  let closed: unknown[];
  let keys: Subject<KeyboardEvent>;
  let backdrop: Subject<MouseEvent>;

  const SHORTS: EntryShort[] = [
    { id: 's1', video: 'xizCjjwdhIw', title: 'Puppies' },
    { id: 's2', video: 'instagram:DHYnmSYppVC' },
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

  it('play, mute and repeat follow the player; a YouTube end plays the next, repeat plays it again, the last stops', async () => {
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

    // ended with repeat off: the next (an Instagram reel, which nothing advances)
    p.ended.emit();
    await settle();
    expect(page().index()).toBe(1);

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

  it("Instagram's play, mute and repeat are disabled with a hint; up and down work", async () => {
    await render();
    button('down').click();
    await settle();
    for (const cls of ['play', 'mute', 'repeat']) {
      expect(button(cls).disabled).toBe(true);
    }
    const tips = fixture.debugElement.queryAll(By.directive(MatTooltip)).map((d) => d.injector.get(MatTooltip).message);
    expect(tips).toEqual([INSTAGRAM_CONTROLS_HINT, INSTAGRAM_CONTROLS_HINT, INSTAGRAM_CONTROLS_HINT]);
    expect(button('up').disabled).toBe(false);
    key('m');
    key(' ');
    await settle();
    expect(page().muted()).toBe(false);
    expect(player()!.command()).toBeNull();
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
});
