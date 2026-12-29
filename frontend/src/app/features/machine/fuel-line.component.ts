import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { num, qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { FuelApi, FuelRow, fuelSentence, fuelSource, monthText } from './fuel.api';

/** The usual answers: one press writes the text, the person may complete it. */
const READY = ['Terrain dur', 'Heures pas toutes écrites', 'A servi à un autre engin', 'Reste dans le réservoir', 'Fuite ou perte'];
const READY_STORE = ['Groupe ou pompe sans fiche', 'Litres pas écrits sur la fiche', 'Reste dans la citerne du chantier'];

/** T41 (GL6, GL7) one line of « Gasoil »: why HYDRA asks, the answer of a person, and what this machine burns in one hour. */
@Component({
  selector: 'app-fuel-line',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="reason() !== was() || burns() !== burnsWas()">
      @if (row(); as r) {
        <div class="form">
          <p class="say">{{ sentence(r) }}</p>
          @if (source(r); as s) { <p class="hint">{{ s }}</p> }
          @if (r.reason) { <p class="told"><strong>{{ r.state === 'TOLD' ? 'Expliqué' : 'Expliqué avant, mais l\\'écart a grandi' }} :</strong> {{ r.reason }}<small>{{ r.by }}, le {{ day(r.at!.slice(0, 10)) }}</small></p> }
          @if (asks()) {
            @if (r.mayTell) {
              <section aria-label="Explication">
                <h3>Où sont passés ces {{ qty(r.gap!) }} L ?</h3>
                <div class="ready">@for (w of ready(); track w) { <hydra-button [label]="w" (press)="reason.set(w)" /> }</div>
                <hydra-field label="Explication" for="fu-why"><input #w id="fu-why" class="hy-input" maxlength="300" autocomplete="off" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field>
                <p class="hint">Elle couvre ces {{ qty(r.gap!) }} L. Si l'écart grandit, la question revient.</p>
              </section>
            } @else { <p class="hint">Le conducteur ou le chef de chantier peut l'expliquer.</p> }
          }
          @if (r.machineId) {
            @if (maySay) {
              <section aria-label="Litres par heure">
                <hydra-field label="Combien de litres cet engin prend par heure ?" for="fu-burns" [optional]="true" help="Écrivez le chiffre du carnet de l'engin. Vide : HYDRA compare avec ses autres mois.">
                  <input #b id="fu-burns" class="hy-input" inputmode="decimal" autocomplete="off" [value]="burns()" (input)="burns.set(b.value)" /></hydra-field>
                <hydra-button icon="fuel" [label]="burns().trim() ? 'Comparer avec ' + burns().trim() + ' L par heure' : 'Comparer avec ses autres mois'" [disabled]="burns().trim() === burnsWas()" why="Écrivez un autre nombre de litres." [busy]="busy()" (press)="saveBurns()" />
              </section>
            }
            <a [routerLink]="['/engins', r.machineId]">Voir les jours de {{ r.machine }}</a>
          }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      @if (asks() && row()?.mayTell) { <hydra-button foot kind="main" icon="ok" [label]="'Enregistrer l\\'explication, ' + qty(row()!.gap) + ' L'" [busy]="busy()" [disabled]="reason().trim().length < 3 || reason().trim() === was()" why="Écrivez l'explication." (press)="save()" /> }
    </hydra-panel>
  `,
  styles: `
    .form, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); justify-items: start; }
    .form { gap: var(--hy-4); }
    section { width: 100%; padding: var(--hy-3) 0 0; border-top: 1px solid var(--hy-line); }
    hydra-field, .told { width: 100%; }
    p, h3 { margin: 0; overflow-wrap: anywhere; }
    h3 { font-size: var(--hy-text-l); }
    .say { font-size: var(--hy-text-l); font-weight: 600; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    .ready { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
    a { color: var(--hy-brand); font-weight: 600; }
  `,
})
export class FuelLineComponent {
  readonly saved = output<string>();
  private readonly api = inject(FuelApi);
  private month = '';
  private id = '';
  protected readonly maySay = inject(AuthService).can(PERM.MACHINE_REPAIR);
  protected readonly open = signal(false);
  protected readonly row = signal<FuelRow | null>(null);
  protected readonly reason = signal('');
  protected readonly was = signal('');
  protected readonly burns = signal('');
  protected readonly burnsWas = signal('');
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly asks = computed(() => ['LEFT', 'NO_HOURS', 'TOLD'].includes(this.row()?.state ?? ''));
  protected readonly ready = computed(() => this.row()?.machineId ? READY : READY_STORE);
  protected readonly title = computed(() => this.row() ? `${this.row()!.machine}, ${this.row()!.project}` : 'Gasoil');
  protected readonly sentence = fuelSentence;
  protected readonly source = fuelSource;
  protected readonly qty = qty;
  protected readonly day = dateText;

  show(r: FuelRow, month: string): void {
    this.id = crypto.randomUUID();
    this.month = month;
    this.row.set(r);
    this.was.set(r.state === 'TOLD' ? r.reason ?? '' : '');
    this.reason.set(this.was());
    this.burnsWas.set(r.from === 'SAID' ? qty(r.perHour!) : '');
    this.burns.set(this.burnsWas());
    this.problem.set('');
    this.open.set(true);
  }

  protected save(): void {
    const r = this.row()!;
    if (this.busy()) return;
    this.send(this.api.tell({ id: this.id, projectId: r.projectId, machineId: r.machineId, month: this.month + '-01', litres: r.gap!, after: r.wordId, reason: this.reason().trim() }),
      `Les ${qty(r.gap!)} L de ${monthText(this.month)} sont expliqués.`);
  }

  protected saveBurns(): void {
    const text = this.burns().trim(), n = text ? num(text) : null;
    if (text && (n == null || Number.isNaN(n) || n <= 0)) { this.problem.set('Écrivez un nombre de litres, par exemple 12,5.'); return; }
    this.send(this.api.burns(this.row()!.machineId!, n), n === null ? 'HYDRA compare maintenant avec ses autres mois.' : `HYDRA compare maintenant avec ${qty(n)} L par heure.`);
  }

  private send(call: ReturnType<FuelApi['tell']>, done: string): void {
    this.busy.set(true);
    this.problem.set('');
    call.subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.saved.emit(done); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez : ce ne sera pas écrit deux fois.')); },
    });
  }
}
