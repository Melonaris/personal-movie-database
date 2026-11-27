import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { RouterLink } from '@angular/router';
import { PictureTask } from '../../models/cast.model';
import { entriesText } from '../../utils/people-query';
import { PersonMarkComponent } from '../person-mark/person-mark.component';

let nextId = 0;

/**
 * The Tasks page's actor section (step 25, plan.md → Feature 16): one row per actor without a picture, with
 * **Assign a picture** and **Leave empty**, below the entry inbox. A collapsible block: its header button names the
 * section and the count (`aria-expanded`); it starts open. The page loads the rows, pages them, opens the picture
 * dialog and saves the answers; the page shows the section only while at least one actor needs a picture. Inputs and
 * outputs only.
 */
@Component({
  selector: 'app-actor-picture-tasks',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatPaginatorModule, PersonMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './actor-picture-tasks.component.html',
  styleUrl: './actor-picture-tasks.component.scss',
})
export class ActorPictureTasksComponent {
  /** The shown page of actors. */
  readonly tasks = input.required<PictureTask[]>();
  /** All actors that need a picture (the header's count). */
  readonly total = input.required<number>();
  readonly page = input(0);
  readonly size = input(10);
  /** The actor whose answer is being saved: its buttons wait. */
  readonly busyId = input<string | null>(null);

  /** Assign a picture: the page opens the picture dialog. */
  readonly assign = output<PictureTask>();
  /** Leave empty: the page marks the picture as deliberately unknown. */
  readonly leaveEmpty = output<PictureTask>();
  readonly pageChange = output<PageEvent>();

  protected readonly expanded = signal(true);
  protected readonly listId = `actor-picture-tasks-${nextId++}`;

  protected toggle(): void {
    this.expanded.update((open) => !open);
  }

  protected countText(task: PictureTask): string {
    return entriesText(task.entryCount);
  }
}
