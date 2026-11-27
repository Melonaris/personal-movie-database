import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { ParamSource } from '../../utils/library-query';

/** The URL parameter of the Only hidden filter, and its value while on. */
const PARAM = 'hidden';
const ON = '1';

/**
 * Full build only (step 22, plan.md → Feature 13 "Full build: Only hidden"): the Only hidden chip of the Actors page,
 * combinable with No picture yet. While on, the URL has `hidden=1` and the request `hidden=true`: every actor with a
 * mark (hidden, or with a role on a live hidden entry). Shown once the answers have the full shape (only full sessions
 * get `hasHiddenEntries`), or while it is on.
 */
@Component({
  selector: 'app-people-list-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './people-list-options.component.full.html',
  styleUrl: './people-list-options.component.full.scss',
})
export class PeopleListOptionsComponent {
  /** The options' own URL parameters in effect ({@link listOptionParams}). */
  readonly params = input<Readonly<Record<string, string>>>({});
  /** The items the page shows (the options read their shape). */
  readonly items = input<readonly unknown[]>([]);
  /** The user changed an option: the URL parameters to set (null removes one). */
  readonly changed = output<Record<string, string | null>>();

  protected readonly on = computed(() => this.params()[PARAM] === ON);
  /** Full-shape answers seen once stay seen (an empty page has no items to tell). */
  private readonly seen = linkedSignal<boolean, boolean>({
    source: () => this.items().some((i) => typeof (i as { hasHiddenEntries?: unknown })?.hasHiddenEntries === 'boolean'),
    computation: (now, previous) => now || (previous?.value ?? false),
  });
  protected readonly offered = computed(() => this.on() || this.seen());

  protected toggle(): void {
    this.changed.emit({ [PARAM]: this.on() ? null : ON });
  }
}

/** The options' URL parameters in a URL: `hidden=1` while Only hidden is on. */
export function listOptionParams(url: ParamSource): Record<string, string> {
  return url.get(PARAM) === ON ? { [PARAM]: ON } : {};
}

/** The request parameters for the options' URL parameters: `hidden=true` while Only hidden is on. */
export function listOptionRequest(params: Readonly<Record<string, string>>): Record<string, string> {
  return params[PARAM] === ON ? { [PARAM]: 'true' } : {};
}

/** "hidden" for the page's texts while Only hidden is on ("7 hidden actors", "No hidden actors."). */
export function listOptionWord(params: Readonly<Record<string, string>>): string | null {
  return params[PARAM] === ON ? 'hidden' : null;
}

/** Whether the Only hidden chip is drawn now: while it is on, or once the answers have the full shape. */
export function listOptionsOffered(params: Readonly<Record<string, string>>, items: readonly unknown[]): boolean {
  return (
    params[PARAM] === ON || items.some((i) => typeof (i as { hasHiddenEntries?: unknown })?.hasHiddenEntries === 'boolean')
  );
}
