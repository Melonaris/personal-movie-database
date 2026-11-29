import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CastRole } from '../../models/cast.model';
import { CastListComponent, RoleEdit } from './cast-list.component';

describe('CastListComponent', () => {
  let fixture: ComponentFixture<CastListComponent>;

  const wood = { id: 'p2', name: 'Elijah Wood', pictureUrl: 'https://example.org/wood.jpg' };
  const roles: CastRole[] = [
    { id: 'r1', person: { id: 'p1', name: 'Peter Sellers' }, character: 'Mandrake', voice: false, order: 0 },
    { id: 'r2', person: wood, character: 'Wirt', voice: true, order: 1, episodeCount: 10 },
    { id: 'r3', person: { id: 'p3', name: 'Nobody' }, voice: false },
  ];

  // Peter Sellers three times, with another actor between the first two (step 31).
  const sellers = { id: 'p1', name: 'Peter Sellers' };
  const grouped: CastRole[] = [
    { id: 'g1', person: sellers, character: 'Mandrake', voice: false, order: 0 },
    { id: 'g2', person: { id: 'p9', name: 'George C. Scott' }, character: 'Turgidson', voice: false, order: 1 },
    { id: 'g3', person: sellers, character: 'Dr. Strangelove', voice: true, order: 2, episodeCount: 3 },
    { id: 'g4', person: sellers, voice: false },
  ];

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter([])] }));

  async function render(list: CastRole[] = roles, fromTmdb = true) {
    fixture = TestBed.createComponent(CastListComponent);
    fixture.componentRef.setInput('roles', list);
    fixture.componentRef.setInput('fromTmdb', fromTmdb);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows picture or stand-in (not changeable here), name, character, voice and episodes per role', async () => {
    await render();
    expect(el().querySelector('[data-role=r1] .stand-in')).not.toBeNull();
    expect(el().querySelector('[data-role=r1] button.stand-in')).toBeNull();
    expect(el().querySelector('[data-role=r2] img')?.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(el().querySelector('[data-role=r2] .name')?.textContent).toContain('Elijah Wood');
    expect(el().querySelector('[data-role=r2] a.person-link')?.getAttribute('href')).toBe('/people/p2');
    expect(el().querySelector('[data-role=r2] .character')?.textContent).toContain('as Wirt');
    expect(el().querySelector('[data-role=r2] .voice-mark')?.textContent).toContain('voice');
    expect(el().querySelector('[data-role=r2] .episodes')?.textContent).toContain('10 episodes');
    expect(el().querySelector('[data-role=r3] .character')).toBeNull();
  });

  it('renders an actor with one role as the plain row: no count, no role lines', async () => {
    await render();
    expect(el().querySelectorAll('li[data-person]').length).toBe(3);
    expect(el().querySelector('[data-person=p1]')?.getAttribute('data-role')).toBe('r1');
    expect(el().querySelector('.role-count')).toBeNull();
    expect(el().querySelector('.role-line')).toBeNull();
    expect(el().querySelector('[data-role=r3] .no-character')).toBeNull();
  });

  it('has no picture actions and no hide toggle on the entry page', async () => {
    await render();
    expect(el().querySelector('.picture-actions')).toBeNull();
    expect(el().querySelector('app-person-options')).toBeNull();
    expect(el().querySelector('.hide-actor')).toBeNull();
  });

  it('edits a role: the character trimmed (blank = none) and the voice flag, which starts as the role has it', async () => {
    await render();
    const edits: RoleEdit[] = [];
    fixture.componentInstance.edited.subscribe((e) => edits.push(e));
    fixture.componentInstance.edit(roles[1]);
    fixture.detectChanges();
    expect(el().querySelector('[data-role=r2] mat-checkbox.voice')).not.toBeNull();
    expect(fixture.componentInstance['draftVoice']()).toBe(true);
    fixture.componentInstance['draftCharacter'].set('   ');
    fixture.componentInstance['draftVoice'].set(false);
    fixture.componentInstance.save(roles[1]);
    expect(edits).toEqual([{ role: roles[1], change: { character: null, voice: false } }]);
  });

  it('shows the pen-on-paper and trash icons, and emits a removal', async () => {
    await render();
    const removed: CastRole[] = [];
    fixture.componentInstance.removed.subscribe((r) => removed.push(r));
    expect(el().querySelector('[data-role=r1] button.edit mat-icon')?.textContent).toContain('edit_note');
    (el().querySelector('[data-role=r1] button.remove') as HTMLButtonElement).click();
    expect(el().querySelector('[data-role=r1] button.remove mat-icon')?.textContent).toContain('delete');
    expect(removed).toEqual([roles[0]]);
  });

  it('words the empty cast by whether the entry has a TMDB id', async () => {
    await render([], true);
    expect(el().textContent).toContain('Add them from TMDB on the comparison screen');
    await render([], false);
    expect(el().textContent).toContain('No actors yet.');
    expect(el().textContent).not.toContain('TMDB');
  });

  describe('an actor with several roles (step 31)', () => {
    const group = () => el().querySelector('[data-person=p1]') as HTMLElement;

    it('shows the actor once with the count and one line per role, in order, at the first role\'s place', async () => {
      await render(grouped);
      const items = Array.from(el().querySelectorAll('.cast-list > li')).map((li) => li.getAttribute('data-person'));
      expect(items).toEqual(['p1', 'p9']);
      expect(group().querySelectorAll('app-person-picture').length).toBe(1);
      expect(group().querySelectorAll('a.person-link').length).toBe(1);
      expect(group().querySelector('a.person-link')?.getAttribute('href')).toBe('/people/p1');
      expect(group().querySelector('.role-count')?.textContent).toContain('3 roles');
      const lines = Array.from(group().querySelectorAll('.role-line'));
      expect(lines.map((l) => l.getAttribute('data-role'))).toEqual(['g1', 'g3', 'g4']);
      expect(lines[0].textContent).toContain('as Mandrake');
      expect(lines[1].textContent).toContain('as Dr. Strangelove');
      // The other actor has one role and stays a plain row.
      expect(el().querySelector('[data-person=p9]')?.getAttribute('data-role')).toBe('g2');
    });

    it('shows each role\'s voice mark and, for a series, its episode count; a role without a character says so', async () => {
      await render(grouped);
      expect(el().querySelector('[data-role=g1] .voice-mark')).toBeNull();
      expect(el().querySelector('[data-role=g3] .voice-mark')?.textContent).toContain('voice');
      expect(el().querySelector('[data-role=g3] .episodes')?.textContent).toContain('3 episodes');
      expect(el().querySelector('[data-role=g1] .episodes')).toBeNull();
      expect(el().querySelector('[data-role=g4] .no-character')?.textContent).toContain('without a character');
      expect(el().querySelector('[data-role=g1] .no-character')).toBeNull();
    });

    it("edits one role's line only and emits that role", async () => {
      await render(grouped);
      const edits: RoleEdit[] = [];
      fixture.componentInstance.edited.subscribe((e) => edits.push(e));
      (el().querySelector('[data-role=g3] button.edit') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(el().querySelectorAll('.role-edit').length).toBe(1);
      expect(el().querySelector('[data-role=g3] .role-edit')).not.toBeNull();
      // The edited line has no buttons while editing; the other lines are as before.
      expect(el().querySelector('[data-role=g3] button.edit')).toBeNull();
      expect(el().querySelector('[data-role=g1] button.edit')).not.toBeNull();
      expect(el().querySelector('[data-role=g1] .character')?.textContent).toContain('as Mandrake');
      const input = el().querySelector('[data-role=g3] .role-edit input') as HTMLInputElement;
      expect(input.value).toBe('Dr. Strangelove');
      input.value = '  Lionel ';
      input.dispatchEvent(new Event('input'));
      (el().querySelector('[data-role=g3] button.save') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(edits).toEqual([{ role: grouped[2], change: { character: 'Lionel', voice: true } }]);
      expect(el().querySelector('.role-edit')).toBeNull();
    });

    it('cancels an edit without emitting', async () => {
      await render(grouped);
      const edits: RoleEdit[] = [];
      fixture.componentInstance.edited.subscribe((e) => edits.push(e));
      (el().querySelector('[data-role=g1] button.edit') as HTMLButtonElement).click();
      fixture.detectChanges();
      (el().querySelector('[data-role=g1] button.cancel') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(edits).toEqual([]);
      expect(el().querySelector('.role-edit')).toBeNull();
    });

    it("removes one role's line only: each line's remove emits that role", async () => {
      await render(grouped);
      const removed: CastRole[] = [];
      fixture.componentInstance.removed.subscribe((r) => removed.push(r));
      (el().querySelector('[data-role=g3] button.remove') as HTMLButtonElement).click();
      (el().querySelector('[data-role=g4] button.remove') as HTMLButtonElement).click();
      expect(removed).toEqual([grouped[2], grouped[3]]);
    });

    it('names the buttons by the role', async () => {
      await render(grouped);
      const label = (sel: string) => el().querySelector(sel)?.getAttribute('aria-label');
      expect(label('[data-role=g1] button.edit')).toBe('Edit the character of Peter Sellers as Mandrake');
      expect(label('[data-role=g1] button.remove')).toBe('Remove Peter Sellers as Mandrake from the cast');
      expect(label('[data-role=g4] button.edit')).toBe('Edit the character of Peter Sellers (without a character)');
      expect(label('[data-role=g4] button.remove')).toBe('Remove Peter Sellers (without a character) from the cast');
      // A single-role actor: " as <character>" when there is one, the plain name when there is none.
      expect(label('[data-role=g2] button.edit')).toBe('Edit the character of George C. Scott as Turgidson');
    });

    it('names a single role without a character by the actor only', async () => {
      await render();
      expect(el().querySelector('[data-role=r3] button.edit')?.getAttribute('aria-label')).toBe(
        'Edit the character of Nobody',
      );
      expect(el().querySelector('[data-role=r3] button.remove')?.getAttribute('aria-label')).toBe(
        'Remove Nobody from the cast',
      );
    });

    it('goes back to a plain row when only one role is left', async () => {
      await render(grouped);
      fixture.componentRef.setInput('roles', [grouped[0], grouped[1]]);
      fixture.detectChanges();
      await fixture.whenStable();
      expect(el().querySelector('.role-count')).toBeNull();
      expect(el().querySelector('[data-person=p1]')?.getAttribute('data-role')).toBe('g1');
    });
  });
});
