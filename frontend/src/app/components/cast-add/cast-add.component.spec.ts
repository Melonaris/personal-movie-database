import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NewRoleRequest } from '../../models/cast.model';
import { CastAddComponent } from './cast-add.component';

describe('CastAddComponent', () => {
  let fixture: ComponentFixture<CastAddComponent>;
  let added: NewRoleRequest[];

  async function render() {
    fixture = TestBed.createComponent(CastAddComponent);
    added = [];
    fixture.componentInstance.added.subscribe((r) => added.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const cmp = () => fixture.componentInstance;
  const el = () => fixture.nativeElement as HTMLElement;

  it('adds an existing actor picked from the suggestions by its id', async () => {
    await render();
    cmp().setName('sell');
    cmp().pick({ id: 'p1', name: 'Peter Sellers' });
    cmp()['character'].set(' Uncle ');
    cmp()['voice'].set(true);
    expect(cmp().submit()).toBe(true);
    expect(added).toEqual([{ person: { id: 'p1' }, character: 'Uncle', voice: true }]);
  });

  it('creates a new actor from a typed name, also after a picked one was typed over', async () => {
    await render();
    cmp().pick({ id: 'p1', name: 'Peter Sellers' });
    cmp().setName('Aunt Mary ');
    fixture.detectChanges();
    expect(el().querySelector('.hint')?.textContent).toContain('A new actor "Aunt Mary" is created.');
    expect(cmp().submit()).toBe(true);
    expect(added).toEqual([{ person: { name: 'Aunt Mary' }, character: null, voice: false }]);
  });

  it('adds nothing without a name', async () => {
    await render();
    expect(cmp().submit()).toBe(false);
    expect(added).toEqual([]);
  });

  it('asks for suggestions with the typed text', async () => {
    vi.useFakeTimers();
    try {
      await render();
      const asked: string[] = [];
      cmp().search.subscribe((q) => asked.push(q));
      cmp().setName('se');
      cmp().setName('sel');
      vi.advanceTimersByTime(200);
      expect(asked).toEqual(['sel']);
    } finally {
      vi.useRealTimers();
    }
  });
});
