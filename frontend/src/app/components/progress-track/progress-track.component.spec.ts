import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ProgressTrackComponent } from './progress-track.component';

describe('ProgressTrackComponent', () => {
  let fixture: ComponentFixture<ProgressTrackComponent>;

  async function create(inputs: { value: number; max: number; label?: string; text?: string }) {
    fixture = TestBed.createComponent(ProgressTrackComponent);
    fixture.componentRef.setInput('label', inputs.label ?? 'Episodes watched');
    fixture.componentRef.setInput('value', inputs.value);
    fixture.componentRef.setInput('max', inputs.max);
    if (inputs.text !== undefined) fixture.componentRef.setInput('text', inputs.text);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const fill = () => el().querySelector<HTMLElement>('.fill')!;
  const attr = (name: string) => el().getAttribute(name);

  it('is a progress bar with its name, its numbers and its text value', async () => {
    await create({ value: 13, max: 24, text: '13 of 24 episodes' });
    expect(attr('role')).toBe('progressbar');
    expect(attr('aria-label')).toBe('Episodes watched');
    expect(attr('aria-valuemin')).toBe('0');
    expect(attr('aria-valuemax')).toBe('24');
    expect(attr('aria-valuenow')).toBe('13');
    expect(attr('aria-valuetext')).toBe('13 of 24 episodes');
  });

  it('fills the share of the value', async () => {
    await create({ value: 6, max: 24 });
    expect(fill().style.width).toBe('25%');
  });

  it('says "<value> of <max>" without a text', async () => {
    await create({ value: 3, max: 7, label: 'Tasks' });
    expect(attr('aria-valuetext')).toBe('3 of 7');
  });

  it('keeps the value within 0 and the maximum', async () => {
    await create({ value: 30, max: 24 });
    expect(attr('aria-valuenow')).toBe('24');
    expect(fill().style.width).toBe('100%');
    await create({ value: -2, max: 24 });
    expect(attr('aria-valuenow')).toBe('0');
    expect(fill().style.width).toBe('0%');
  });

  it('is empty without a maximum', async () => {
    await create({ value: 0, max: 0 });
    expect(fill().style.width).toBe('0%');
    expect(attr('aria-valuetext')).toBe('0 of 0');
  });

  it('follows a changed value', async () => {
    await create({ value: 1, max: 4, label: 'Tasks', text: 'Task 1 of 4' });
    fixture.componentRef.setInput('value', 2);
    fixture.componentRef.setInput('text', 'Task 2 of 4');
    await fixture.whenStable();
    expect(attr('aria-valuenow')).toBe('2');
    expect(attr('aria-valuetext')).toBe('Task 2 of 4');
    expect(fill().style.width).toBe('50%');
  });
});
