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
    { id: 'r3', person: wood, voice: false },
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
});
