import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CastChoice, TmdbCastMember } from '../../models/cast.model';
import { TEST_CAST, TEST_CAST_ATTACHED } from '../../testing/test-tmdb';
import { CastPickerComponent } from './cast-picker.component';

describe('CastPickerComponent', () => {
  let fixture: ComponentFixture<CastPickerComponent>;
  let emitted: CastChoice[];

  async function render(cast: TmdbCastMember[] = TEST_CAST) {
    fixture = TestBed.createComponent(CastPickerComponent);
    fixture.componentRef.setInput('cast', cast);
    emitted = [];
    fixture.componentInstance.choiceChange.subscribe((c) => emitted.push(c));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const row = (key: string) => cmp()['actors']().flatMap((a) => a.rows).find((r) => r.key === key)!;
  const role = (key: string) => el().querySelector(`[data-role="${key}"]`)!;
  const checked = (key: string) => role(key).querySelector<HTMLInputElement>('.attach input')?.checked;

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
    expect(role('7/0').querySelector('.episodes')?.textContent).toContain('10 episodes');
    expect(role('12446/0').querySelector('.episodes')).toBeNull();
    expect(el().querySelectorAll('.attach input:checked').length).toBe(0);
    expect(el().querySelector('.attached')).toBeNull();
    expect(role('7/0').querySelector<HTMLInputElement>('.voice input')?.checked).toBe(true);
  });

  it('emits the ticked roles with TMDB character, the edited character and the voice flag', async () => {
    await render();
    cmp().setTicked(row('12446/0'), true);
    cmp().setCharacter(row('12446/0'), ' Lionel ');
    cmp().setVoice(row('12446/0'), true);
    cmp().setTicked(row('7/0'), true);
    cmp().setTicked(row('7/0'), false);
    expect(emitted.at(-1)).toEqual({
      addCast: [{ tmdbPersonId: 12446, tmdbCharacter: 'Mandrake', character: 'Lionel', voice: true }],
      removeCast: [],
    });
    // two roles of one actor
    cmp().setTicked(row('12446/1'), true);
    expect(emitted.at(-1)?.addCast.map((p) => p.tmdbCharacter)).toEqual(['Mandrake', 'Dr. Strangelove']);
  });

  it('shows attached roles ticked, and unticking one removes it on save', async () => {
    await render(TEST_CAST_ATTACHED);
    expect(checked('12446/0')).toBe(true);
    expect(checked('12446/1')).toBe(false);
    expect(checked('7/0')).toBe(true);
    expect(role('12446/0').querySelector('.attached')?.textContent).toContain('attached');
    expect(role('12446/0').querySelector<HTMLInputElement>('.character input')?.disabled).toBe(true);
    expect(role('12446/1').querySelector<HTMLInputElement>('.character input')?.disabled).toBe(false);

    cmp().setTicked(row('7/0'), false);
    fixture.detectChanges();
    expect(emitted.at(-1)).toEqual({ addCast: [], removeCast: ['r2', 'r3'] });
    expect(role('7/0').querySelector('.attached')?.textContent).toContain('removed on save');
    // ticked again: nothing changes
    cmp().setTicked(row('7/0'), true);
    expect(emitted.at(-1)).toEqual({ addCast: [], removeCast: [] });
  });

  it('starts over for a new cast', async () => {
    await render();
    cmp().setTicked(row('7/0'), true);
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
