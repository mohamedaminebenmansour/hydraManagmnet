import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { PhotoResponse, TicketService } from '@app/core/services/ticket.service';
import { compressImage } from '@app/shared/image-compress';
import { TicketVoiceComponent } from '@app/shared/ticket-voice.component';
import { AskService } from '@app/shared/ui/ask.service';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** T131: the photos of a signalement, before and after the work, and the papers delivered. A photo opens in large; removing one asks first. */
@Component({
  selector: 'app-ticket-photos',
  imports: [IconComponent, PanelComponent, TicketVoiceComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (g of groups(); track g.phase) {
      <section>
        <h2>{{ g.title }}</h2>
        @if (g.photos.length) {
          <ul>
            @for (p of g.photos; track p.id; let i = $index) {
              <li>
                <button type="button" class="see" (click)="shown.set(p)" [attr.aria-label]="'Voir en grand : ' + g.title + ', photo ' + (i + 1)"><img [src]="p.downloadUrl" alt="" /></button>
                @if (canWrite()) { <button type="button" [disabled]="!!sending()" (click)="remove(p)"><hydra-icon name="close" /> Retirer</button> }
              </li>
            }
          </ul>
        }
        @if (canAdd() && g.add) {
          <label class="add" [class.off]="!!sending()">
            <input type="file" accept="image/*" capture="environment" [disabled]="!!sending()" (change)="add($event, g.phase)" />
            <hydra-icon [name]="sending() === g.phase ? 'busy' : 'photo'" /> {{ sending() === g.phase ? 'Envoi de la photo…' : g.add }}
          </label>
        } @else if (!g.photos.length) { <p>Aucune photo.</p> }
      </section>
    }
    @if (voices().length) {
      <section>
        <h2>Message vocal</h2>
        @for (v of voices(); track v.id) { @if (v.id === ticketId()) { <app-ticket-voice [ticketId]="v.id" [erased]="!v.downloadUrl" /> } @else { <audio controls preload="none" [src]="v.downloadUrl" aria-label="Message vocal"></audio> } }
      </section>
    }
    @if (papers().length) {
      <section>
        <h2>Documents livrés</h2>
        @for (p of papers(); track p.id) { <a [href]="p.downloadUrl" target="_blank" rel="noopener"><hydra-icon name="document" /> {{ p.title }}</a> }
      </section>
    }
    <hydra-panel title="Photo" [open]="!!shown()" (openChange)="!$event && shown.set(null)">
      <img class="large" [src]="shown()?.downloadUrl" alt="Photo du signalement" />
      @if (shown()?.proof; as proof) { <p>{{ proof }}</p> }
    </hydra-panel>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    section { display: grid; gap: var(--hy-2); }
    h2, p, ul { margin: 0; padding: 0; }
    h2 { font-size: var(--hy-text-l); }
    p { color: var(--hy-ink-2); }
    ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(120px, 1fr)); gap: var(--hy-2); list-style: none; }
    li { display: grid; border: 1px solid var(--hy-line); border-radius: var(--hy-r); overflow: hidden; background: var(--hy-surface); }
    li img { display: block; width: 100%; height: 100px; object-fit: cover; }
    button { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-1); min-height: var(--hy-touch); border: 0; background: var(--hy-surface);
      color: var(--hy-brand); font: 600 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    .see { padding: 0; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .add { display: inline-flex; align-items: center; justify-content: center; justify-self: start; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4);
      border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); font-weight: 600; cursor: pointer; }
    .add:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .add.off { opacity: .55; }
    .add input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    audio { width: 100%; max-width: 420px; }
    a { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; overflow-wrap: anywhere; }
    .large { display: block; max-width: 100%; margin: 0 auto; border-radius: var(--hy-r); }
    @media (max-width: 640px) { .add { justify-self: stretch; } }
  `,
})
export class TicketPhotosComponent {
  private readonly tickets = inject(TicketService);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);

  readonly ticketId = input.required<string>();
  readonly photos = input.required<PhotoResponse[]>();
  readonly canAdd = input(false);
  readonly canWrite = input(false);
  /** A photo was added or removed: the page reads the list again. */
  readonly changed = output<void>();

  protected readonly shown = signal<PhotoResponse | null>(null);
  /** The group a photo is being sent to; « remove » while one is removed. */
  protected readonly sending = signal('');
  /** T129: said on the phone with the problem. */
  protected readonly voices = computed(() => this.photos().filter(p => p.phase === 'VOICE'));
  protected readonly papers = computed(() => this.photos().filter(p => p.phase === 'DELIVERABLE'));
  protected readonly groups = computed(() => [
    { phase: 'BEFORE', title: 'Avant', add: 'Ajouter une photo avant', photos: this.photos().filter(p => p.phase === 'BEFORE') },
    { phase: 'AFTER', title: 'Après', add: 'Ajouter une photo après', photos: this.photos().filter(p => p.phase === 'AFTER') },
    // T363: sent without « avant » or « après », from the page « Sur le chantier »: it was in no group, so nobody saw it here.
    { phase: 'OTHER', title: 'Autres photos', add: '', photos: this.photos().filter(p => p.phase === 'OTHER') },
  ].filter(g => g.add || g.photos.length));

  protected async add(e: Event, phase: string): Promise<void> {
    const box = e.target as HTMLInputElement, chosen = box.files?.[0];
    box.value = '';
    if (!chosen) return;
    this.sending.set(phase);
    // A photo that cannot be read here is sent as it is: the server decides.
    const file = await compressImage(chosen).catch(() => chosen);
    this.tickets.addPhoto(this.ticketId(), file, phase).subscribe({
      next: () => this.done('Photo ajoutée'),
      error: err => this.failed('Photo non envoyée', err),
    });
  }

  protected async remove(p: PhotoResponse): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer cette photo ?', text: 'Elle ne sera plus visible dans ce signalement.', yes: 'Retirer la photo', no: 'La garder', danger: true })) return;
    this.sending.set('remove');
    this.tickets.deletePhoto(this.ticketId(), p.id).subscribe({
      next: () => this.done('Photo retirée'),
      error: err => this.failed('Photo non retirée', err),
    });
  }

  private done(summary: string): void {
    this.sending.set('');
    this.msgs.add({ severity: 'success', summary });
    this.changed.emit();
  }

  private failed(summary: string, err: { error?: { message?: string } }): void {
    this.sending.set('');
    this.msgs.add({ severity: 'error', summary, detail: err.error?.message ?? 'Réessayez.' });
  }
}
