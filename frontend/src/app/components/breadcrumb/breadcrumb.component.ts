import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** One step of a breadcrumb trail: its text, and the route it links to (none for the current page). */
export interface BreadcrumbItem {
  label: string;
  link?: string;
}

/**
 * The location trail of a subpage (step breadcrumbs, the entry and actor pages): an accessible nav with an ordered list.
 * The last item is the current page: not a link, marked `aria-current="page"`. A long label is cut with "…" on a phone
 * instead of widening the page. Inputs only.
 */
@Component({
  selector: 'app-breadcrumb',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './breadcrumb.component.html',
  styleUrl: './breadcrumb.component.scss',
})
export class BreadcrumbComponent {
  readonly items = input.required<BreadcrumbItem[]>();
}
