import { ComponentFixture, TestBed } from '@angular/core/testing';
import { StartProgressComponent } from './start-progress.component';

describe('StartProgressComponent', () => {
  let fixture: ComponentFixture<StartProgressComponent>;
  const el = () => fixture.nativeElement as HTMLElement;
  const inputs = () => [...el().querySelectorAll('input')] as HTMLInputElement[];

  beforeEach(async () => {
    fixture = TestBed.createComponent(StartProgressComponent);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('two labelled number inputs, 1 and 1 by default', () => {
    expect(inputs().map((i) => [i.type, i.value])).toEqual([
      ['number', '1'],
      ['number', '1'],
    ]);
    expect([...el().querySelectorAll('label')].map((l) => l.textContent?.trim())).toEqual(['Season', 'Episode']);
    expect(inputs().every((i) => i.classList.contains('pmdb-input'))).toBe(true);
  });

  it('emits the texts as typed and marks both invalid on request', async () => {
    const seasons: string[] = [];
    const episodes: string[] = [];
    fixture.componentInstance.season.subscribe((s) => seasons.push(s));
    fixture.componentInstance.episode.subscribe((e) => episodes.push(e));
    inputs()[0].value = '3';
    inputs()[0].dispatchEvent(new Event('input'));
    inputs()[1].value = '12';
    inputs()[1].dispatchEvent(new Event('input'));
    expect([seasons, episodes]).toEqual([['3'], ['12']]);
    fixture.componentRef.setInput('invalid', true);
    fixture.componentRef.setInput('describedBy', 'err');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(inputs().map((i) => [i.getAttribute('aria-invalid'), i.getAttribute('aria-describedby')])).toEqual([
      ['true', 'err'],
      ['true', 'err'],
    ]);
  });
});
