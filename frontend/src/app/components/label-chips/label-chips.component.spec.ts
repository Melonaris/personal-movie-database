import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { TAGS } from '../../testing/test-fields';
import { MISSING, known } from '../../utils/field-values';
import { LabelChipsComponent } from './label-chips.component';

@Component({
  imports: [LabelChipsComponent],
  template: `<app-label-chips
    [field]="field"
    [(value)]="value"
    [labels]="labels()"
    [suggestions]="suggestions()"
    (search)="searched.set($event)"
  />`,
})
class Host {
  readonly field = TAGS;
  readonly value = signal<FieldValue>(MISSING);
  readonly labels = signal<Label[]>([]);
  readonly suggestions = signal<Label[]>([]);
  readonly searched = signal<string | null>(null);
}

describe('LabelChipsComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const chips = () => fixture.debugElement.children[0].componentInstance as LabelChipsComponent;
  const el = () => fixture.nativeElement as HTMLElement;

  it('adds and removes names; empty is MISSING', async () => {
    chips().add(' comfort watch ');
    chips().add('rainy day');
    chips().add('rainy day');
    expect(fixture.componentInstance.value()).toEqual(known(['comfort watch', 'rainy day']));
    chips().remove('comfort watch');
    chips().remove('rainy day');
    expect(fixture.componentInstance.value()).toEqual(MISSING);
  });

  it.runIf(FULL_BUILD)('marks hidden labels only when the label says so (full mode)', async () => {
    fixture.componentInstance.value.set(known(['crime', 'secret']));
    fixture.componentInstance.labels.set([
      { id: '1', name: 'crime' },
      { id: '2', name: 'secret', hidden: true } as Label,
    ]);
    await fixture.whenStable();
    expect(el().querySelector('[data-name=secret] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-name=crime] .hidden-icon')).toBeNull();
  });

  it('emits the typed text for suggestions instead of calling the API itself', async () => {
    const input = el().querySelector('input') as HTMLInputElement;
    input.value = 'com';
    input.dispatchEvent(new Event('input'));
    await vi.waitFor(() => expect(fixture.componentInstance.searched()).toBe('com'));
  });
  describe('plain chips with a suggestion list (step 18.9)', () => {
    const input = () => el().querySelector('input.chip-input') as HTMLInputElement;
    const list = () => el().querySelector('[role=listbox]');
    const options = () => [...el().querySelectorAll('[role=option]')].map((o) => o.textContent?.trim());
    const key = (k: string) => {
      const event = new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true });
      input().dispatchEvent(event);
      return event;
    };

    async function typeAndSuggest(text: string, suggestions: Label[]) {
      input().value = text;
      input().dispatchEvent(new Event('input'));
      fixture.componentInstance.suggestions.set(suggestions);
      await fixture.whenStable();
    }

    it('has no Material form field, chips or autocomplete; the input is a combobox', async () => {
      expect(el().querySelector('mat-form-field, mat-chip-grid, mat-autocomplete')).toBeNull();
      expect(input().getAttribute('role')).toBe('combobox');
      expect(input().getAttribute('aria-expanded')).toBe('false');
      // review R87: no IDREF to a list that is not in the DOM
      expect(input().hasAttribute('aria-controls')).toBe(false);
    });

    it('shows the suggestions while typing, without the chosen ones (ignoring case)', async () => {
      fixture.componentInstance.value.set(known(['Crime']));
      await typeAndSuggest('cr', [
        { id: '1', name: 'crime' },
        { id: '2', name: 'Crimea' },
      ]);
      expect(input().getAttribute('aria-expanded')).toBe('true');
      const list = el().querySelector('[role=listbox]')!;
      expect(input().getAttribute('aria-controls')).toBe(list.id);
      expect(options()).toEqual(['Crimea']);
    });

    it('the arrow keys highlight a suggestion and Enter adds it', async () => {
      await typeAndSuggest('dr', [
        { id: '1', name: 'Drama' },
        { id: '2', name: 'Dream' },
      ]);
      key('ArrowDown');
      key('ArrowDown');
      await fixture.whenStable();
      expect(input().getAttribute('aria-activedescendant')).toBe(el().querySelectorAll('[role=option]')[1].id);
      expect(key('Enter').defaultPrevented).toBe(true);
      await fixture.whenStable();
      expect(fixture.componentInstance.value()).toEqual(known(['Dream']));
      expect(list()).toBeNull();
      expect(input().value).toBe('');
    });

    it('Enter adds the typed name; a click on a suggestion adds that one', async () => {
      await typeAndSuggest('Heist', [{ id: '1', name: 'Heist movie' }]);
      key('Enter');
      await fixture.whenStable();
      expect(fixture.componentInstance.value()).toEqual(known(['Heist']));
      await typeAndSuggest('he', [{ id: '1', name: 'Heist movie' }]);
      (el().querySelector('[role=option]') as HTMLElement).click();
      await fixture.whenStable();
      expect(fixture.componentInstance.value()).toEqual(known(['Heist', 'Heist movie']));
    });

    it('the list closes on Escape, which goes no further', async () => {
      await typeAndSuggest('dr', [{ id: '1', name: 'Drama' }]);
      expect(list()).not.toBeNull();
      const outer = vi.fn();
      el().addEventListener('keydown', outer);
      key('Escape');
      await fixture.whenStable();
      expect(list()).toBeNull();
      expect(outer).not.toHaveBeenCalled();
      // closed, Escape is not the list's any more (the dialog may close)
      key('Escape');
      expect(outer).toHaveBeenCalledTimes(1);
    });

    it('the list closes when the input loses the focus', async () => {
      await typeAndSuggest('dr', [{ id: '1', name: 'Drama' }]);
      input().dispatchEvent(new Event('blur'));
      await fixture.whenStable();
      expect(list()).toBeNull();
    });

    it('the list closes on a press elsewhere, not on a press on a suggestion', async () => {
      await typeAndSuggest('dr', [{ id: '1', name: 'Drama' }]);
      el().querySelector('[role=option]')!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
      await fixture.whenStable();
      expect(list()).not.toBeNull();
      document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }));
      await fixture.whenStable();
      expect(list()).toBeNull();
    });

    it('Backspace in the empty input removes the last chip', async () => {
      fixture.componentInstance.value.set(known(['Action', 'Crime']));
      await fixture.whenStable();
      expect(key('Backspace').defaultPrevented).toBe(true);
      await fixture.whenStable();
      expect(fixture.componentInstance.value()).toEqual(known(['Action']));
      input().value = 'x';
      input().dispatchEvent(new Event('input'));
      expect(key('Backspace').defaultPrevented).toBe(false);
      expect(fixture.componentInstance.value()).toEqual(known(['Action']));
    });

    it('a chip is removed by its button', async () => {
      fixture.componentInstance.value.set(known(['Action', 'Crime']));
      await fixture.whenStable();
      const remove = el().querySelector('[data-name=Action] .chip-remove') as HTMLButtonElement;
      expect(remove.getAttribute('aria-label')).toBe('Remove Action');
      remove.click();
      await fixture.whenStable();
      expect(fixture.componentInstance.value()).toEqual(known(['Crime']));
    });
  });
});


