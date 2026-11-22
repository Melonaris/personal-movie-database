import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';
import { Person } from '../../models/cast.model';
import { SuggestionPictureComponent } from './suggestion-picture.component';

/** A row stand-in: the clicks and keys that reach it would select the suggestion. */
@Component({
  imports: [SuggestionPictureComponent],
  template: `<div class="row" (click)="rowClicks = rowClicks + 1" (keydown)="rowKeys = rowKeys + 1">
    <app-suggestion-picture [person]="person()" [open]="open()" (toggled)="toggles = toggles + 1" />
  </div>`,
})
class Host {
  readonly person = signal<Person>({ id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/a.jpg' });
  readonly open = signal(false);
  rowClicks = 0;
  rowKeys = 0;
  toggles = 0;
}

describe('SuggestionPictureComponent (review R55b: picture on request)', () => {
  let fixture: ComponentFixture<Host>;

  async function render(person?: Person) {
    fixture = TestBed.createComponent(Host);
    if (person) fixture.componentInstance.person.set(person);
    await fixture.whenStable();
  }

  const host = () => fixture.componentInstance;
  const el = () => fixture.nativeElement as HTMLElement;
  const button = () => el().querySelector('button.suggestion-picture-button') as HTMLButtonElement | null;
  const tooltip = (selector: string) =>
    fixture.debugElement.query(By.css(selector)).injector.get(MatTooltip).message;

  it('with a picture URL: an image icon, "Click to open image", and no image in the page yet', async () => {
    await render();
    expect(button()?.querySelector('mat-icon')?.textContent?.trim()).toBe('image');
    expect(tooltip('button.suggestion-picture-button')).toBe('Click to open image');
    expect(button()?.getAttribute('aria-expanded')).toBe('false');
    expect(el().querySelector('img')).toBeNull();
    expect(el().querySelector('.suggestion-no-picture')).toBeNull();
  });

  it('without a picture URL: the struck-through icon, "No image available", not clickable', async () => {
    await render({ id: 'p2', name: 'No Picture' });
    expect(button()).toBeNull();
    const icon = el().querySelector('.suggestion-no-picture') as HTMLElement;
    expect(icon.querySelector('mat-icon')?.textContent?.trim()).toBe('hide_image');
    expect(tooltip('.suggestion-no-picture')).toBe('No image available');
    icon.click();
    await fixture.whenStable();
    expect(host().toggles).toBe(0);
    expect(host().rowClicks).toBe(0);
    expect(el().querySelector('img')).toBeNull();
  });

  it('a click toggles without reaching the row (no selection); the mouse leaves the focus where it was', async () => {
    await render();
    const down = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    button()!.dispatchEvent(down);
    expect(down.defaultPrevented).toBe(true);
    button()!.click();
    expect(host().toggles).toBe(1);
    expect(host().rowClicks).toBe(0);
  });

  it('open: the thumbnail of this actor only, without a referrer; clicking it does not select either', async () => {
    await render();
    host().open.set(true);
    await fixture.whenStable();
    const imgs = el().querySelectorAll('img');
    expect(imgs.length).toBe(1);
    expect(imgs[0].getAttribute('src')).toBe('https://example.org/a.jpg');
    expect(imgs[0].getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(imgs[0].getAttribute('alt')).toBe('Peter Sellers');
    expect(button()?.getAttribute('aria-expanded')).toBe('true');
    expect(el().querySelector('.suggestion-thumbnail button')).toBeNull();
    imgs[0].click();
    expect(host().rowClicks).toBe(0);
  });

  it('a picture that does not load falls back to the stand-in graphic', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/broken.jpg' });
    host().open.set(true);
    await fixture.whenStable();
    el().querySelector('img')!.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(el().querySelector('img')).toBeNull();
    const standIn = el().querySelector('.suggestion-thumbnail .stand-in') as HTMLElement;
    expect(standIn).not.toBeNull();
    expect(standIn.tagName).not.toBe('BUTTON');
  });

  it('Enter and Space on the icon never reach the row (they click the icon, not the suggestion)', async () => {
    await render();
    for (const key of ['Enter', ' ']) {
      button()!.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    }
    expect(host().rowKeys).toBe(0);
  });

  it('Escape on the icon closes its open thumbnail and stays there', async () => {
    await render();
    host().open.set(true);
    await fixture.whenStable();
    const escape = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    button()!.dispatchEvent(escape);
    expect(host().toggles).toBe(1);
    expect(host().rowKeys).toBe(0);
    expect(escape.defaultPrevented).toBe(true);
  });
});
