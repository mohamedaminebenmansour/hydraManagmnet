import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';

/** T276 (docs/modules/place/voix-carte.md): the voice left on the map. Nothing is downloaded before « lire »; that touch tells the owner that this person listened. */
@Component({
  selector: 'app-ticket-voice',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (erased()) { <p>Le son a été supprimé, après le délai choisi par l'entreprise.</p> }
    @else { <audio controls preload="none" [src]="'/api/tickets/' + ticketId() + '/voice'" aria-label="Message vocal" (play)="played()"></audio> }
  `,
  styles: `:host { display: block; } audio { display: block; width: 100%; max-width: 420px; } p { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }`,
})
export class TicketVoiceComponent {
  private readonly http = inject(HttpClient);
  readonly ticketId = input.required<string>();
  readonly erased = input(false);
  readonly heard = output<void>();
  private said = '';

  protected played(): void {
    const id = this.ticketId();
    if (this.said === id) return;
    this.said = id;
    this.http.post<void>(`/api/tickets/${id}/heard`, {}).subscribe({ next: () => this.heard.emit(), error: () => { this.said = ''; } });
  }
}
