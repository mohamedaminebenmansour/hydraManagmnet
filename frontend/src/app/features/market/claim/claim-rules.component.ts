import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { shown, typed } from '../delay/delay-words';
import { ClaimApi, ClaimRules, Rate } from './claim.api';

/** R-54-12 (AR7): the limits and the interest rates of the company. HYDRA gives no rate: the person copies it from the central bank. */
@Component({
  selector: 'app-claim-rules',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règles des réclamations" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <h3>Taux d'intérêt de retard</h3>
        <p class="hint">Recopiez le taux du marché monétaire publié par la Banque centrale, avec le jour où il commence. Un retard ancien garde l'ancien taux.</p>
        @if (rates().length) {
          <ul>@for (r of rates(); track r.id) {
            <li><span><strong>{{ num(r.rate) }} % par an</strong><small>À partir du {{ day(r.startsOn) }}</small></span><hydra-button kind="quiet" icon="remove" label="Retirer" (press)="run(api.removeRate(r.id), 'Taux retiré')" /></li>
          }</ul>
        } @else { <p class="hint"><strong>Aucun taux : les intérêts ne peuvent pas être calculés.</strong></p> }
        <div class="two">
          <hydra-field label="À partir du" for="cr-from"><hydra-date-input inputId="cr-from" [value]="from()" (valueChange)="from.set($event)" /></hydra-field>
          <hydra-field label="Taux par an (%)" for="cr-rate" [error]="rate() && !rateOk() ? 'Un nombre comme 7,99.' : ''"><input #r id="cr-rate" class="hy-input num" inputmode="decimal" [value]="rate()" (input)="rate.set(r.value)" /></hydra-field>
        </div>
        <hydra-button icon="add" label="Ajouter ce taux" [disabled]="!from() || !rateOk()" why="Écrivez le taux et sa date." [busy]="busy()" (press)="run(api.addRate(from(), rateValue()!), 'Taux ajouté')" />

        <h3>Limites</h3>
        <div class="two">
          <hydra-field label="Jours entre l'offre et l'ordre de commencer" for="cr-days" help="Au-delà, l'actualisation des prix est proposée. Marchés publics : 120.">
            <input #d id="cr-days" class="hy-input num" inputmode="numeric" [value]="days()" (input)="days.set(d.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="Jours pour la réponse du client" for="cr-answer"><input #a id="cr-answer" class="hy-input num" inputmode="numeric" [value]="answer()" (input)="answer.set(a.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="Intérêts proposés à partir de (TND)" for="cr-min" help="En dessous, HYDRA attend."><input #m id="cr-min" class="hy-input num" inputmode="decimal" [value]="min()" (input)="min.set(m.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="L'année compte" for="cr-year"><select #y id="cr-year" class="hy-input" (change)="year.set(+y.value); dirty.set(true)">
            <option value="365" [selected]="year() === 365">365 jours</option><option value="360" [selected]="year() === 360">360 jours</option></select></hydra-field>
        </div>
        @if (bad()) { <p class="bad" role="alert">Vérifiez les nombres.</p> }
        <hydra-button kind="main" icon="ok" label="Enregistrer les limites" [disabled]="bad()" why="Écrivez un nombre dans chaque case." [busy]="busy()" (press)="save()" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .form > hydra-button { justify-self: start; }
    h3, p, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .num { text-align: end; }
    ul { padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    small, .hint { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class ClaimRulesComponent {
  readonly saved = output<void>();
  protected readonly api = inject(ClaimApi);
  private readonly msgs = inject(MessageService);
  private version = 0;
  protected readonly day = dateText;
  protected readonly num = shown;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly rates = signal<Rate[]>([]);
  protected readonly from = signal('');
  protected readonly rate = signal('');
  protected readonly days = signal('');
  protected readonly answer = signal('');
  protected readonly min = signal('');
  protected readonly year = signal(365);
  protected readonly rateValue = computed(() => typed(this.rate(), 100, 3));
  protected readonly rateOk = computed(() => { const v = this.rateValue(); return v !== null && !Number.isNaN(v); });
  protected readonly bad = computed(() => [typed(this.days(), 3650), typed(this.answer(), 365), typed(this.min(), 1e12, 3)].some(v => v === null || Number.isNaN(v)));

  show(): void { this.from.set(''); this.rate.set(''); this.load(); this.open.set(true); }

  private load(): void {
    this.api.options().subscribe({
      next: o => { this.rates.set(o.rates); this.fill(o.settings); },
      error: () => this.msgs.add({ severity: 'error', summary: 'Lecture impossible', detail: 'Réessayez dans un instant.' }),
    });
  }

  private fill(s: ClaimRules): void {
    this.version = s.version;
    this.days.set(String(s.updateDays));
    this.answer.set(String(s.answerDays));
    this.min.set(shown(s.minAmount));
    this.year.set(s.yearDays);
    this.dirty.set(false);
  }

  protected save(): void {
    this.run(this.api.saveRules({ updateDays: typed(this.days(), 3650)!, answerDays: typed(this.answer(), 365)!, minAmount: typed(this.min(), 1e12, 3)!, yearDays: this.year(), version: this.version }), 'Limites enregistrées');
  }

  protected run(call: Observable<void>, summary: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.from.set(''); this.rate.set(''); this.msgs.add({ severity: 'success', summary }); this.load(); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
