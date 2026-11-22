import { TestKey } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { NewRoleRequest, Person } from '../../models/cast.model';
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

  describe('picture on request in the actor suggestions (review R55b)', () => {
    const sellers: Person = { id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/sellers.jpg' };
    const nobody: Person = { id: 'p2', name: 'Peter Nobody' };
    const lorre: Person = { id: 'p3', name: 'Peter Lorre', pictureUrl: 'https://example.org/lorre.jpg' };
    let auto: MatAutocompleteHarness;

    async function openList(people: Person[] = [sellers, nobody, lorre]) {
      await render();
      fixture.componentRef.setInput('suggestions', people);
      auto = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatAutocompleteHarness);
      await auto.focus();
      expect(await auto.isOpen()).toBe(true);
    }

    const panel = () => document.querySelector('.mat-mdc-autocomplete-panel') as HTMLElement;
    const row = (i: number) => panel().querySelectorAll('mat-option')[i] as HTMLElement;
    const iconOf = (i: number) => row(i).querySelector('button.suggestion-picture-button') as HTMLButtonElement | null;
    const images = () => [...panel().querySelectorAll('img')].map((img) => img.getAttribute('src'));
    const input = () => el().querySelector('input.actor-input') as HTMLInputElement;
    const key = async (k: TestKey) => (await auto.host()).sendKeys(k);

    it('every row has the icon; only actors with a picture URL get the clickable one; nothing loads', async () => {
      await openList();
      expect(iconOf(0)).not.toBeNull();
      expect(iconOf(1)).toBeNull();
      expect(row(1).querySelector('.suggestion-no-picture')).not.toBeNull();
      expect(iconOf(2)).not.toBeNull();
      expect(images()).toEqual([]);
    });

    it("a click shows only that actor's picture, selects nothing and keeps the list open", async () => {
      await openList();
      iconOf(2)!.click();
      await fixture.whenStable();
      expect(images()).toEqual(['https://example.org/lorre.jpg']);
      expect(row(2).querySelector('img')).not.toBeNull();
      expect(await auto.isOpen()).toBe(true);
      expect(cmp()['picked']()).toBeNull();
      expect(input().value).toBe('');
    });

    it("clicking it again or another row's icon closes it", async () => {
      await openList();
      iconOf(0)!.click();
      await fixture.whenStable();
      iconOf(2)!.click();
      await fixture.whenStable();
      expect(images()).toEqual(['https://example.org/lorre.jpg']);
      iconOf(2)!.click();
      await fixture.whenStable();
      expect(images()).toEqual([]);
      expect(await auto.isOpen()).toBe(true);
    });

    it('Escape closes the picture first, the list only with the next Escape', async () => {
      await openList();
      iconOf(0)!.click();
      await fixture.whenStable();
      await key(TestKey.ESCAPE);
      expect(images()).toEqual([]);
      expect(await auto.isOpen()).toBe(true);
      await key(TestKey.ESCAPE);
      expect(await auto.isOpen()).toBe(false);
    });

    it("Tab on a highlighted row goes to its icon, Enter opens the picture, Tab goes back to the input", async () => {
      await openList();
      await key(TestKey.DOWN_ARROW);
      await key(TestKey.TAB);
      expect(document.activeElement).toBe(iconOf(0));
      expect(await auto.isOpen()).toBe(true);
      iconOf(0)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
      iconOf(0)!.click(); // the browser's click of a button on Enter
      await fixture.whenStable();
      expect(images()).toEqual(['https://example.org/sellers.jpg']);
      expect(cmp()['picked']()).toBeNull();
      iconOf(0)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }));
      expect(document.activeElement).toBe(input());
      expect(await auto.isOpen()).toBe(true);
    });

    it('Tab without a highlighted row leaves the list as before', async () => {
      await openList();
      await key(TestKey.TAB);
      expect(await auto.isOpen()).toBe(false);
    });

    it('Tab on a highlighted row without a picture leaves the list as before', async () => {
      await openList();
      await key(TestKey.DOWN_ARROW);
      await key(TestKey.DOWN_ARROW);
      expect(row(1).classList).toContain('mat-mdc-option-active');
      await key(TestKey.TAB);
      expect(await auto.isOpen()).toBe(false);
    });

    it('typing closes the picture', async () => {
      await openList();
      iconOf(0)!.click();
      await fixture.whenStable();
      cmp().setName('pet');
      await fixture.whenStable();
      expect(images()).toEqual([]);
    });
  });
});
