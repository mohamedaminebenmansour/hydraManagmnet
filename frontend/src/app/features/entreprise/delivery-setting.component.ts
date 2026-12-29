import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { Answers, DeliverySetting, DeliverySettingService } from '@app/core/services/delivery-setting.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const CHOICES: { who: Answers; label: string; other: string; help: string }[] = [
  { who: 'ORDERER', label: 'La personne qui a commandé', other: 'Prévenir aussi le magasinier du chantier', help: 'Elle connaît le fournisseur et peut demander la suite. Conseillé.' },
  { who: 'STORE', label: 'Le magasinier du chantier', other: 'Prévenir aussi la personne qui a commandé', help: 'Sans magasinier sur le chantier, la personne qui a commandé répond.' },
];

/** T391 (docs/modules/field/arrivee.md AR9): « Livraisons » of the page Entreprise. */
@Component({
  selector: 'app-delivery-setting',
  imports: [ButtonComponent, ErrorComponent, LoadingComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le réglage des livraisons." (retry)="load()" /> }
    @else if (saved()) {
      <p>Quand le chantier dit « Il manque » ou « Abîmé », une personne nommée reçoit le problème. Il reste ouvert jusqu'à sa réponse, et le chantier la lit sur le téléphone.</p>
      <fieldset>
        <legend>Qui répond en premier</legend>
        @for (c of choices; track c.who) {
          <label><input type="radio" name="answers" [checked]="who() === c.who" (change)="who.set(c.who)" /><span><strong>{{ c.label }}</strong><small>{{ c.help }}</small></span></label>
        }
      </fieldset>
      <label><input type="checkbox" [checked]="other()" (change)="other.set(!other())" /><span>{{ otherLabel() }}</span></label>
      <div><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed()" why="Changez un choix pour enregistrer." (press)="save()" /></div>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    p { margin: 0; color: var(--hy-ink-2); max-width: 70ch; }
    fieldset { display: grid; gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { padding: 0; font-weight: 600; }
    label { display: flex; align-items: flex-start; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    input { flex: none; width: 20px; height: 20px; margin: 2px 0 0; accent-color: var(--hy-brand); }
    span { display: grid; }
    small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class DeliverySettingComponent {
  private readonly api = inject(DeliverySettingService);
  private readonly msgs = inject(MessageService);
  protected readonly choices = CHOICES;
  protected readonly saved = signal<DeliverySetting | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly who = signal<Answers>('ORDERER');
  protected readonly other = signal(true);
  protected readonly otherLabel = computed(() => CHOICES.find(c => c.who === this.who())!.other);
  protected readonly changed = computed(() => this.saved()?.answers !== this.who() || this.saved()?.tellOther !== this.other());

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.read().subscribe({ next: s => this.show(s), error: () => this.failed.set(true) });
  }

  protected save(): void {
    this.busy.set(true);
    this.api.change({ answers: this.who(), tellOther: this.other() }).subscribe({
      next: s => { this.busy.set(false); this.show(s); this.msgs.add({ severity: 'success', summary: 'Réglage des livraisons enregistré' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.'), life: 10000 }); },
    });
  }

  private show(s: DeliverySetting): void {
    this.saved.set(s);
    this.who.set(s.answers);
    this.other.set(s.tellOther);
  }
}
