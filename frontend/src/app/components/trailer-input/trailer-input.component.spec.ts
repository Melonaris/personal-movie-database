import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldValue } from '../../models/field.model';
import { TRAILER } from '../../testing/test-fields';
import { MISSING, UNKNOWN, known } from '../../utils/field-values';
import { TrailerInputComponent } from './trailer-input.component';

describe('TrailerInputComponent', () => {
  let fixture: ComponentFixture<TrailerInputComponent>;
  let values: FieldValue[];
  let previews: string[];

  async function render(value: FieldValue = MISSING) {
    fixture = TestBed.createComponent(TrailerInputComponent);
    fixture.componentRef.setInput('field', TRAILER);
    fixture.componentRef.setInput('value', value);
    values = [];
    previews = [];
    fixture.componentInstance.value.subscribe((v) => values.push(v));
    fixture.componentInstance.preview.subscribe((k) => previews.push(k));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const input = () => el().querySelector('input') as HTMLInputElement;
  const button = () => el().querySelector('button.preview') as HTMLButtonElement;

  async function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('shows a stored key as its watch link', async () => {
    await render(known('dQw4w9WgXcQ'));
    expect(input().value).toBe('https://www.youtube.com/watch?v=dQw4w9WgXcQ');
    expect(button().disabled).toBe(false);
  });

  it('an accepted link is KNOWN as its key and keeps the text as typed', async () => {
    await render();
    await type('https://youtu.be/dQw4w9WgXcQ?t=3');
    expect(values.at(-1)).toEqual(known('dQw4w9WgXcQ'));
    expect(input().value).toBe('https://youtu.be/dQw4w9WgXcQ?t=3');
    expect(el().querySelector('.link-error')).toBeNull();
  });

  it('anything else stays as typed, shows the error and disables Preview', async () => {
    await render();
    await type('https://vimeo.com/1');
    expect(values.at(-1)).toEqual(known('https://vimeo.com/1'));
    expect(el().querySelector('.link-error')?.textContent).toContain(
      'Not a YouTube or Dailymotion video link',
    );
    expect(button().disabled).toBe(true);
  });

  it('a Dailymotion link is KNOWN as its stored key, enables Preview and Preview emits the key (step 29)', async () => {
    await render();
    await type('https://www.dailymotion.com/video/x8abc12');
    expect(values.at(-1)).toEqual(known('dailymotion:x8abc12'));
    expect(el().querySelector('.link-error')).toBeNull();
    expect(button().disabled).toBe(false);
    button().click();
    expect(previews).toEqual(['dailymotion:x8abc12']);
  });

  it('a stored Dailymotion key shows as its watch link', async () => {
    await render(known('dailymotion:k8abc12'));
    expect(input().value).toBe('https://www.dailymotion.com/video/k8abc12');
    expect(button().disabled).toBe(false);
  });

  it('a bare Dailymotion id is no link, and the hint names both sites', async () => {
    await render();
    expect(el().querySelector('.hint')?.textContent).toContain('A YouTube or Dailymotion link');
    await type('x8abc12');
    expect(el().querySelector('.link-error')?.textContent).toContain(
      'Not a YouTube or Dailymotion video link',
    );
    expect(button().disabled).toBe(true);
  });

  it('empty is MISSING and Preview is disabled', async () => {
    await render(known('dQw4w9WgXcQ'));
    await type('  ');
    expect(values.at(-1)).toEqual(MISSING);
    expect(button().disabled).toBe(true);
    expect(el().querySelector('.link-error')).toBeNull();
  });

  it('Preview emits the key of the text as typed, without saving', async () => {
    await render();
    await type('youtube.com/shorts/a-b_c-d_e-f');
    button().click();
    expect(previews).toEqual(['a-b_c-d_e-f']);
  });

  it('follows a value set from outside', async () => {
    await render(known('dQw4w9WgXcQ'));
    fixture.componentRef.setInput('value', MISSING);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(input().value).toBe('');
  });
  describe('the Check step (step 18.9)', () => {
    const tick = () => el().querySelector('.unknown-toggle input') as HTMLInputElement | null;

    it('has no Unknown tick unless offered', async () => {
      await render();
      expect(tick()).toBeNull();
      expect(el().querySelector('mat-form-field')).toBeNull();
    });

    it('offered, ticking Unknown clears and disables the input, which shows "Unknown"', async () => {
      await render(known('dQw4w9WgXcQ'));
      fixture.componentRef.setInput('offerUnknown', true);
      fixture.detectChanges();
      tick()!.click();
      fixture.detectChanges();
      await fixture.whenStable();
      expect(values.at(-1)).toEqual(UNKNOWN);
      expect(input().disabled).toBe(true);
      expect(input().value).toBe('');
      expect(input().placeholder).toBe('Unknown');
      tick()!.click();
      fixture.detectChanges();
      expect(values.at(-1)).toEqual(MISSING);
      expect(input().disabled).toBe(false);
    });

    it('the Unknown tick is named with its field for screen readers (review R83)', async () => {
      await render();
      fixture.componentRef.setInput('offerUnknown', true);
      fixture.detectChanges();
      const label = tick()!.closest('label')!;
      expect(label.textContent?.replace(/\s+/g, ' ').trim()).toBe('Unknown ' + TRAILER.label);
      expect(label.querySelector('.sr-only')?.textContent?.trim()).toBe(TRAILER.label);
    });

    it("taken: TMDB's link flat and read-only in the same input, Preview plays it, the tick invisible", async () => {
      await render(known('14oNcFxiVaQ'));
      fixture.componentRef.setInput('offerUnknown', true);
      fixture.componentRef.setInput('taken', true);
      fixture.detectChanges();
      const before = input();
      expect(before.readOnly).toBe(true);
      expect(before.classList).toContain('flat');
      expect(before.value).toBe('https://www.youtube.com/watch?v=14oNcFxiVaQ');
      expect(el().querySelector('.unknown-toggle')?.classList).toContain('reserved');
      button().click();
      expect(previews).toEqual(['14oNcFxiVaQ']);
      fixture.componentRef.setInput('taken', false);
      fixture.componentRef.setInput('value', MISSING);
      fixture.componentRef.setInput('placeholder', 'https://www.youtube.com/watch?v=14oNcFxiVaQ');
      fixture.detectChanges();
      await fixture.whenStable();
      expect(input()).toBe(before);
      expect(before.readOnly).toBe(false);
      expect(before.value).toBe('');
      expect(before.placeholder).toBe('https://www.youtube.com/watch?v=14oNcFxiVaQ');
    });
  });
});
