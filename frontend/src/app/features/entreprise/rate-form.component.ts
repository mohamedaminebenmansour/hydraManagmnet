import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { RATE_LABELS, RateKind, RateTarget, TaxRateService } from '@app/core/services/tax-rate.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

const read = (t: string) => (/^\d+([.,]\d{1,2})?$/.test(t.trim()) ? Number(t.trim().replace(',', '.')) : NaN);

/** « Changer un taux » (TX1 to TX4): the rate, its first day, then exactly what it touches, ticked or not. Nothing is applied that was not shown. */
@Component({
  selector: 'app-rate-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Changer un taux" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-choice label="Quel taux" [options]="kinds" [value]="kind()" (valueChange)="setKind($any($event))" />
        <div class="two">
          <hydra-field label="Nouveau taux (%)" for="tr-rate" [error]="tried() && rateBad() ? 'Entre 0 et ' + words[kind()].max + '.' : ''" [help]="words[kind()].help">
            <input #r id="tr-rate" class="hy-input num" inputmode="decimal" maxlength="6" [value]="rate()" (input)="rate.set(r.value); changed()" />
          </hydra-field>
          <hydra-field label="À partir du" for="tr-from" [error]="tried() && !from() ? 'Indiquez le premier jour.' : ''" help="Les papiers d'avant gardent leur taux.">
            <hydra-date-input inputId="tr-from" [value]="from()" (valueChange)="from.set($event); changed()" />
          </hydra-field>
        </div>
        <hydra-field label="Texte qui le change" for="tr-reason" [error]="tried() && reason().trim().length < 3 ? 'Écrivez la loi ou l\\'attestation.' : ''" help="Par exemple : loi de finances 2027, art. 12.">
          <input #t id="tr-reason" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(t.value); dirty.set(true)" />
        </hydra-field>
        <hydra-choice label="Pour qui" [options]="scopes" [value]="general() ? 'ALL' : 'SOME'" (valueChange)="setGeneral($any($event) === 'ALL')" />

        @if (targets(); as list) {
          <h3>Marchés et contrats en cours</h3>
          @if (!list.length) { <p class="hint">Aucun marché ni contrat en cours n'est concerné.</p> }
          @else {
            <ul>
              @for (x of list; track x.id) {
                <li>
                  <label><input type="checkbox" [checked]="chosen().has(x.id)" (change)="tick(x.id)" />
                    <span><strong>{{ x.label }}</strong><small>{{ x.market ? 'Marché client' : 'Sous-traitance' }} · {{ x.project }} · {{ percent(x.now) }} aujourd'hui</small>
                      @if (x.after) { <small class="wait"><hydra-icon name="waiting" /> Un papier existe déjà au {{ day(x.after) }} : nouveau taux dès le {{ day(x.from) }}.</small> }
                      @if (!x.usual) { <small class="wait"><hydra-icon name="info" /> Son taux est particulier : vérifiez avant de cocher.</small> }
                    </span></label>
                </li>
              }
            </ul>
          }
        } @else { <p class="hint">Écrivez le taux et sa date : HYDRA montre les marchés et contrats concernés.</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="saveLabel()" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .num { text-align: end; }
    h3, p, ul { margin: 0; }
    h3 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    label { display: flex; gap: var(--hy-3); align-items: flex-start; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); cursor: pointer; }
    input[type=checkbox] { width: 20px; height: 20px; flex: none; accent-color: var(--hy-brand); }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    small.wait { color: var(--hy-wait); font-weight: 600; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class RateFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(TaxRateService);
  private readonly msgs = inject(MessageService);
  private readonly ask = new Subject<void>();

  protected readonly words = RATE_LABELS;
  protected readonly kinds: ChoiceOption[] = [{ value: 'VAT', label: 'TVA', icon: 'taxes' }, { value: 'CLIENT_RS', label: 'Retenue à la source', icon: 'money' }, { value: 'CLIENT_VAT', label: 'Retenue de TVA', icon: 'receive' }];
  protected readonly scopes: ChoiceOption[] = [{ value: 'ALL', label: 'Toute la société', icon: 'manage' }, { value: 'SOME', label: 'Seulement ce que je coche', icon: 'approve' }];
  protected readonly open = signal(false);
  protected readonly kind = signal<RateKind>('VAT');
  protected readonly rate = signal('');
  protected readonly from = signal('');
  protected readonly reason = signal('');
  protected readonly general = signal(true);
  protected readonly targets = signal<RateTarget[] | null>(null);
  protected readonly chosen = signal<ReadonlySet<string>>(new Set());
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly day = dateText;
  protected readonly percent = (v: number) => String(v).replace('.', ',') + '\u00a0%';
  protected readonly rateBad = computed(() => { const v = read(this.rate()); return Number.isNaN(v) || v > RATE_LABELS[this.kind()].max; });
  protected readonly saveLabel = computed(() => { const n = this.chosen().size; return 'Enregistrer le taux' + (n ? ` pour ${n === 1 ? '1 marché ou contrat' : n + ' marchés ou contrats'}` : ''); });

  constructor() {
    this.ask.pipe(debounceTime(300), switchMap(() => (this.rateBad() || !this.from() ? of(null)
      : this.api.targets(this.kind(), this.from(), read(this.rate())).pipe(catchError(() => of(null))))), takeUntilDestroyed(inject(DestroyRef))).subscribe(list => {
      this.targets.set(list);
      this.tickUsual();
    });
  }

  show(): void {
    this.kind.set('VAT');
    this.rate.set('');
    this.from.set('');
    this.reason.set('');
    this.general.set(true);
    this.targets.set(null);
    this.chosen.set(new Set());
    this.tried.set(false);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected setKind(k: RateKind): void { this.kind.set(k); this.changed(); }

  /** « Toute la société » ticks the usual ones; « seulement ce que je coche » starts with nothing. */
  protected setGeneral(all: boolean): void { this.general.set(all); this.dirty.set(true); this.tickUsual(); }

  /** What was shown is no longer true: the list comes back with the new answer. */
  protected changed(): void { this.dirty.set(true); this.targets.set(null); this.chosen.set(new Set()); this.ask.next(); }

  protected tick(id: string): void { this.chosen.update(c => { const s = new Set(c); if (!s.delete(id)) s.add(id); return s; }); this.dirty.set(true); }

  private tickUsual(): void { this.chosen.set(new Set(this.general() ? (this.targets() ?? []).filter(t => t.usual).map(t => t.id) : [])); }

  protected save(): void {
    this.tried.set(true);
    if (this.rateBad() || !this.from() || this.reason().trim().length < 3) return;
    if (!this.targets()) { this.msgs.add({ severity: 'warn', summary: 'Un instant', detail: 'HYDRA cherche les marchés et contrats concernés.' }); this.ask.next(); return; }
    this.busy.set(true);
    this.api.save({ kind: this.kind(), rate: read(this.rate()), from: this.from(), general: this.general(), reason: this.reason().trim(), records: [...this.chosen()] }).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Taux enregistré' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Taux non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
