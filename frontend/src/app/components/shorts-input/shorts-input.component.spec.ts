import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ShortPreviewRequest } from '../../models/short.model';
import { ShortsInputComponent } from './shorts-input.component';

describe('ShortsInputComponent', () => {
  let fixture: ComponentFixture<ShortsInputComponent>;
  let out: { lookup: string[]; preview: ShortPreviewRequest[]; problem: (string | null)[] };

  async function render(inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(ShortsInputComponent);
    fixture.componentRef.setInput('fieldId', 'shorts');
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    out = { lookup: [], preview: [], problem: [] };
    const c = fixture.componentInstance;
    c.lookup.subscribe((v) => out.lookup.push(v));
    c.preview.subscribe((v) => out.preview.push(v));
    c.problem.subscribe((v) => out.problem.push(v));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const field = () => el().querySelector('textarea') as HTMLTextAreaElement;
  const pills = () => [...el().querySelectorAll<HTMLElement>('.pill')];
  async function enter(text: string) {
    field().value = text;
    field().dispatchEvent(new Event('input'));
    field().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    await fixture.whenStable();
  }

  it('Enter makes a pill and asks for its title; the title shows, a click plays it, × removes it', async () => {
    await render();
    await enter('https://www.youtube.com/shorts/xizCjjwdhIw');
    expect(field().value).toBe('');
    expect(out.lookup).toEqual(['xizCjjwdhIw']);
    expect(pills()[0].textContent).toContain('youtube.com/shorts/xizCjjwdhIw');
    expect(pills()[0].classList).not.toContain('bad');
    fixture.componentRef.setInput('titles', { xizCjjwdhIw: { state: 'found', title: 'Puppies' } });
    await fixture.whenStable();
    expect(pills()[0].querySelector('.text')?.textContent).toBe('Puppies');
    (pills()[0].querySelector('.play') as HTMLButtonElement).click();
    expect(out.preview).toEqual([{ video: 'xizCjjwdhIw', title: 'Puppies' }]);
    (pills()[0].querySelector('.remove') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(pills()).toEqual([]);
  });

  it('without a title the pill is red, shows the link and still plays', async () => {
    await render({ titles: { xizCjjwdhIw: { state: 'missing' } } });
    await enter('https://youtu.be/xizCjjwdhIw');
    expect(pills()[0].classList).toContain('bad');
    expect(pills()[0].querySelector('.text')?.textContent).toBe('youtu.be/xizCjjwdhIw');
    (pills()[0].querySelector('.play') as HTMLButtonElement).click();
    expect(out.preview).toEqual([{ video: 'xizCjjwdhIw' }]);
  });

  it('a link that is not accepted is a red pill that cannot be saved or played', async () => {
    await render();
    await enter('https://vimeo.com/1');
    expect(pills()[0].classList).toContain('bad');
    expect((pills()[0].querySelector('.play') as HTMLButtonElement).disabled).toBe(true);
    expect(out.problem.at(-1)).toBe('Not a YouTube Short link');
    expect(fixture.componentInstance.commit()).toEqual({ error: 'Not a YouTube Short link' });
    expect(out.lookup).toEqual([]);
  });

  it('commit takes a link typed without Enter; one already there is not added twice', async () => {
    await render({ links: ['xizCjjwdhIw'] });
    field().value = 'auQMz7wBCM0';
    field().dispatchEvent(new Event('input'));
    expect(fixture.componentInstance.commit()).toEqual({ links: ['xizCjjwdhIw', 'auQMz7wBCM0'] });
    await enter('https://youtu.be/auQMz7wBCM0');
    expect(pills().length).toBe(2);
    expect(out.problem.at(-1)).toBe('That short is already added');
  });
});
