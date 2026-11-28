import { ComponentFixture, TestBed } from '@angular/core/testing';

import { AddChoiceComponent } from './add-choice.component';

describe('AddChoiceComponent', () => {
  let fixture: ComponentFixture<AddChoiceComponent>;

  const el = () => fixture.nativeElement as HTMLElement;
  const texts = (selector: string) => [...el().querySelectorAll(selector)].map((n) => n.textContent?.trim());

  beforeEach(async () => {
    fixture = TestBed.createComponent(AddChoiceComponent);
    await fixture.whenStable();
  });

  it('shows the three choices, each with one line of explanation and a decorative icon', () => {
    expect(texts('.choice .choice-name')).toEqual(['One entry', 'Several entries', 'A collection']);
    expect(texts('.choice .choice-hint')).toEqual([
      'A movie or series.',
      'Movies or series one after another.',
      'Group entries and collections.',
    ]);
    expect([...el().querySelectorAll('.choice mat-icon')].map((i) => i.getAttribute('aria-hidden'))).toEqual([
      'true',
      'true',
      'true',
    ]);
    expect([...el().querySelectorAll('button.choice')].map((b) => b.getAttribute('type'))).toEqual([
      'button',
      'button',
      'button',
    ]);
  });

  it('emits the choice of the button clicked, and only that one', () => {
    const emitted: string[] = [];
    fixture.componentInstance.oneChosen.subscribe(() => emitted.push('one'));
    fixture.componentInstance.severalChosen.subscribe(() => emitted.push('several'));
    fixture.componentInstance.collectionChosen.subscribe(() => emitted.push('collection'));
    for (const selector of ['.choice-collection', '.choice-one', '.choice-several']) {
      el().querySelector<HTMLButtonElement>(selector)!.click();
    }
    expect(emitted).toEqual(['collection', 'one', 'several']);
  });
});
