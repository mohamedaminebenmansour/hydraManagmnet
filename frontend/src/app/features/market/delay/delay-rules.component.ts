import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Cause, CauseRequest, DelayApi, Rules } from './delay.api';
import { shown, typed } from './delay-words';

type Num = 'requestDays' | 'answerDays' | 'reserveDays' | 'warnDays' | 'urgentDays' | 'penaltyRate' | 'penaltyCap';
const FIELDS: { key: Num; label: string; max: number; decimals?: number }[] = [
  { key: 'warnDays', label: 'Première alerte : jours avant la fin', max: 365 }, { key: 'urgentDays', label: 'Alerte urgente : jours avant la fin', max: 365 },
  { key: 'requestDays', label: 'Jours pour demander un arrêt', max: 365 }, { key: 'answerDays', label: 'Jours pour la réponse du client', max: 365 },
  { key: 'reserveDays', label: 'Jours pour des réserves sur un ordre', max: 365 }, { key: 'penaltyRate', label: 'Pénalité par jour (‰)', max: 100, decimals: 3 },
  { key: 'penaltyCap', label: 'Plafond des pénalités (%)', max: 100, decimals: 2 },
];
const EMPTY: CauseRequest = { label: '', claimable: true, weather: false, byClient: false, active: true };

/** T94 (DA10): the rules a company changes itself. A contract that says something else keeps it on its own card. */
@Component({
  selector: 'app-delay-rules',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règles des délais et des arrêts" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="hint">Elles remplissent chaque nouvelle fiche contrat. Une fiche déjà enregistrée garde ses propres jours et ses propres taux. Les deux alertes valent tout de suite pour tous.</p>
        <div class="two">
          @for (f of fields; track f.key) {
            <hydra-field [label]="f.label" [for]="'dr-' + f.key" [error]="tried() && bad(f.key) ? 'Un nombre entre 0 et ' + f.max + '.' : ''">
              <input #i [id]="'dr-' + f.key" class="hy-input num" inputmode="decimal" [value]="text()[f.key]" (input)="put(f.key, i.value)" /></hydra-field>
          }
          <hydra-field label="Le délai commence" for="dr-rule"><select #r id="dr-rule" class="hy-input" (change)="rule.set($any(r.value)); dirty.set(true)">
            <option value="DAY_AFTER" [selected]="rule() === 'DAY_AFTER'">Le lendemain de l'ordre</option><option value="SAME_DAY" [selected]="rule() === 'SAME_DAY'">Le jour de l'ordre</option></select></hydra-field>
          <hydra-field label="Demande sans preuve" for="dr-proof" help="Photo ou journal, et le chiffre de pluie ou de vent."><select #m id="dr-proof" class="hy-input" (change)="mode.set($any(m.value)); dirty.set(true)">
            <option value="WARN" [selected]="mode() === 'WARN'">Avertir</option><option value="BLOCK" [selected]="mode() === 'BLOCK'">Bloquer</option></select></hydra-field>
        </div>
        <hydra-button kind="main" icon="ok" label="Enregistrer les règles" [busy]="busy()" (press)="save()" />

        <h3>Causes d'arrêt</h3>
        <ul>
          @for (c of causes(); track c.id) {
            <li [class.off]="!c.active"><span><strong>{{ c.label }}</strong><small>{{ say(c) }}</small></span><hydra-button icon="sign" label="Modifier" (press)="pick(c)" /></li>
          }
        </ul>
        <section class="cause">
          <hydra-field [label]="editing() ? 'Nom de la cause' : 'Nouvelle cause'" for="dr-label"><input #l id="dr-label" class="hy-input" maxlength="80" [value]="cause().label" (input)="set({ label: l.value })" /></hydra-field>
          <label class="tick"><input type="checkbox" [checked]="cause().claimable" (change)="set({ claimable: !cause().claimable })" /> Donne droit à des jours</label>
          <label class="tick"><input type="checkbox" [checked]="cause().weather" (change)="set({ weather: !cause().weather })" /> Cause météo : la preuve demande un chiffre</label>
          <label class="tick"><input type="checkbox" [checked]="cause().byClient" (change)="set({ byClient: !cause().byClient })" /> Causé par le client : une indemnité peut aussi être demandée</label>
          @if (editing()) { <label class="tick"><input type="checkbox" [checked]="cause().active" (change)="set({ active: !cause().active })" /> Proposée dans la liste</label> }
          <div class="acts"><hydra-button icon="ok" [label]="editing() ? 'Enregistrer la cause' : 'Ajouter la cause'" [disabled]="cause().label.trim().length < 2" why="Écrivez le nom de la cause." [busy]="busy()" (press)="saveCause()" />
            @if (editing()) { <hydra-button label="Annuler" (press)="pick(null)" /> }</div>
        </section>
      </div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); justify-items: stretch; }
    .form > hydra-button { justify-self: start; }
    h3, p, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: end; }
    .num { text-align: end; }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li.off { opacity: .6; }
    small, .hint { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .cause { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .tick { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); }
    .tick input { width: 20px; height: 20px; margin: 0; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class DelayRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  private version = 0;
  protected readonly fields = FIELDS;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly text = signal<Record<Num, string>>({} as Record<Num, string>);
  protected readonly rule = signal<Rules['startRule']>('DAY_AFTER');
  protected readonly mode = signal<Rules['proofMode']>('WARN');
  protected readonly causes = signal<Cause[]>([]);
  protected readonly editing = signal<string | null>(null);
  protected readonly cause = signal<CauseRequest>(EMPTY);

  show(): void { this.pick(null); this.load(() => this.open.set(true)); }

  private load(then: () => void): void {
    this.api.options().subscribe({
      next: o => {
        this.version = o.settings.version;
        this.text.set(Object.fromEntries(FIELDS.map(f => [f.key, shown(o.settings[f.key])])) as Record<Num, string>);
        this.rule.set(o.settings.startRule);
        this.mode.set(o.settings.proofMode);
        this.causes.set(o.causes);
        this.tried.set(false);
        this.dirty.set(false);
        then();
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Lecture impossible', detail: 'Réessayez dans un instant.' }),
    });
  }

  protected say(c: Cause): string {
    return [c.claimable ? 'Donne droit à des jours' : 'À notre charge', c.weather ? 'chiffre demandé' : '', c.byClient ? 'causé par le client' : '', c.active ? '' : 'plus proposée'].filter(Boolean).join(' · ');
  }

  protected put(k: Num, v: string): void { this.text.update(t => ({ ...t, [k]: v })); this.dirty.set(true); }
  private value(k: Num): number | null { const f = FIELDS.find(x => x.key === k)!; return typed(this.text()[k] ?? '', f.max, f.decimals); }
  protected bad(k: Num): boolean { const v = this.value(k); return v === null || Number.isNaN(v); }

  protected set(part: Partial<CauseRequest>): void { this.cause.update(c => ({ ...c, ...part })); }
  protected pick(c: Cause | null): void {
    this.editing.set(c?.id ?? null);
    this.cause.set(c ? { label: c.label, claimable: c.claimable, weather: c.weather, byClient: c.byClient, active: c.active } : EMPTY);
  }

  protected save(): void {
    this.tried.set(true);
    if (FIELDS.some(f => this.bad(f.key)) || this.busy()) return;
    this.busy.set(true);
    const n = (k: Num) => this.value(k)!;
    this.api.saveRules({ requestDays: n('requestDays'), answerDays: n('answerDays'), reserveDays: n('reserveDays'), warnDays: n('warnDays'), urgentDays: n('urgentDays'), penaltyRate: n('penaltyRate'),
      penaltyCap: n('penaltyCap'), proofMode: this.mode(), startRule: this.rule(), version: this.version }).subscribe({ next: () => this.done('Règles enregistrées'), error: e => this.fail(e) });
  }

  protected saveCause(): void {
    this.busy.set(true);
    this.api.saveCause(this.editing(), this.cause()).subscribe({
      next: () => { this.busy.set(false); this.pick(null); this.msgs.add({ severity: 'success', summary: 'Cause enregistrée' }); this.api.options().subscribe(o => this.causes.set(o.causes)); this.saved.emit(); },
      error: e => this.fail(e),
    });
  }

  private done(summary: string): void { this.busy.set(false); this.msgs.add({ severity: 'success', summary }); this.load(() => {}); this.saved.emit(); }
  private fail(e: unknown): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.') }); }
}
