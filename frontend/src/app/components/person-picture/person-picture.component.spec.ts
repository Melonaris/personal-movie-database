import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Person } from '../../models/cast.model';
import { PersonPictureComponent } from './person-picture.component';

describe('PersonPictureComponent', () => {
  let fixture: ComponentFixture<PersonPictureComponent>;
  let emitted: (string | null)[];

  async function render(person: Person) {
    fixture = TestBed.createComponent(PersonPictureComponent);
    fixture.componentRef.setInput('person', person);
    emitted = [];
    fixture.componentInstance.pictureChange.subscribe((u) => emitted.push(u));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const typeUrl = (url: string) => {
    const input = el().querySelector('.editor input') as HTMLInputElement;
    input.value = url;
    input.dispatchEvent(new Event('input'));
  };

  it('shows the picture without a referrer, lazily, with the name as alt', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/a.jpg' });
    const img = el().querySelector('img.picture') as HTMLImageElement;
    expect(img.getAttribute('src')).toBe('https://example.org/a.jpg');
    expect(img.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(img.getAttribute('loading')).toBe('lazy');
    expect(img.getAttribute('alt')).toBe('Peter Sellers');
    expect(el().querySelector('button.stand-in')).toBeNull();
    expect(el().querySelector('button.change')).not.toBeNull();
  });

  it('without a picture the stand-in is a button that opens the URL input; Keep empty changes nothing', async () => {
    await render({ id: 'p1', name: 'Peter Sellers' });
    expect(el().querySelector('img')).toBeNull();
    (el().querySelector('button.stand-in') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().querySelector('.editor input')).not.toBeNull();
    expect(el().querySelector('.editor button.close')?.textContent).toContain('Keep empty');
    (el().querySelector('.editor button.close') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().querySelector('.editor')).toBeNull();
    expect(emitted).toEqual([]);
  });

  it('checks the URL rule before emitting it', async () => {
    await render({ id: 'p1', name: 'Peter Sellers' });
    (el().querySelector('button.stand-in') as HTMLButtonElement).click();
    fixture.detectChanges();
    typeUrl('javascript:alert(1)');
    expect(fixture.componentInstance.save()).toBe(false);
    fixture.detectChanges();
    expect(el().querySelector('.form-error')?.textContent).toContain('http or https');
    typeUrl(' https://example.org/a.jpg ');
    expect(fixture.componentInstance.save()).toBe(true);
    expect(emitted).toEqual(['https://example.org/a.jpg']);
  });

  it('a broken image falls back to the stand-in, whose input starts from the broken URL', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/broken.jpg' });
    el().querySelector('img.picture')!.dispatchEvent(new Event('error'));
    fixture.detectChanges();
    expect(el().querySelector('img')).toBeNull();
    (el().querySelector('button.stand-in') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect((el().querySelector('.editor input') as HTMLInputElement).value).toBe('https://example.org/broken.jpg');
  });

  it("view only (the suggestions' thumbnail, review R55b): the picture, or a stand-in that is no button; no actions", async () => {
    fixture = TestBed.createComponent(PersonPictureComponent);
    fixture.componentRef.setInput('person', { id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/a.jpg' });
    fixture.componentRef.setInput('editable', false);
    await fixture.whenStable();
    expect(el().querySelector('img.picture')?.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(el().querySelector('button')).toBeNull();
    el().querySelector('img.picture')!.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(el().querySelector('img')).toBeNull();
    expect(el().querySelector('.stand-in')?.tagName).toBe('SPAN');
    expect(el().querySelector('button')).toBeNull();
  });

  describe("TMDB's photo (decision D3)", () => {
    const sellers: Person = { id: 'p1', name: 'Peter Sellers', tmdbProfilePath: '/sellers.jpg' };

    it('is not loaded until the input is open, then previewed in greyscale without a referrer', async () => {
      await render(sellers);
      expect(el().querySelector('img')).toBeNull();
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      const img = el().querySelector('img.tmdb-preview') as HTMLImageElement;
      expect(img.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w185/sellers.jpg');
      expect(img.getAttribute('referrerpolicy')).toBe('no-referrer');
      expect(img.classList).toContain('tmdb-preview'); // filter: grayscale(1) in the stylesheet
      expect(emitted).toEqual([]);
    });

    it('applies it only when chosen', async () => {
      await render(sellers);
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      (el().querySelector('button.use-tmdb') as HTMLButtonElement).click();
      expect(emitted).toEqual(['https://image.tmdb.org/t/p/w185/sellers.jpg']);
    });

    it('keep empty changes nothing; an own URL wins', async () => {
      await render(sellers);
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      (el().querySelector('.editor button.close') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(emitted).toEqual([]);
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      typeUrl('https://example.org/own.jpg');
      fixture.componentInstance.save();
      expect(emitted).toEqual(['https://example.org/own.jpg']);
    });

    it('is left out when it fails to load, when the actor has none, or when it is the picture already', async () => {
      await render(sellers);
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      el().querySelector('img.tmdb-preview')!.dispatchEvent(new Event('error'));
      fixture.detectChanges();
      expect(el().querySelector('img.tmdb-preview')).toBeNull();
      expect(el().querySelector('.editor input')).not.toBeNull();

      await render({ id: 'p2', name: 'No photo' });
      (el().querySelector('button.stand-in') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(el().querySelector('img.tmdb-preview')).toBeNull();

      await render({ ...sellers, pictureUrl: 'https://image.tmdb.org/t/p/w185/sellers.jpg' });
      (el().querySelector('button.change') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(el().querySelector('img.tmdb-preview')).toBeNull();
    });
  });

  it('changes and removes a picture', async () => {
    await render({ id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/a.jpg' });
    (el().querySelector('button.change') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().querySelector('.editor button.close')?.textContent).toContain('Cancel');
    typeUrl('https://example.org/b.jpg');
    fixture.componentInstance.save();
    fixture.detectChanges();
    (el().querySelector('button.remove') as HTMLButtonElement).click();
    expect(emitted).toEqual(['https://example.org/b.jpg', null]);
  });

  it('with actions off it shows no Change or Remove picture; open() and remove() still work', async () => {
    fixture = TestBed.createComponent(PersonPictureComponent);
    fixture.componentRef.setInput('person', { id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/a.jpg' });
    fixture.componentRef.setInput('actions', false);
    emitted = [];
    fixture.componentInstance.pictureChange.subscribe((u) => emitted.push(u));
    fixture.detectChanges();
    await fixture.whenStable();
    expect(el().querySelector('button.change')).toBeNull();
    expect(el().querySelector('button.remove')).toBeNull();
    fixture.componentInstance.open();
    fixture.detectChanges();
    expect(el().querySelector('.editor input')).not.toBeNull();
    fixture.componentInstance.remove();
    expect(emitted).toEqual([null]);
  });
});

