import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  input,
  model,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { ShortPreviewRequest, ShortTitle } from '../../models/short.model';
import { addShortLinks, shortKey, shortLinkText, shortLinksProblem, splitLinks } from '../../utils/short-link';

interface Pill {
  link: string;
  /** The key to play and look up; null for a link that is no accepted one. */
  key: string | null;
  text: string;
  /** Red: no accepted link, or no title could be read. */
  bad: boolean;
  hint: string;
}

/**
 * The Shorts row of a new entry (plan.md → Feature 22 "While creating"): a field for links; Enter turns each into a
 * pill with YouTube's title. While the title is looked up the pill shows the link in grey; a pill without one, or with
 * a link that is not accepted, is red and shows the link. A click on a pill plays its short, × removes it. Inputs and
 * outputs only: the form keeps the links, the page looks the titles up (`lookup`, `titles`) and plays. The form calls
 * {@link commit} on Next, so a link typed without Enter counts too.
 */
@Component({
  selector: 'app-shorts-input',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts-input.component.html',
  styleUrl: './shorts-input.component.scss',
})
export class ShortsInputComponent {
  /** The field's id, for the row's label. */
  readonly fieldId = input.required<string>();
  /** The pills' links, as typed. */
  readonly links = model<string[]>([]);
  /** What is known about the titles, by key. */
  readonly titles = input<Readonly<Record<string, ShortTitle>>>({});
  /** The form shows an error on the row. */
  readonly invalid = input(false);

  /** A new pill's key: its title is wanted. */
  readonly lookup = output<string>();
  readonly preview = output<ShortPreviewRequest>();
  /** What is wrong with the links now (shown by the form), or null. */
  readonly problem = output<string | null>();

  protected readonly text = signal('');
  private readonly field = viewChild<ElementRef<HTMLTextAreaElement>>('field');

  protected readonly pills = computed<Pill[]>(() =>
    this.links().map((link) => {
      const key = shortKey(link);
      const known = key ? this.titles()[key] : undefined;
      if (key && known?.state === 'found') {
        return { link, key, text: known.title, bad: false, hint: 'Play this short' };
      }
      const missing = known?.state === 'missing';
      const hint = !key
        ? 'Not a YouTube Short link'
        : missing
          ? 'No title found. Play it to check that it works'
          : 'Looking up the title';
      return { link, key, text: shortLinkText(link), bad: !key || missing, hint };
    }),
  );
  /** Some pill is red for want of a title: the line saying what that means. */
  protected readonly untitled = computed(() => this.pills().some((p) => p.key !== null && p.bad));

  /** Turns the typed text into pills; answers the links, or why they can't be saved. */
  commit(): { links: string[] } | { error: string } {
    let links = this.links();
    let refused: string | null = null;
    if (splitLinks(this.text()).length > 0) {
      const added = addShortLinks(links, this.text());
      for (const link of added.links.slice(links.length)) {
        const key = shortKey(link);
        if (key) this.lookup.emit(key);
      }
      links = added.links;
      refused = added.refused;
      this.text.set(added.rest);
      // also directly: the binding does not see a change made and undone between two renders
      const field = this.field()?.nativeElement;
      if (field) field.value = added.rest;
      this.links.set(links);
    }
    const error = shortLinksProblem(links) ?? refused;
    this.problem.emit(error);
    return error ? { error } : { links };
  }

  /** Enter makes pills (Shift+Enter is a line break). */
  protected key(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.commit();
    }
  }

  protected typed(value: string): void {
    this.text.set(value);
    this.problem.emit(shortLinksProblem(this.links()));
  }

  protected play(pill: Pill): void {
    if (!pill.key) return;
    const known = this.titles()[pill.key];
    this.preview.emit({ video: pill.key, ...(known?.state === 'found' ? { title: known.title } : {}) });
  }

  protected remove(link: string): void {
    const links = this.links().filter((l) => l !== link);
    this.links.set(links);
    this.problem.emit(shortLinksProblem(links));
  }
}