describe('LabelChipsComponent: reorderable (step 20, directors and creators)', () => {
  @Component({
    imports: [LabelChipsComponent],
    template: `<app-label-chips [field]="field" [(value)]="value" [reorderable]="reorderable()" />`,
  })
  class ReorderHost {
    readonly field = TAGS;
    readonly value = signal<FieldValue>(known(['A', 'B', 'C']));
    readonly reorderable = signal(true);
  }

  let fixture: ComponentFixture<ReorderHost>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(ReorderHost);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const button = (name: string, which: 'earlier' | 'later') =>
    el().querySelector(`[data-name="${name}"] .chip-${which}`) as HTMLButtonElement;

  it('moves a name earlier or later; the ends cannot move further', async () => {
    expect(button('A', 'earlier').disabled).toBe(true);
    expect(button('C', 'later').disabled).toBe(true);
    expect(button('B', 'earlier').getAttribute('aria-label')).toBe('Move B earlier');
    button('C', 'earlier').click();
    await fixture.whenStable();
    expect(fixture.componentInstance.value()).toEqual(known(['A', 'C', 'B']));
    button('A', 'later').click();
    await fixture.whenStable();
    expect(fixture.componentInstance.value()).toEqual(known(['C', 'A', 'B']));
  });

  it('has no move buttons when not reorderable or with one name', async () => {
    fixture.componentInstance.reorderable.set(false);
    await fixture.whenStable();
    expect(el().querySelector('.chip-move')).toBeNull();
    fixture.componentInstance.reorderable.set(true);
    fixture.componentInstance.value.set(known(['Only']));
    await fixture.whenStable();
    expect(el().querySelector('.chip-move')).toBeNull();
  });
});

describe('LabelChipsComponent: placeholder (step 20)', () => {
  @Component({
    imports: [LabelChipsComponent],
    template: `<app-label-chips [field]="field" [(value)]="value" placeholder="Lana Wachowski, Lilly Wachowski" />`,
  })
  class PlaceholderHost {
    readonly field = TAGS;
    readonly value = signal<FieldValue>(MISSING);
  }

  it('shows the placeholder only while no name is chosen', async () => {
    const fixture = TestBed.createComponent(PlaceholderHost);
    await fixture.whenStable();
    const input = () => (fixture.nativeElement as HTMLElement).querySelector('.chip-input') as HTMLInputElement;
    expect(input().placeholder).toBe('Lana Wachowski, Lilly Wachowski');
    fixture.componentInstance.value.set(known(['Someone']));
    await fixture.whenStable();
    expect(input().placeholder).toBe('');
  });
});
