import { BreakpointObserver } from '@angular/cdk/layout';
import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterRenderEffect,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NgTemplateOutlet } from '@angular/common';
import { MatIconModule } from '@angular/material/icon';
import { map } from 'rxjs';
import { tmdbProfileUrl } from '../../utils/picture-url';

/** The add dialog's full-screen width (styles.scss); below it the photo is a modal overlay instead of a popover. */
export const PHONE_QUERY = '(max-width: 599px)';

let nextId = 0;

/** The popover's size before it is measured: the photo (185 x 278) plus padding and border. */
const POPOVER_WIDTH = 199;
const POPOVER_HEIGHT = 292;
/** The space kept free between the popover and the window's edge, and between it and the button. */
const EDGE = 8;
const GAP = 4;

/**
 * An actor's photo on request in the Check step's cast (decision U9, plan.md → Feature 9 "Add dialog"): a small icon
 * button ("Show photo of <name>", `aria-expanded`) that shows TMDB's photo (w185, greyscale, `referrerpolicy=
 * "no-referrer"`, `alt` the name); "No photo" when it fails to load. The `<img>` exists only while open, so nothing is
 * requested before the click.
 *
 * - Desktop: a floating popover next to the button (`position: fixed`, so the dialog's scrolling content can't clip it):
 *   below it, or above it when there is no room below, and kept inside the window; scrolling the page or the dialog closes it; a second click, Escape (the focus back on the button) or a press
 *   anywhere else closes it.
 * - Phone width (`PHONE_QUERY`, the dialog's full-screen breakpoint): a modal overlay over a dimmed backdrop with a ×
 *   ("Close photo"); the ×, a click on the backdrop and Escape close it; the focus moves to the × and returns to the
 *   button.
 *
 * Escape while open goes no further (the add dialog stays open). Without a profile path there is no button, only an
 * empty slot of the same width, so the names stay aligned. Inputs and outputs only: the list keeps which photo is open
 * (`open`, `openChange`), so only one is open at a time. A click on it never reaches the row.
 */
@Component({
  selector: 'app-cast-photo',
  imports: [MatIconModule, NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cast-photo.component.html',
  styleUrl: './cast-photo.component.scss',
  host: { '(click)': '$event.stopPropagation()' },
})
export class CastPhotoComponent {
  readonly name = input.required<string>();
  readonly profilePath = input<string | null | undefined>(null);
  /** Whether this photo is open. */
  readonly open = input(false);
  /** The user opened or closed it. */
  readonly openChange = output<boolean>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly phone = toSignal(
    inject(BreakpointObserver)
      .observe(PHONE_QUERY)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );
  protected readonly panelId = `cast-photo-${nextId++}`;
  protected readonly url = computed(() => tmdbProfileUrl(this.profilePath()));
  protected readonly failed = signal(false);
  private readonly button = viewChild<ElementRef<HTMLButtonElement>>('button');
  private readonly closeButton = viewChild<ElementRef<HTMLButtonElement>>('closeButton');
  private readonly popover = viewChild<ElementRef<HTMLElement>>('popover');
  /** The desktop popover's place in the window (px), set by `place()`. */
  protected readonly popoverTop = signal(0);
  protected readonly popoverLeft = signal(0);

  constructor() {
    // a new photo, or the same opened again, tries to load again
    effect(() => {
      this.url();
      if (this.open()) {
        untracked(() => this.failed.set(false));
      }
    });
    // While open: Escape closes it (and goes no further, so the dialog stays), a press elsewhere closes a popover.
    effect((onCleanup) => {
      if (!this.open()) {
        return;
      }
      const doc = this.host.nativeElement.ownerDocument;
      const onKey = (event: KeyboardEvent) => {
        if (event.key === 'Escape') {
          event.preventDefault();
          event.stopPropagation();
          this.close(true);
        }
      };
      const onPress = (event: Event) => {
        if (!this.host.nativeElement.contains(event.target as Node)) {
          this.close(false);
        }
      };
      // the popover is fixed to the window: it can't follow its button, so scrolling the dialog's content closes it
      // (a popover, not the phone's modal overlay, which covers the page), and a resize moves it
      const onScroll = () => {
        if (!this.phone()) {
          this.close(false);
        }
      };
      const onResize = () => this.place();
      const view = doc.defaultView;
      doc.addEventListener('keydown', onKey, true);
      doc.addEventListener('pointerdown', onPress, true);
      doc.addEventListener('scroll', onScroll, { capture: true, passive: true });
      view?.addEventListener('resize', onResize);
      onCleanup(() => {
        doc.removeEventListener('keydown', onKey, true);
        doc.removeEventListener('pointerdown', onPress, true);
        doc.removeEventListener('scroll', onScroll, true);
        view?.removeEventListener('resize', onResize);
      });
    });
    // the popover's place: when it opens, and again when its size is known or changes (the photo failed to load)
    afterRenderEffect(() => {
      if (this.open() && !this.phone()) {
        this.popover();
        this.failed();
        untracked(() => this.place());
      }
    });
    // the overlay takes the focus when it opens
    afterRenderEffect(() => {
      this.closeButton()?.nativeElement.focus();
    });
  }

  /** Below the button, or above it when the window has no room below; always inside the window. */
  private place(): void {
    const view = this.host.nativeElement.ownerDocument.defaultView;
    if (!view) {
      return;
    }
    const button = this.host.nativeElement.getBoundingClientRect();
    const box = this.popover()?.nativeElement;
    const width = box?.offsetWidth || POPOVER_WIDTH;
    const height = box?.offsetHeight || POPOVER_HEIGHT;
    let top = button.bottom + GAP;
    if (top + height > view.innerHeight - EDGE) {
      top = button.top - GAP - height;
    }
    this.popoverTop.set(Math.max(EDGE, Math.min(top, view.innerHeight - height - EDGE)));
    this.popoverLeft.set(Math.max(EDGE, Math.min(button.left, view.innerWidth - width - EDGE)));
  }

  protected toggle(): void {
    this.openChange.emit(!this.open());
  }

  /** Closes it; `focusButton` puts the focus back on the photo button (Escape, the ×, the backdrop). */
  protected close(focusButton: boolean): void {
    if (!this.open()) {
      return;
    }
    this.openChange.emit(false);
    if (focusButton) {
      this.button()?.nativeElement.focus();
    }
  }

  /** The overlay is modal: Tab stays on its × (the only control in it). */
  protected trapTab(event: KeyboardEvent): void {
    if (event.key === 'Tab') {
      event.preventDefault();
      this.closeButton()?.nativeElement.focus();
    }
  }
}
