import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { sourceLook } from '../source/source-words';
import { Decision, REFUSALS, actWord, nameOf } from './decision.api';

/** One payment to decide: who, how much, for what, the document, what to check. « Valider » and « Refuser » are in the line. */
@Component({
  selector: 'app-decision-card',
  imports: [ButtonComponent, FieldComponent, IconComponent, MoneyComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let v = d();
    <div class="facts">
      <h3><span>{{ name() }}</span> <hydra-money [value]="v.amount" [unit]="true" /></h3>
      <p>{{ about() }}</p>
      <p>{{ asked() }}</p>
      <div class="tags">
        @if (look(); as l) { <hydra-status [tone]="l.tone" [label]="v.invoice ? 'Facture ' + v.invoice : l.label" [icon]="l.tone === 'ok' ? 'ok' : undefined" /> }
        @if (v.late) { <hydra-status tone="bad" label="En retard" /> }
        @if (v.documentId) { <hydra-button kind="quiet" icon="document" label="Voir le document" [link]="'/documents/' + v.documentId" /> }
        <hydra-button kind="quiet" icon="open" label="Détails" [link]="'/processus/etapes/' + v.stepInstanceId + '/validation'" />
      </div>
      @if (!v.mine) { <p class="note other"><hydra-icon name="info" /> <span>Cette étape est celle d'une autre personne. Elle la voit aussi dans son travail.</span></p> }
      @for (w of v.warnings; track w.text) {
        <p class="note" [class.stop]="w.level === 'BLOCK'"><hydra-icon [name]="w.level === 'BLOCK' ? 'refused' : 'late'" /> <span><b>{{ w.level === 'BLOCK' ? 'À régler d\\'abord.' : 'À vérifier.' }}</b> {{ w.text }}</span></p>
      }
      @if (v.reason) { <p>Raison écrite : « {{ v.reason }} »</p> }
    </div>
    @if (!refusing()) {
      <div class="acts">
        <hydra-button label="Refuser" icon="close" [disabled]="busy()" (press)="refusing.set(true)" />
        <hydra-button [kind]="v.mine ? 'main' : 'plain'" icon="approve" [label]="word(v)" [busy]="busy()" [disabled]="!v.canApprove" (press)="approve.emit()" />
      </div>
    } @else {
      <div class="why" role="group" [attr.aria-label]="'Refuser le paiement de ' + name()">
        <div class="quick">@for (r of reasons; track r) { <button type="button" [attr.aria-pressed]="why() === r" (click)="why.set(r)">{{ r }}</button> }</div>
        <hydra-field label="Pourquoi ? La personne lira votre réponse." [for]="id" [error]="tried() && !why().trim() ? 'Dites pourquoi, en quelques mots.' : ''">
          <input class="hy-input" [id]="id" maxlength="300" [value]="why()" (input)="why.set($any($event.target).value)" (keydown.enter)="refuse()" />
        </hydra-field>
        <div class="acts">
          <hydra-button kind="quiet" label="Annuler" [disabled]="busy()" (press)="refusing.set(false)" />
          <hydra-button kind="danger" icon="close" label="Refuser ce paiement" [busy]="busy()" (press)="refuse()" />
        </div>
      </div>
    }
    @if (error()) { <p class="note stop" role="alert"><hydra-icon name="refused" /> <span><b>Pas enregistré.</b> {{ error() }}</span></p> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: var(--hy-3) var(--hy-4); align-items: center; padding: var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    :host:last-child { border-bottom: 0; }
    .facts { display: grid; gap: var(--hy-1); }
    h3 { display: flex; flex-wrap: wrap; gap: 0 var(--hy-3); margin: 0; font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    p { margin: 0; padding: 0; color: var(--hy-ink-2); overflow-wrap: anywhere; }
    .tags, .acts, .quick { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .note { display: flex; gap: var(--hy-2); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-ink); }
    .note hydra-icon, .note b { color: var(--hy-wait); }
    .other { background: var(--hy-info-soft); } .other hydra-icon { color: var(--hy-info); }
    .stop { background: var(--hy-bad-soft); } .stop hydra-icon, .stop b { color: var(--hy-bad); }
    .why, [role=alert] { grid-column: 1 / -1; display: grid; gap: var(--hy-3); } [role=alert] { display: flex; }
    .why .acts { justify-content: flex-end; }
    .quick button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .quick button[aria-pressed=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    .quick button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    @media (max-width: 640px) { :host { grid-template-columns: minmax(0, 1fr); } .acts hydra-button { flex: 1; } }
  `,
})
export class DecisionCardComponent {
  private static count = 0;
  readonly d = input.required<Decision>();
  readonly busy = input(false);
  readonly error = input('');
  readonly approve = output<void>();
  readonly refused = output<string>();

  protected readonly id = `dec-${++DecisionCardComponent.count}`;
  protected readonly reasons = REFUSALS;
  protected readonly word = actWord;
  protected readonly refusing = signal(false);
  protected readonly tried = signal(false);
  protected readonly why = signal('');
  protected readonly name = computed(() => nameOf(this.d()));
  protected readonly look = computed(() => { const s = this.d().source; return s ? sourceLook(s) : null; });
  protected readonly about = computed(() => [this.d().payee ? this.d().label : null, this.d().projectName, this.d().accountName ? 'depuis ' + this.d().accountName : null]
    .filter(Boolean).join(' · '));
  protected readonly asked = computed(() => [this.d().askedBy ? 'Demandé par ' + this.d().askedBy : null,
    this.d().since ? 'le ' + new Date(this.d().since!).toLocaleDateString('fr-FR') : null, 'étape « ' + this.d().stepName + ' »'].filter(Boolean).join(' · '));

  protected refuse(): void {
    this.tried.set(true);
    if (!this.busy() && this.why().trim()) this.refused.emit(this.why().trim());
  }
}
