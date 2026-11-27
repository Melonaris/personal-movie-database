import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ParamSource } from '../../utils/library-query';

/**
 * Extra filters of the Actors page (step 22). The normal build has none; the full build replaces this stand-in (the
 * component and the functions below) by `people-list-options.component.full.ts` (docs/architecture.md → "Normal and
 * full build"). The options own their URL parameters: the page keeps what {@link listOptionParams} reads in its URL,
 * sends {@link listOptionRequest} with its request and qualifies its texts with {@link listOptionWord}.
 */
@Component({
  selector: 'app-people-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './people-list-options.component.html',
  styleUrl: './people-list-options.component.scss',
})
export class PeopleListOptionsComponent {
  /** The options' own URL parameters in effect ({@link listOptionParams}). */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The items the page shows (the options read their shape). */
  readonly items = input<readonly unknown[]>([]);
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();
}

/** The options' URL parameters in a URL (none in this build). */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The request parameters for the options' URL parameters (none in this build). */
export function listOptionRequest(_params: Readonly<Record<string, string>>): Record<string, string> {
  return {};
}

/** A word for "actor" in the page's texts while the options narrow the list (none in this build). */
export function listOptionWord(_params: Readonly<Record<string, string>>): string | null {
  return null;
}

/** Whether the options draw anything now (none in this build): then the page's Sort sits beside the search. */
export function listOptionsOffered(_params: Readonly<Record<string, string>>, _items: readonly unknown[]): boolean {
  return false;
}
