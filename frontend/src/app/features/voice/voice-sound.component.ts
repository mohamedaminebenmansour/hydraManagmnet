import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterNextRender, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { IconComponent } from '@app/shared/ui/icon.component';

const SPEEDS = [1, 1.5, 2];

/** T176: one sound of a message, slower or faster. The original can always be saved: an old iPhone does not play what WhatsApp records. */
@Component({
  selector: 'app-voice-sound',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <audio #a controls preload="none" [src]="src()" [attr.aria-label]="label()" (play)="played()" (error)="failed()"></audio>
    <span class="speeds" role="group" aria-label="Vitesse">
      @for (s of speeds; track s) { <button type="button" [attr.aria-pressed]="speed() === s" (click)="speed.set(s)">×{{ s.toString().replace('.', ',') }}</button> }
      <a [href]="src()" download><hydra-icon name="download" /> Télécharger</a>
    </span>
    @if (unread()) { <p role="alert">{{ unread() }}</p> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-1); }
    audio { width: 100%; }
    .speeds { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1); }
    button, a { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-1); min-width: var(--hy-touch); min-height: var(--hy-touch); padding: 0 var(--hy-2); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1 var(--hy-font); text-decoration: none; cursor: pointer; }
    button[aria-pressed=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    a { margin-left: auto; border-color: transparent; color: var(--hy-brand); }
    button:focus-visible, a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    p { margin: 0; color: var(--hy-bad); font-size: var(--hy-text-s); font-weight: 600; }
  `,
})
export class VoiceSoundComponent {
  private readonly http = inject(HttpClient);
  private readonly gone = inject(DestroyRef);
  readonly message = input.required<string>();
  readonly part = input.required<string>();
  readonly label = input('Message vocal');
  /** The press that opened the message also starts it. */
  readonly auto = input(false);
  readonly started = output<void>();
  protected readonly src = computed(() => `/api/voices/${this.message()}/parts/${this.part()}`);
  protected readonly speeds = SPEEDS;
  protected readonly speed = signal(1);
  protected readonly unread = signal('');
  private readonly audio = viewChild.required<ElementRef<HTMLAudioElement>>('a');

  constructor() {
    effect(() => { this.audio().nativeElement.playbackRate = this.speed(); });
    // Once the address of the sound is on the page. A browser that refuses to start alone leaves the button « play ».
    afterNextRender(() => { if (this.auto()) void this.audio().nativeElement.play()?.catch(() => {}); });
  }

  /** T185: the space bar. */
  toggle(): void { const a = this.audio().nativeElement; if (a.paused) void a.play()?.catch(() => {}); else a.pause(); }
  playing(): boolean { return !this.audio().nativeElement.paused; }
  ended(): boolean { return this.audio().nativeElement.ended; }

  /** The player does not say why: the sound was hidden meanwhile, its file is damaged, or this phone does not know this kind of sound. */
  protected failed(): void {
    const mine = 'Cet appareil ne lit pas ce son. « Télécharger » le garde, tel qu\'il a été reçu.';
    this.http.get(this.src()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => this.unread.set(mine), error: e => this.unread.set(serverMessage(e, mine)) });
  }

  protected played(): void { this.audio().nativeElement.playbackRate = this.speed(); this.unread.set(''); this.started.emit(); }
}
