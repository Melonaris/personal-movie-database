import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/**
 * The mute button of the shorts dialog with its volume slider (plan.md → Feature 22 "The dialog"). Pointing at the
 * button (or reaching it with the keyboard) drops an upright slider down from it, over the buttons below; a click on
 * the button mutes and unmutes. Leaving closes the slider, but not in the middle of a slide. On touch, which can't
 * point, the first tap opens the slider and a tap on the button of the open one mutes; a tap elsewhere closes it.
 * Escape closes an open slider before the dialog. Inputs and outputs only.
 */
@Component({
  selector: 'app-shorts-volume',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts-volume.component.html',
  styleUrl: './shorts-volume.component.scss',
  host: {
    '[class.open]': 'open()',
    '(pointerenter)': 'entered($event)',
    '(pointerleave)': 'left($event)',
    '(focusin)': 'open.set(true)',
    '(focusout)': 'focusLeft($event)',
    '(keydown.escape)': 'escape($event)',
    '(document:pointerdown)': 'pressedAnywhere($event)',
    '(document:pointerup)': 'released()',
    '(document:pointercancel)': 'released()',
  },
})
export class ShortsVolumeComponent {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly muted = input(false);
  /** The volume, 0 to 100 (kept while muted). */
  readonly volume = input(100);

  readonly toggleMute = output<void>();
  /** The level while the slider moves. */
  readonly volumeChange = output<number>();
  /** The level the slider was let go at. */
  readonly volumeSettled = output<number>();

  /** What the slider shows: nothing while muted. */
  protected readonly level = computed(() => (this.muted() ? 0 : this.volume()));
  protected readonly open = signal(false);

  /** The pointer left during a slide: close when it is let go. */
  private closeOnRelease = false;
  /** This tap only opens the slider. */
  private openingTap = false;

  protected entered(event: PointerEvent): void {
    if (event.pointerType === 'touch') return;
    this.closeOnRelease = false;
    this.open.set(true);
  }

  protected left(event: PointerEvent): void {
    if (event.pointerType === 'touch') return;
    if (event.buttons) {
      this.closeOnRelease = true;
    } else {
      this.open.set(false);
    }
  }

  protected released(): void {
    if (!this.closeOnRelease) return;
    this.closeOnRelease = false;
    this.open.set(false);
  }

  protected focusLeft(event: FocusEvent): void {
    const next = event.relatedTarget as Node | null;
    if (!next || !this.host.nativeElement.contains(next)) this.open.set(false);
  }

  protected pressedAnywhere(event: Event): void {
    if (!this.host.nativeElement.contains(event.target as Node)) this.open.set(false);
  }

  protected pressed(event: PointerEvent): void {
    this.openingTap = event.pointerType === 'touch' && !this.open();
  }

  protected clicked(): void {
    if (this.openingTap) {
      this.openingTap = false;
      this.open.set(true);
      return;
    }
    this.toggleMute.emit();
  }

  /** Handled here, so the dialog stays open. */
  protected escape(event: Event): void {
    if (!this.open()) return;
    event.preventDefault();
    this.open.set(false);
  }
}
