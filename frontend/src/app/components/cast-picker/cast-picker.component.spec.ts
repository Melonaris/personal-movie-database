import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CastPick } from '../../models/cast.model';
import { TEST_CAST } from '../../testing/test-tmdb';
import { CastPickerComponent } from './cast-picker.component';

describe('CastPickerComponent', () => {
  let fixture: ComponentFixture<CastPickerComponent>;
  let emitted: CastPick[][];

  async function render(attached: string[] = []) {
    fixture = TestBed.createComponent(CastPickerComponent);
    fixture.componentRef.setInput('cast', TEST_CAST);
    fixture.componentRef.setInput('attached', attached);
    emitted = [];
    fixture.componentInstance.picksChange.subscribe((p) => emitted.push(p));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const row = (key: string) => cmp()['actors']().flatMap((a) => a.rows).find((r) => r.key === key)!;

  it('lists every role of every actor with TMDB character, voice and episodes, nothing ticked', async () => {
    await render();
    expect(Array.from(el().querySelectorAll('.actor-name')).map((n) => n.textContent?.trim())).toEqual([
      'Peter Sellers',
      'Elijah Wood',
      'Nobody',
    ]);
    expect(el().querySelectorAll('[data-role]').length).toBe(4);
    const inputs = Array.from(el().querySelectorAll<HTMLInputElement>('.character input')).map((i) => i.value);
    expect(inputs).toEqual(['Mandrake', 'Dr. Strangelove', 'Wirt', '']);
    expect(el().querySelector('[data-role="c2"] .episodes')?.textContent).toContain('10 episodes');
    expect(el().querySelector('[data-role="c1#1"] .episodes')).toBeNull();
    expect(el().querySelectorAll('.attach input:checked').length).toBe(0);
    expect(el().querySelector<HTMLInputElement>('[data-role="c2"] .voice input')?.checked).toBe(true);
  });

  it('emits the ticked roles with the edited character and voice flag', async () => {
    await render();
    cmp().setTicked(row('c1#1'), true);
    cmp().setCharacter(row('c1#1'), ' Lionel ');
    cmp().setVoice(row('c1#1'), true);
    cmp().setTicked(row('c2'), true);
    cmp().setTicked(row('c2'), false);
    expect(emitted.at(-1)).toEqual([{ tmdbRoleKey: 'c1#1', character: 'Lionel', voice: true }]);
    // two roles of one actor
    cmp().setTicked(row('c1#2'), true);
    expect(emitted.at(-1)?.map((p) => p.tmdbRoleKey)).toEqual(['c1#1', 'c1#2']);
  });

  it('shows attached roles without a checkbox and never sends them', async () => {
    await render(['c1#2']);
    expect(el().querySelector('[data-role="c1#2"] .attached')?.textContent).toContain('attached');
    expect(el().querySelector('[data-role="c1#2"] .attach')).toBeNull();
    cmp().setTicked(row('c1#2'), true);
    expect(emitted.at(-1)).toEqual([]);
  });

  it('starts over for a new cast', async () => {
    await render();
    cmp().setTicked(row('c2'), true);
    fixture.componentRef.setInput('cast', [...TEST_CAST]);
    fixture.detectChanges();
    expect(el().querySelectorAll('.attach input:checked').length).toBe(0);
  });

  it('says when TMDB has no cast', async () => {
    fixture = TestBed.createComponent(CastPickerComponent);
    fixture.detectChanges();
    expect(el().textContent).toContain('TMDB has no cast');
  });
});
