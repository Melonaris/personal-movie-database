import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ToggleSwitchComponent } from './toggle-switch.component';

@Component({
  imports: [ToggleSwitchComponent],
  template: `<app-toggle-switch label="Take Title from TMDB" [(checked)]="on" [disabled]="off()">{{ text() }}</app-toggle-switch>`,
})
class Host {
  readonly on = signal(true);
  readonly off = signal(false);
  readonly text = signal('');
}

describe('ToggleSwitchComponent', () => {
  let fixture: ComponentFixture<Host>;
  const button = () => (fixture.nativeElement as HTMLElement).querySelector('button') as HTMLButtonElement;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  it('is a switch named by its label, its state in aria-checked', () => {
    expect(button().getAttribute('role')).toBe('switch');
    expect(button().getAttribute('aria-label')).toBe('Take Title from TMDB');
    expect(button().getAttribute('aria-checked')).toBe('true');
    expect(button().type).toBe('button');
  });

  it('a click switches it, two-way', async () => {
    button().click();
    await fixture.whenStable();
    expect(fixture.componentInstance.on()).toBe(false);
    expect(button().getAttribute('aria-checked')).toBe('false');
    fixture.componentInstance.on.set(true);
    await fixture.whenStable();
    expect(button().getAttribute('aria-checked')).toBe('true');
  });

  it('a disabled switch does not change', async () => {
    fixture.componentInstance.off.set(true);
    await fixture.whenStable();
    expect(button().disabled).toBe(true);
    button().click();
    await fixture.whenStable();
    expect(fixture.componentInstance.on()).toBe(true);
  });

  it('shows optional text next to the track', async () => {
    fixture.componentInstance.text.set('Take');
    await fixture.whenStable();
    expect(button().querySelector('.text')?.textContent?.trim()).toBe('Take');
  });
});
