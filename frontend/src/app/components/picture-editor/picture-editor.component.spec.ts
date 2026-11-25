import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Person } from '../../models/cast.model';
import { PictureEditorComponent } from './picture-editor.component';

describe('PictureEditorComponent', () => {
  let fixture: ComponentFixture<PictureEditorComponent>;
  let chosen: string[];
  let cancelled: number;

  async function render(person: Person, inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(PictureEditorComponent);
    fixture.componentRef.setInput('person', person);
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    chosen = [];
    cancelled = 0;
    fixture.componentInstance.chosen.subscribe((u) => chosen.push(u));
    fixture.componentInstance.cancelled.subscribe(() => cancelled++);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const input = () => el().querySelector('.editor input') as HTMLInputElement;
  const typeUrl = (url: string) => {
    input().value = url;
    input().dispatchEvent(new Event('input'));
  };
  const sellers: Person = { id: 'p1', name: 'Peter Sellers', tmdbProfilePath: '/sellers.jpg' };

  it("previews TMDB's photo in greyscale without a referrer and uses it only when chosen", async () => {
    await render(sellers);
    const img = el().querySelector('img.tmdb-preview') as HTMLImageElement;
    expect(img.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w185/sellers.jpg');
    expect(img.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(chosen).toEqual([]);
    (el().querySelector('button.use-tmdb') as HTMLButtonElement).click();
    expect(chosen).toEqual(['https://image.tmdb.org/t/p/w185/sellers.jpg']);
  });

  it('leaves the preview out when it fails, when there is none, or when it is the picture already', async () => {
    await render(sellers);
    el().querySelector('img.tmdb-preview')!.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(el().querySelector('img.tmdb-preview')).toBeNull();
    expect(input()).not.toBeNull();
    await render({ id: 'p2', name: 'No photo' });
    expect(el().querySelector('img.tmdb-preview')).toBeNull();
    await render({ ...sellers, pictureUrl: 'https://image.tmdb.org/t/p/w185/sellers.jpg' });
    expect(el().querySelector('img.tmdb-preview')).toBeNull();
  });

  it('checks the URL rule before choosing the typed URL (Save and Enter)', async () => {
    await render({ id: 'p1', name: 'Peter Sellers' });
    typeUrl('javascript:alert(1)');
    (el().querySelector('button.save') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(el().querySelector('.form-error')?.textContent).toBe(
      'Must be an http or https URL of at most 2000 characters.',
    );
    expect(chosen).toEqual([]);
    typeUrl(' https://example.org/a.jpg ');
    (el().querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
    expect(chosen).toEqual(['https://example.org/a.jpg']);
    expect(el().querySelector('.form-error')).toBeNull();
  });

  it('starts from the current URL; Cancel with a picture, Keep empty without; both change nothing', async () => {
    await render({ id: 'p1', name: 'A', pictureUrl: 'https://example.org/a.jpg' });
    expect(input().value).toBe('https://example.org/a.jpg');
    expect(el().querySelector('button.close')?.textContent?.trim()).toBe('Cancel');
    (el().querySelector('button.close') as HTMLButtonElement).click();
    expect(cancelled).toBe(1);
    await render({ id: 'p1', name: 'A' });
    expect(input().value).toBe('');
    expect(el().querySelector('button.close')?.textContent?.trim()).toBe('Keep empty');
    expect(chosen).toEqual([]);
  });

  it("keeps the typed URL when the same actor's data reloads; another actor starts from its own URL", async () => {
    await render({ id: 'p1', name: 'A', pictureUrl: 'https://example.org/a.jpg' });
    typeUrl('https://typed.example/x.jpg');
    await fixture.whenStable();
    fixture.componentRef.setInput('person', { id: 'p1', name: 'A', pictureUrl: 'https://example.org/a.jpg' });
    await fixture.whenStable();
    expect(input().value).toBe('https://typed.example/x.jpg');
    fixture.componentInstance.save();
    expect(chosen).toEqual(['https://typed.example/x.jpg']);
    fixture.componentRef.setInput('person', { id: 'p2', name: 'B', pictureUrl: 'https://example.org/b.jpg' });
    await fixture.whenStable();
    expect(input().value).toBe('https://example.org/b.jpg');
  });

  it("shows an error from outside, its own one first, and the dialog's label", async () => {
    await render({ id: 'p1', name: 'A' }, { error: 'Not found.', urlLabel: 'Your own image URL' });
    expect(el().querySelector('.form-error')?.textContent).toBe('Not found.');
    expect(el().querySelector('mat-label')?.textContent).toBe('Your own image URL');
    typeUrl('nope');
    fixture.componentInstance.save();
    await fixture.whenStable();
    expect(el().querySelector('.form-error')?.textContent).toContain('http or https');
  });

  it('disables the choices while busy', async () => {
    await render(sellers, { busy: true });
    expect((el().querySelector('button.save') as HTMLButtonElement).disabled).toBe(true);
    expect((el().querySelector('button.use-tmdb') as HTMLButtonElement).disabled).toBe(true);
  });
});
