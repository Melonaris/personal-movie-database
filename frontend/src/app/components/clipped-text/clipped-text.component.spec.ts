import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ClippedTextComponent } from './clipped-text.component';

@Component({
  imports: [ClippedTextComponent],
  template: `<app-clipped-text [text]="text()" (cut)="cuts.push($event)" />`,
})
class Host {
  readonly text = signal('Heat');
  readonly cuts: boolean[] = [];
}

/** jsdom has no layout: the text is ten pixels per character wide, its box `box.width` pixels. */
function stubLayout(box: { width: number }) {
  vi.spyOn(HTMLElement.prototype, 'scrollWidth', 'get').mockImplementation(function (this: HTMLElement) {
    return this.tagName === 'APP-CLIPPED-TEXT' ? (this.textContent?.trim().length ?? 0) * 10 : 0;
  });
  vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockImplementation(function (this: HTMLElement) {
    return this.tagName === 'APP-CLIPPED-TEXT' ? box.width : 0;
  });
}

describe('ClippedTextComponent', () => {
  let fixture: ComponentFixture<Host>;
  const box = { width: 100 };

  beforeEach(() => {
    box.width = 100;
    stubLayout(box);
  });

  afterEach(() => vi.restoreAllMocks());

  async function create(text: string) {
    fixture = TestBed.createComponent(Host);
    fixture.componentInstance.text.set(text);
    await fixture.whenStable();
  }

  const host = () => fixture.componentInstance;
  const el = () => fixture.nativeElement.querySelector('app-clipped-text') as HTMLElement;
  const component = () =>
    fixture.debugElement.children[0].componentInstance as ClippedTextComponent;

  it('shows the whole text', async () => {
    await create('The Godfather');
    expect(el().textContent?.trim()).toBe('The Godfather');
  });

  it('is not cut when the text fits its box, also when it fits exactly', async () => {
    await create('Heat'); // 40 of 100
    expect(host().cuts).toEqual([]);
    await create('0123456789'); // 100 of 100
    expect(host().cuts).toEqual([]);
  });

  it('is cut only when the measured text is wider than its box', async () => {
    await create('The Godfather Part II'); // 210 of 100
    expect(host().cuts).toEqual([true]);
  });

  it('is measured again when the text changes', async () => {
    await create('Heat');
    host().text.set('A much longer title than before');
    await fixture.whenStable();
    host().text.set('Up');
    await fixture.whenStable();
    expect(host().cuts).toEqual([true, false]);
  });

  it('without a ResizeObserver, is measured again on window resize, emitting only changes', async () => {
    await create('The Wire'); // 80
    box.width = 60;
    window.dispatchEvent(new Event('resize'));
    window.dispatchEvent(new Event('resize'));
    box.width = 200;
    component().measure();
    expect(host().cuts).toEqual([true, false]);
  });

  it('is measured again when its box changes size', async () => {
    const observed: Element[] = [];
    let notify = () => {};
    vi.stubGlobal(
      'ResizeObserver',
      class {
        constructor(callback: () => void) {
          notify = callback;
        }
        observe(target: Element) {
          observed.push(target);
        }
        disconnect() {}
      },
    );
    try {
      await create('The Wire');
      expect(observed).toEqual([el()]);
      box.width = 50;
      notify();
      expect(host().cuts).toEqual([true]);
      box.width = 200;
      window.dispatchEvent(new Event('resize')); // the observer does the measuring, not the window
      expect(host().cuts).toEqual([true]);
    } finally {
      vi.unstubAllGlobals();
    }
  });
});

@Component({
  imports: [ClippedTextComponent],
  template: `<app-clipped-text [text]="text()" [highlight]="highlight()" />`,
})
class HighlightHost {
  readonly text = signal('Val Kilmer');
  readonly highlight = signal('');
}

describe('ClippedTextComponent highlight (step 22)', () => {
  it('marks the matches of the search text and keeps the text exactly as it is', async () => {
    const fixture = TestBed.createComponent(HighlightHost);
    await fixture.whenStable();
    const el = fixture.nativeElement.querySelector('app-clipped-text') as HTMLElement;
    expect(el.textContent).toBe('Val Kilmer');
    expect(el.querySelector('mark')).toBeNull();

    fixture.componentInstance.highlight.set('kil');
    await fixture.whenStable();
    expect(el.textContent).toBe('Val Kilmer');
    expect([...el.querySelectorAll('mark')].map((m) => m.textContent)).toEqual(['Kil']);

    fixture.componentInstance.highlight.set('nobody');
    await fixture.whenStable();
    expect(el.querySelector('mark')).toBeNull();
    expect(el.textContent).toBe('Val Kilmer');
  });
});
