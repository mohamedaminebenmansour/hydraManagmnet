import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PhonesService, SitePhone, SitePhones } from '@app/core/services/phones.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';

const DAYS = [7, 14, 30, 60, 90];
const STATES: Record<SitePhone['state'], [Tone, string]> = {
  ON: ['ok', 'Connecté'], STOPPED: ['off', 'Arrêté'], SILENT: ['wait', 'À reconnecter'],
};

/** T128: « Téléphones de chantier », in the tab « Connexion » of the page Entreprise: stop a lost phone in two presses. */
@Component({
  selector: 'app-phones',
  imports: [ButtonComponent, DatePipe, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section>
      <h2>Téléphones de chantier</h2>
      <p>Une personne se connecte une fois dans l'application du téléphone et le reste. Si un téléphone est perdu, arrêtez-le ici.</p>
      @if (failed()) { <hydra-error text="Impossible de lire la liste des téléphones." (retry)="load()" /> }
      @else if (saved(); as s) {
        <hydra-field label="Un téléphone reste connecté" for="ph-days" help="Compté depuis son dernier contact avec HYDRA. Ce qui n'est pas encore envoyé reste sur le téléphone.">
          <select #d id="ph-days" class="hy-input" [disabled]="busy()" (change)="change(+d.value)">
            @for (x of options(); track x) { <option [value]="x" [selected]="x === s.signedInDays">{{ x }} jours</option> }
          </select>
        </hydra-field>
        <ul>
          @for (p of s.items; track p.id) {
            <li>
              <span class="name"><strong>{{ p.personName }}</strong><small>{{ p.name }}, vu le {{ p.lastSeen | date: 'dd/MM/yyyy à HH:mm' }}</small></span>
              <hydra-status [tone]="states[p.state][0]" [label]="states[p.state][1]" />
              @if (p.state !== 'STOPPED') { <hydra-button label="Arrêter" kind="quiet" [busy]="stopping() === p.id" (press)="stop(p)" /> }
            </li>
          } @empty { <li>Aucun téléphone connecté pour le moment.</li> }
        </ul>
      } @else { <p role="status">Chargement…</p> }
    </section>
  `,
  styles: `
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    select { max-width: 320px; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .name { display: grid; flex: 1; min-width: 140px; }
    small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class PhonesComponent {
  private readonly api = inject(PhonesService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  protected readonly states = STATES;
  protected readonly saved = signal<SitePhones | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly stopping = signal<string | null>(null);
  protected readonly options = computed(() => [...new Set([...DAYS, this.saved()?.signedInDays ?? 30])].sort((a, b) => a - b));

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.list().subscribe({ next: r => this.saved.set(r), error: () => this.failed.set(true) });
  }

  protected change(days: number): void {
    this.busy.set(true);
    this.api.change(days).subscribe({
      next: r => { this.busy.set(false); this.saved.set(r); this.msgs.add({ severity: 'success', summary: 'Durée enregistrée' }); },
      error: err => { this.busy.set(false); this.load(); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected async stop(p: SitePhone): Promise<void> {
    if (!await this.asker.ask({ title: `Arrêter le téléphone de ${p.personName} ?`, yes: 'Oui, arrêter', danger: true,
      text: "L'application ne pourra plus rien envoyer ni recevoir. La personne pourra se reconnecter avec son mot de passe. Si elle pense qu'il a été volé, changez aussi le mot de passe." })) return;
    this.stopping.set(p.id);
    this.api.stop(p.id).subscribe({
      next: () => { this.stopping.set(null); this.load(); this.msgs.add({ severity: 'success', summary: 'Téléphone arrêté' }); },
      error: err => { this.stopping.set(null); this.msgs.add({ severity: 'error', summary: 'Arrêt impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
