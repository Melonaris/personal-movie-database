import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BehaviorSubject } from 'rxjs';
import { CastPhotoComponent } from './cast-photo.component';

@Component({
  imports: [CastPhotoComponent],
  template: `<button type="button" class="elsewhere">Elsewhere</button>
    <app-cast-photo [name]="name" [profilePath]="path()" [open]="open()" (openChange)="open.set($event)" />`,
})
class Host {
  readonly name = 'Al Pacino';
  readonly path = signal<string | null>('/pacino.jpg');
  readonly open = signal(false);
}

describe('CastPhotoComponent', () => {
  let fixture: ComponentFixture<Host>;
  let phone: BehaviorSubject<BreakpointState>;

  async function render(atPhoneWidth = false) {
    phone = new BehaviorSubject<BreakpointState>({ matches: atPhoneWidth, breakpoints: {} });
    TestBed.configureTestingModule({
      providers: [{ provide: BreakpointObserver, useValue: { observe: () => phone.asObservable() } }],
    });
    fixture = TestBed.createComponent(Host);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
  }

  afterEach(() => (fixture.nativeElement as HTMLElement).remove());

  const el = () => fixture.nativeElement as HTMLElement;
  const button = () => el().querySelector('.photo-button') as HTMLButtonElement;
  const img = () => el().querySelector('img') as HTMLImageElement | null;
  const stable = () => fixture.whenStable();
  const escape = () => {
    const event = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    document.activeElement!.dispatchEvent(event);
    return event;
  };

  it('is an icon button named after the actor, with no image before the click', async () => {
    await render();
    expect(button().getAttribute('aria-label')).toBe('Show photo of Al Pacino');
    expect(button().getAttribute('aria-expanded')).toBe('false');
    expect(img()).toBeNull();
  });

  it("a click shows TMDB's w185 photo in greyscale without a referrer; a second click closes it", async () => {
    await render();
    button().click();
    await stable();
    expect(button().getAttribute('aria-expanded')).toBe('true');
    expect(el().querySelector('.photo-popover')).not.toBeNull();
    expect(img()!.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w185/pacino.jpg');
    expect(img()!.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(img()!.alt).toBe('Al Pacino');
    expect(img()!.classList).toContain('photo');
    button().click();
    await stable();
    expect(button().getAttribute('aria-expanded')).toBe('false');
    expect(img()).toBeNull();
  });

  it('Escape closes the popover, goes no further and puts the focus back on the button', async () => {
    await render();
    button().click();
    await stable();
    (el().querySelector('.elsewhere') as HTMLButtonElement).focus();
    const outer = vi.fn();
    document.body.addEventListener('keydown', outer);
    try {
      expect(escape().defaultPrevented).toBe(true);
      await stable();
      expect(img()).toBeNull();
      expect(outer).not.toHaveBeenCalled();
      expect(document.activeElement).toBe(button());
    } finally {
      document.body.removeEventListener('keydown', outer);
    }
  });

  it('a press elsewhere closes the popover', async () => {
    await render();
    button().click();
    await stable();
    el().querySelector('.photo-popover')!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    await stable();
    expect(img()).not.toBeNull();
    el().querySelector('.elsewhere')!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    await stable();
    expect(img()).toBeNull();
  });

  it('the popover opens above the button when there is no room below, inside the window', async () => {
    await render();
    const host = el().querySelector('app-cast-photo') as HTMLElement;
    const rect = { top: window.innerHeight - 40, bottom: window.innerHeight - 12, left: 50, right: 78, width: 28, height: 28 };
    host.getBoundingClientRect = () => rect as DOMRect;
    button().click();
    await stable();
    const popover = el().querySelector('.photo-popover') as HTMLElement;
    const top = parseFloat(popover.style.top);
    expect(top).toBeLessThan(rect.top);
    expect(top).toBeGreaterThanOrEqual(8);
    expect(parseFloat(popover.style.left)).toBe(50);
  });

  it('the popover opens below the button when there is room', async () => {
    await render();
    const host = el().querySelector('app-cast-photo') as HTMLElement;
    host.getBoundingClientRect = () => ({ top: 20, bottom: 48, left: 30, right: 58, width: 28, height: 28 }) as DOMRect;
    button().click();
    await stable();
    expect(parseFloat((el().querySelector('.photo-popover') as HTMLElement).style.top)).toBe(52);
  });

  it('scrolling closes the popover (it is fixed to the window and cannot follow its button)', async () => {
    await render();
    button().click();
    await stable();
    expect(img()).not.toBeNull();
    document.dispatchEvent(new Event('scroll'));
    await stable();
    expect(img()).toBeNull();
  });

  it('a photo that fails to load shows "No photo"', async () => {
    await render();
    button().click();
    await stable();
    img()!.dispatchEvent(new Event('error'));
    await stable();
    expect(img()).toBeNull();
    expect(el().querySelector('.photo-popover')?.textContent).toContain('No photo');
  });

  it('without a profile path there is no button, only an empty slot', async () => {
    await render();
    fixture.componentInstance.path.set(null);
    await stable();
    expect(button()).toBeNull();
    expect(el().querySelector('.photo-slot')).not.toBeNull();
  });

  describe('at phone width', () => {
    it('opens a modal overlay over a backdrop; the focus moves to the ×, which closes it', async () => {
      await render(true);
      button().click();
      await stable();
      expect(el().querySelector('.photo-popover')).toBeNull();
      const overlay = el().querySelector('.photo-overlay')!;
      expect(overlay.getAttribute('role')).toBe('dialog');
      expect(overlay.getAttribute('aria-modal')).toBe('true');
      expect(el().querySelector('.photo-backdrop')).not.toBeNull();
      expect(img()!.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w185/pacino.jpg');
      const close = el().querySelector('.photo-close') as HTMLButtonElement;
      expect(close.getAttribute('aria-label')).toBe('Close photo');
      expect(document.activeElement).toBe(close);
      close.click();
      await stable();
      expect(el().querySelector('.photo-overlay')).toBeNull();
      expect(document.activeElement).toBe(button());
    });

    it('a click on the backdrop closes it, the focus back on the button', async () => {
      await render(true);
      button().click();
      await stable();
      (el().querySelector('.photo-backdrop') as HTMLElement).click();
      await stable();
      expect(el().querySelector('.photo-overlay')).toBeNull();
      expect(document.activeElement).toBe(button());
    });

    it('Escape closes it, the focus back on the button', async () => {
      await render(true);
      button().click();
      await stable();
      escape();
      await stable();
      expect(el().querySelector('.photo-overlay')).toBeNull();
      expect(document.activeElement).toBe(button());
    });
  });
});
