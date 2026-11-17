import { TestBed } from '@angular/core/testing';
import { TasksPage } from './tasks.page';

describe('TasksPage', () => {
  it('renders the placeholder', async () => {
    const fixture = TestBed.createComponent(TasksPage);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Not implemented yet');
  });
});
