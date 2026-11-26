import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PageEvent } from '@angular/material/paginator';
import { provideRouter } from '@angular/router';
import { PictureTask } from '../../models/cast.model';
import { ActorPictureTasksComponent } from './actor-picture-tasks.component';

@Component({
  imports: [ActorPictureTasksComponent],
  template: `<app-actor-picture-tasks
    [tasks]="tasks()"
    [total]="total()"
    [page]="page()"
    [size]="10"
    [busyId]="busyId()"
    (assign)="assigned.push($event)"
    (leaveEmpty)="left.push($event)"
    (pageChange)="pages.push($event)"
  />`,
})
class Host {
  readonly tasks = signal<PictureTask[]>([
    { person: { id: 'p1', name: 'Ann' }, entryCount: 1 },
    { person: { id: 'p2', name: 'Bob' }, entryCount: 3 },
  ]);
  readonly total = signal(2);
  readonly page = signal(0);
  readonly busyId = signal<string | null>(null);
  readonly assigned: PictureTask[] = [];
  readonly left: PictureTask[] = [];
  readonly pages: PageEvent[] = [];
}

describe('ActorPictureTasksComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const toggle = () => el().querySelector('.toggle') as HTMLButtonElement;
  const rows = () => [...el().querySelectorAll('.actor-row')] as HTMLElement[];
  const host = () => fixture.componentInstance;

  it('has a header button with the name and the count, open at the start', () => {
    expect(toggle().textContent).toContain('Actors without a picture');
    expect(toggle().querySelector('.count')?.textContent).toBe('2');
    expect(toggle().getAttribute('aria-expanded')).toBe('true');
    const content = el().querySelector(`#${toggle().getAttribute('aria-controls')}`) as HTMLElement;
    expect(content).not.toBeNull();
    expect(content.classList).not.toContain('collapsed');
  });

  it('collapses and opens again', async () => {
    toggle().click();
    await fixture.whenStable();
    expect(toggle().getAttribute('aria-expanded')).toBe('false');
    expect(el().querySelector('.content')?.classList).toContain('collapsed');
    expect(getComputedStyle(el().querySelector('.content')!).display).toBe('none');
    toggle().click();
    await fixture.whenStable();
    expect(toggle().getAttribute('aria-expanded')).toBe('true');
    expect(el().querySelector('.content')?.classList).not.toContain('collapsed');
  });

  it('one row per actor: the name links to the person page, the entry count, the two answers', () => {
    expect(rows()).toHaveLength(2);
    const [ann, bob] = rows();
    expect(ann.getAttribute('data-id')).toBe('p1');
    expect(ann.querySelector('.person-link')?.getAttribute('href')).toBe('/people/p1');
    expect(ann.querySelector('.entries')?.textContent).toBe('1 entry');
    expect(bob.querySelector('.entries')?.textContent).toBe('3 entries');
    const assign = ann.querySelector('.assign') as HTMLButtonElement;
    const leave = ann.querySelector('.leave-empty') as HTMLButtonElement;
    expect(assign.textContent?.trim()).toBe('Assign a picture');
    expect(assign.getAttribute('aria-label')).toBe('Assign a picture to Ann');
    expect(leave.textContent?.trim()).toBe('Leave empty');
    expect(leave.getAttribute('aria-label')).toBe('Leave the picture of Ann empty');
  });

  it('emits the actor of the button', () => {
    (rows()[1].querySelector('.assign') as HTMLButtonElement).click();
    (rows()[0].querySelector('.leave-empty') as HTMLButtonElement).click();
    expect(host().assigned.map((t) => t.person.id)).toEqual(['p2']);
    expect(host().left.map((t) => t.person.id)).toEqual(['p1']);
  });

  it("disables the busy actor's buttons only", async () => {
    host().busyId.set('p1');
    await fixture.whenStable();
    expect((rows()[0].querySelector('.assign') as HTMLButtonElement).disabled).toBe(true);
    expect((rows()[0].querySelector('.leave-empty') as HTMLButtonElement).disabled).toBe(true);
    expect((rows()[1].querySelector('.assign') as HTMLButtonElement).disabled).toBe(false);
  });

  it('pages only when there are more actors than a page holds', async () => {
    expect(el().querySelector('mat-paginator')).toBeNull();
    host().total.set(23);
    await fixture.whenStable();
    expect(el().querySelector('mat-paginator')).not.toBeNull();
    (el().querySelector('.mat-mdc-paginator-navigation-next') as HTMLButtonElement).click();
    expect(host().pages.map((p) => p.pageIndex)).toEqual([1]);
  });
});
