import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { PersonOptionsComponent } from './person-options.component';

describe('PersonOptionsComponent', () => {
  let fixture: ComponentFixture<PersonOptionsComponent>;
  let emitted: object[];

  async function render(person: object) {
    fixture = TestBed.createComponent(PersonOptionsComponent);
    fixture.componentRef.setInput('person', person);
    emitted = [];
    fixture.componentInstance.changed.subscribe((c) => emitted.push(c));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('renders nothing for an actor of a normal response', async () => {
    await render({ id: 'p1', name: 'Peter Sellers' });
    expect(el().textContent?.trim()).toBe('');
    expect(el().querySelector('button, input')).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal stand-in renders nothing whatever it gets', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', hidden: true });
    expect(el().innerHTML.trim()).toBe('');
  });

  it.runIf(FULL_BUILD)('full build: a toggle that starts from the actor and emits the change', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', hidden: true });
    const toggle = el().querySelector('.hide-actor button') as HTMLButtonElement;
    expect(toggle.getAttribute('aria-checked')).toBe('true');
    toggle.click();
    expect(emitted).toEqual([{ hidden: false }]);
  });

  it.runIf(FULL_BUILD)("full build: the toggle is the app's own switch, named by its visible text (review R99)", async () => {
    await render({ id: 'p1', name: 'Peter Sellers', hidden: false });
    const toggle = el().querySelector('app-toggle-switch.hide-actor [role=switch]') as HTMLButtonElement;
    expect(el().querySelector('mat-slide-toggle')).toBeNull();
    expect(toggle.getAttribute('aria-label')).toBe('Hidden');
    expect(toggle.textContent?.trim()).toBe('Hidden');
    expect(toggle.getAttribute('aria-checked')).toBe('false');
  });
});
