import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { MessageService } from 'primeng/api';
import { Ticket } from '@app/core/models/ticket.model';
import { TicketService } from '@app/core/services/ticket.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** Letters the server asks for in a note, a reason or a comment that changes the state (`TicketService.requireBody`). */
export const NOTE_MIN = 5;

/** T131: « Marquer résolu »: what was done, with the photos after the work. A task gives its document instead. */
@Component({
  selector: 'app-ticket-resolve',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, FileInputComponent, PanelComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Marquer résolu" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (!task()) { <hydra-photos label="Photos après travaux" [hint]="photoNeeded() ? 'obligatoire pour une réserve' : 'facultatif'" [(files)]="files" /> }
        @if (tried() && photoMissing()) { <p class="bad" role="alert">Ajoutez au moins une photo après travaux.</p> }
        <hydra-field [label]="task() ? 'Qu\\'avez-vous livré ?' : 'Qu\\'est-ce qui a été fait ?'" for="tr-note" [error]="tried() && short() ? 'Écrivez ce qui a été fait, en ${NOTE_MIN} lettres au moins.' : ''">
          <textarea #n id="tr-note" class="hy-input" rows="3" [attr.aria-invalid]="tried() && short()" [value]="note()" (input)="note.set(n.value)"
                    [placeholder]="task() ? 'Ex. : dossier préparé et envoyé au client' : 'Ex. : fuite réparée, joint remplacé'"></textarea>
        </hydra-field>
        @if (task() && ticket().projectId) {
          <hydra-field label="Document produit" for="tr-file" [optional]="true"><hydra-file-input inputId="tr-file" [(file)]="paper" /></hydra-field>
        }
        @if (problem()) { <hydra-error [text]="problem()" [canRetry]="false" /> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Marquer résolu" [busy]="sending()" (press)="send()" />
    </hydra-panel>
  `,
  styles: `.form { display: grid; gap: var(--hy-4); } .bad { margin: 0; color: var(--hy-bad); font-weight: 600; }`,
})
export class TicketResolveComponent {
  private readonly tickets = inject(TicketService);
  private readonly msgs = inject(MessageService);

  readonly ticket = input.required<Ticket>();
  /** Photos « Après » already on the page: they count for a réserve. */
  readonly after = input(0);
  readonly open = model(false);
  readonly resolved = output<void>();

  protected readonly files = signal<File[]>([]);
  protected readonly paper = signal<File | null>(null);
  protected readonly note = signal('');
  protected readonly tried = signal(false);
  protected readonly sending = signal(false);
  protected readonly problem = signal('');
  private readonly sent = signal(0);
  protected readonly task = computed(() => this.ticket().type === 'TACHE');
  protected readonly photoNeeded = computed(() => this.ticket().type === 'RESERVE' && !this.after());
  protected readonly photoMissing = computed(() => this.photoNeeded() && !this.files().length && !this.sent());
  protected readonly short = computed(() => this.note().trim().length < NOTE_MIN);
  protected readonly dirty = computed(() => !!this.note().trim() || !!this.files().length || !!this.paper());

  protected async send(): Promise<void> {
    this.tried.set(true);
    if (this.sending() || this.short() || this.photoMissing()) return;
    this.sending.set(true);
    this.problem.set('');
    const id = this.ticket().id;
    try {
      const paper = this.paper();
      if (paper) { await firstValueFrom(this.tickets.addFile(id, paper)); this.paper.set(null); }
      // Each photo leaves the list once it is sent, so a second try does not send it again.
      for (const f of [...this.files()]) {
        await firstValueFrom(this.tickets.addPhoto(id, f, 'AFTER'));
        this.sent.update(x => x + 1);
        this.files.update(all => all.filter(x => x !== f));
      }
      await firstValueFrom(this.tickets.resolve(id, this.note().trim()));
      this.note.set(''); this.tried.set(false); this.sent.set(0);
      this.open.set(false);
      this.msgs.add({ severity: 'success', summary: 'Signalement résolu' });
      this.resolved.emit();
    } catch (err) {
      this.problem.set((err as { error?: { message?: string } }).error?.message ?? 'Le signalement n\'est pas encore résolu. Réessayez.');
    } finally { this.sending.set(false); }
  }
}
