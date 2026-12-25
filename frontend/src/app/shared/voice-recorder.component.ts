import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';

const SECONDS = 60;
/** The first one the browser knows: AAC plays on every phone, Opus in WebM on every Android. */
const TYPES = ['audio/mp4;codecs=mp4a.40.2', 'audio/webm;codecs=opus', 'audio/mp4', 'audio/ogg;codecs=opus'];

/** T141 « Dire avec la voix »: touch to start, touch to stop, listen, take it back. The sound leaves with the answer, nothing is sent from here. */
@Component({
  selector: 'app-voice-recorder',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (possible) {
      @if (left() !== null) { <hydra-button icon="ok" [label]="'Arrêter, ' + left() + ' s restantes'" (press)="stop()" /> }
      @else if (sound(); as s) {
        <audio controls [src]="s" aria-label="Votre message vocal"></audio>
        <hydra-button kind="quiet" icon="remove" label="Effacer la voix" (press)="clear()" />
      } @else { <hydra-button icon="voice" label="Dire avec la voix" (press)="start()" /> }
      @if (refused()) { <p role="alert">Le navigateur n'a pas ouvert le micro. Autorisez-le dans la barre d'adresse, ou écrivez un mot.</p> }
    }
  `,
  styles: `
    :host { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    audio { flex: 1 1 220px; max-width: 420px; }
    p { margin: 0; color: var(--hy-bad); font-size: var(--hy-text-s); }
  `,
})
export class VoiceRecorderComponent {
  /** Base64 without its header, null when the voice is taken back. */
  readonly recorded = output<string | null>();
  readonly recording = output<boolean>();
  /** Without a safe address (https) the browser gives no microphone: the button is not shown. */
  protected readonly possible = typeof MediaRecorder !== 'undefined' && !!navigator.mediaDevices?.getUserMedia;
  protected readonly left = signal<number | null>(null);
  protected readonly sound = signal('');
  protected readonly refused = signal(false);
  private recorder?: MediaRecorder;
  private clock?: ReturnType<typeof setInterval>;
  private gone = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.gone = true; this.stop(); });
  }

  protected async start(): Promise<void> {
    this.refused.set(false);
    let stream: MediaStream;
    try { stream = await navigator.mediaDevices.getUserMedia({ audio: true }); } catch { this.refused.set(true); return; }
    if (this.gone) { stream.getTracks().forEach(t => t.stop()); return; }
    const parts: Blob[] = [];
    const recorder = this.recorder = new MediaRecorder(stream, { mimeType: TYPES.find(t => MediaRecorder.isTypeSupported(t)), audioBitsPerSecond: 32_000 });
    recorder.ondataavailable = e => { if (e.data.size) parts.push(e.data); };
    recorder.onstop = () => {
      stream.getTracks().forEach(t => t.stop());
      clearInterval(this.clock);
      this.left.set(null);
      if (this.gone) return;
      this.recording.emit(false);
      this.keep(new Blob(parts, { type: recorder.mimeType }));
    };
    recorder.start();
    this.left.set(SECONDS);
    this.recording.emit(true);
    this.clock = setInterval(() => { this.left.update(s => (s ?? 1) - 1); if (!this.left()) this.stop(); }, 1000);
  }

  /** Also for a form whose « Envoyer » ends the recording: `recorded` follows. */
  stop(): void { if (this.recorder?.state === 'recording') this.recorder.stop(); }

  protected clear(): void { this.sound.set(''); this.recorded.emit(null); }

  private keep(blob: Blob): void {
    const reader = new FileReader();
    reader.onload = () => {
      if (this.gone) return;
      const url = String(reader.result);
      this.sound.set(url);
      this.recorded.emit(url.slice(url.indexOf(',') + 1));
    };
    reader.readAsDataURL(blob);
  }
}
