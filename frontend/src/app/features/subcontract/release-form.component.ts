import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlPoint } from '@app/core/services/control.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ReleaseBasis, Detail, SubcontractApi } from './subcontract.api';

const BASES: ChoiceOption[] = [
  { value: 'RECEPTION_DEFINITIVE', label: 'Réception définitive', icon: 'approve' },
  { value: 'CAUTION', label: 'Caution bancaire', icon: 'bank' },
];

/**
 * « Libérer la retenue » (spec ST17): at the réception définitive (after validated work), or against a bank guarantee that replaces it
 * (even before any work). The day and the paper that proves it are kept; the retention then becomes due and « Faire le bon » pays it.
 */
@Component({
  selector: 'app-release-form',
  imports: [ButtonComponent, ChoiceComponent, ControlPointsComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Libérer la retenue de garantie" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="amount">Retenue gardée : <strong>{{ money(kept()) }} TND</strong>. Libérée, elle devient due au sous-traitant.</p>
        <hydra-choice label="Pourquoi la libérer ?" [options]="bases" [value]="basis()" (valueChange)="pick($event)" />
        <hydra-field label="Libérée le" for="rl-date" [error]="tried() && !on() ? 'Indiquez la date.' : null"
                     [help]="basis() === 'CAUTION' ? 'Le jour où la caution a été remise.' : 'Le jour du procès-verbal de réception définitive.'">
          <hydra-date-input inputId="rl-date" [value]="on()" (valueChange)="on.set($event); dirty.set(true)" />
        </hydra-field>
        <hydra-field [label]="basis() === 'CAUTION' ? 'N° de la caution' : 'N° du procès-verbal'" for="rl-ref" [optional]="basis() !== 'CAUTION'"
                     [error]="tried() && basis() === 'CAUTION' && !ref().trim() ? 'Écrivez le numéro de la caution bancaire.' : null"
                     [help]="basis() === 'CAUTION' ? 'Par exemple : CB-2026-118, banque et montant dans le dossier.' : 'Par exemple : PV n° 12.'">
          <input #r id="rl-ref" class="hy-input" maxlength="80" [value]="ref()" (input)="ref.set(r.value); dirty.set(true)" />
        </hydra-field>
        @if (basis() === 'RECEPTION_DEFINITIVE') {
          <p class="hint">Marchés publics : la retenue est rendue quatre mois après la réception définitive, sauf caution (décret 2014-1039, art. 111–112).
            Votre contrat avec le sous-traitant peut dire autre chose.</p>
        }
        @if (!ref().trim() && basis() === 'RECEPTION_DEFINITIVE') { <hydra-control-points [points]="points()" [(reason)]="reason" /> }
      </div>
      <hydra-button foot kind="main" icon="approve" label="Libérer la retenue" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .amount { margin: 0; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class ReleaseFormComponent {
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  readonly saved = output<void>();

  protected readonly bases = BASES;
  protected readonly money = moneyText;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly basis = signal<ReleaseBasis>('RECEPTION_DEFINITIVE');
  protected readonly on = signal('');
  protected readonly ref = signal('');
  /** Without the number of the PV: what the company says of it. */
  protected readonly points = signal<ControlPoint[]>([]);
  protected readonly reason = signal('');
  protected readonly kept = computed(() => this.detail()?.account.retention ?? 0);

  show(d: Detail, today: string): void {
    this.detail.set(d);
    this.basis.set(d.validatedCount ? 'RECEPTION_DEFINITIVE' : 'CAUTION');
    this.on.set(today);
    this.ref.set('');
    this.reason.set('');
    this.points.set([]);
    this.api.releasePoints(d.contract.id).subscribe({ next: p => this.points.set(p), error: () => this.points.set([]) });
    this.tried.set(false);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected pick(v: string): void { this.basis.set(v as ReleaseBasis); this.dirty.set(true); }

  protected save(): void {
    this.tried.set(true);
    const d = this.detail()!, ref = this.ref().trim();
    if (!this.on() || (this.basis() === 'CAUTION' && !ref)) return;
    const bare = !ref && this.basis() === 'RECEPTION_DEFINITIVE';
    if (bare && !mayGoOn(this.points(), this.reason())) return;
    this.busy.set(true);
    this.api.release(d.contract.id, { receivedOn: this.on(), basis: this.basis(), reference: ref || null, version: d.contract.version, reason: bare ? this.reason().trim() || null : null }).subscribe({
      next: () => {
        this.busy.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: 'Retenue de garantie libérée' });
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non libérée', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
