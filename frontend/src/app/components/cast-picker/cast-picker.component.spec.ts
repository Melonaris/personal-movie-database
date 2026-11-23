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
    const inputs = Array.from(el().querySelectorAll<HTMLInputElement>('.character textarea')).map((i) => i.value);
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
    expect(role('12446/0').querySelector<HTMLInputElement>('.character textarea')?.disabled).toBe(true);
    expect(role('12446/1').querySelector<HTMLInputElement>('.character textarea')?.disabled).toBe(false);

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

  describe('the Check step (step 18.9)', () => {
    const LONG = 'Lieutenant Vincent Hanna, Robbery-Homicide Division, Los Angeles Police Department';
    const withPhotos: TmdbCastMember[] = [
      { tmdbPersonId: 1158, name: 'Al Pacino', profilePath: '/pacino.jpg', roles: [{ character: LONG, voice: false }] },
      { tmdbPersonId: 380, name: 'Robert De Niro', profilePath: '/deniro.jpg', roles: [{ character: 'Neil', voice: false }] },
      { tmdbPersonId: 7, name: 'No Photo', roles: [{ character: 'Extra', voice: false }] },
    ];

    async function renderCheck() {
      await render(withPhotos);
      fixture.componentRef.setInput('columns', true);
      fixture.componentRef.setInput('photos', true);
      fixture.detectChanges();
      await fixture.whenStable();
    }

    const photoButton = (id: number) =>
      el().querySelector(`[data-actor="${id}"] .photo-button`) as HTMLButtonElement | null;

    it('lists in columns; every role text in full, nothing truncated', async () => {
      await renderCheck();
      expect(el().querySelector('.cast-picker')?.classList).toContain('columns');
      const text = el().querySelector('[data-actor="1158"] .character textarea') as HTMLTextAreaElement;
      expect(text.value).toBe(LONG);
      expect(text.getAttribute('maxlength')).toBe('200');
      expect(text.getAttribute('placeholder')).toBe('Character');
      expect(text.getAttribute('aria-label')).toBe('Character of Al Pacino');
      for (const node of el().querySelectorAll<HTMLElement>('.cast-picker *')) {
        expect(getComputedStyle(node).textOverflow).not.toBe('ellipsis');
        expect(node.getAttribute('class') ?? '').not.toMatch(/ellipsis|truncat|clip/);
      }
      expect(el().querySelector('app-clipped-text')).toBeNull();
    });

    it('a line break never gets into the character', async () => {
      await renderCheck();
      const text = el().querySelector('[data-actor="380"] .character textarea') as HTMLTextAreaElement;
      text.value = 'Neil\nMcCauley';
      text.dispatchEvent(new Event('input'));
      cmp().setTicked(row('380/0'), true);
      expect(emitted.at(-1)?.addCast[0].character).toBe('Neil McCauley');
    });

    it('a photo button per actor with a profile path, an empty slot without; one photo open at a time', async () => {
      await renderCheck();
      expect(photoButton(1158)?.getAttribute('aria-label')).toBe('Show photo of Al Pacino');
      expect(photoButton(7)).toBeNull();
      expect(el().querySelector('[data-actor="7"] .photo-slot')).not.toBeNull();
      expect(el().querySelector('img')).toBeNull();
      photoButton(1158)!.click();
      await fixture.whenStable();
      expect(el().querySelectorAll('img').length).toBe(1);
      photoButton(380)!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
      photoButton(380)!.click();
      await fixture.whenStable();
      expect(photoButton(1158)!.getAttribute('aria-expanded')).toBe('false');
      expect(photoButton(380)!.getAttribute('aria-expanded')).toBe('true');
      expect([...el().querySelectorAll('img')].map((i) => i.getAttribute('src'))).toEqual([
        'https://image.tmdb.org/t/p/w185/deniro.jpg',
      ]);
    });

    it('the comparison screen (no columns, no photos) has no photo buttons', async () => {
      await render(withPhotos);
      expect(el().querySelector('.cast-picker')?.classList).not.toContain('columns');
      expect(el().querySelector('app-cast-photo')).toBeNull();
    });
  });

  it('says when TMDB has no cast', async () => {
    fixture = TestBed.createComponent(CastPickerComponent);
    fixture.detectChanges();
    expect(el().textContent).toContain('TMDB has no cast');
  });
});
