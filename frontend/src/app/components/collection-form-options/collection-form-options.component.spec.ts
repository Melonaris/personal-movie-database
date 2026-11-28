import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionFormOptionsComponent } from './collection-form-options.component';

describe('CollectionFormOptionsComponent', () => {
  let fixture: ComponentFixture<CollectionFormOptionsComponent>;
  let changes: Record<string, unknown>[];

  async function render(preset: unknown = null, locked = false) {
    fixture = TestBed.createComponent(CollectionFormOptionsComponent);
    fixture.componentRef.setInput('preset', preset);
    fixture.componentRef.setInput('locked', locked);
    changes = [];
    fixture.componentInstance.changed.subscribe((c) => changes.push(c));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const toggle = () => el().querySelector('.hide-toggle [role=switch]') as HTMLButtonElement | null;

  it.runIf(!FULL_BUILD)('the normal build renders nothing, whatever the preset', async () => {
    await render({ id: 'p', name: 'Marvel', hidden: true }, true);
    expect(el().innerHTML).toBe('');
    expect(changes).toEqual([]);
  });

  it.runIf(FULL_BUILD)('the full build: a Hidden switch, off for a new top-level collection, that emits the property', async () => {
    await render();
    expect(toggle()?.textContent?.trim()).toBe('Hidden');
    expect(toggle()?.getAttribute('aria-checked')).toBe('false');
    toggle()!.click();
    await fixture.whenStable();
    expect(toggle()?.getAttribute('aria-checked')).toBe('true');
    toggle()!.click();
    expect(changes).toEqual([{ hidden: true }, {}]);
  });

  it.runIf(FULL_BUILD)('a sub-collection starts from its parent and the switch is locked', async () => {
    await render({ id: 'p', name: 'Late night', hidden: true }, true);
    expect(toggle()?.getAttribute('aria-checked')).toBe('true');
    expect(toggle()?.disabled).toBe(true);
    expect(el().querySelector('.note')?.textContent).toContain('Same as');
    await render({ id: 'p', name: 'Comfort', hidden: false }, true);
    expect(toggle()?.getAttribute('aria-checked')).toBe('false');
    expect(toggle()?.disabled).toBe(true);
  });
});
