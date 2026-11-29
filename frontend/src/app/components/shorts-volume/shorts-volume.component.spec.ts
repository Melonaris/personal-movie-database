import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ShortsVolumeComponent } from './shorts-volume.component';

describe('ShortsVolumeComponent', () => {
  let fixture: ComponentFixture<ShortsVolumeComponent>;
  let out: { toggles: number; changed: number[]; settled: number[] };

  async function render(inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(ShortsVolumeComponent);
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    out = { toggles: 0, changed: [], settled: [] };
    const c = fixture.componentInstance;
    c.toggleMute.subscribe(() => out.toggles++);
    c.volumeChange.subscribe((v) => out.changed.push(v));
    c.volumeSettled.subscribe((v) => out.settled.push(v));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const mute = () => el().querySelector('.mute') as HTMLButtonElement;
  const slider = () => el().querySelector('.slider') as HTMLInputElement;
  const open = () => el().classList.contains('open');

  async function pointer(target: EventTarget, type: string, pointerType = 'mouse', buttons = 0) {
    const event = new MouseEvent(type, { bubbles: type === 'pointerdown' || type === 'pointerup', buttons });
    Object.defineProperty(event, 'pointerType', { value: pointerType });
    target.dispatchEvent(event);
    await fixture.whenStable();
  }

  it('pointing at it opens the slider, leaving closes it; a click mutes', async () => {
    await render({ volume: 70 });
    expect(open()).toBe(false);
    await pointer(el(), 'pointerenter');
    expect(open()).toBe(true);
    expect(slider().value).toBe('70');
    await pointer(mute(), 'pointerdown');
    mute().click();
    expect(out.toggles).toBe(1);
    await pointer(el(), 'pointerleave');
    expect(open()).toBe(false);
  });

  it('muted: pressed, and the slider shows nothing; the volume comes back with the unmute', async () => {
    await render({ volume: 70, muted: true });
    expect(mute().getAttribute('aria-pressed')).toBe('true');
    expect(slider().value).toBe('0');
    fixture.componentRef.setInput('muted', false);
    await fixture.whenStable();
    expect(slider().value).toBe('70');
  });

  it('tells the level while sliding and where it was let go', async () => {
    await render();
    slider().value = '40';
    slider().dispatchEvent(new Event('input'));
    slider().dispatchEvent(new Event('change'));
    expect(out.changed).toEqual([40]);
    expect(out.settled).toEqual([40]);
  });

  it('a slide that leaves it closes it only when let go', async () => {
    await render();
    await pointer(el(), 'pointerenter');
    await pointer(el(), 'pointerleave', 'mouse', 1);
    expect(open()).toBe(true);
    await pointer(document, 'pointerup');
    expect(open()).toBe(false);
  });

  it('on touch the first tap opens it, the next mutes; a tap elsewhere closes it', async () => {
    await render();
    await pointer(mute(), 'pointerdown', 'touch');
    mute().click();
    await fixture.whenStable();
    expect(open()).toBe(true);
    expect(out.toggles).toBe(0);
    await pointer(mute(), 'pointerdown', 'touch');
    mute().click();
    expect(out.toggles).toBe(1);
    await pointer(document.body, 'pointerdown', 'touch');
    expect(open()).toBe(false);
  });

  it('the keyboard opens it by reaching it; Escape closes it first and is then left to the dialog', async () => {
    await render();
    mute().dispatchEvent(new FocusEvent('focusin', { bubbles: true }));
    await fixture.whenStable();
    expect(open()).toBe(true);
    const first = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    slider().dispatchEvent(first);
    await fixture.whenStable();
    expect(first.defaultPrevented).toBe(true);
    expect(open()).toBe(false);
    const second = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    slider().dispatchEvent(second);
    expect(second.defaultPrevented).toBe(false);
  });
});
