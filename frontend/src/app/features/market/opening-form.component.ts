import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Detail, MarketApi, OpeningPreview, OpeningRequest } from './market.api';
import { qtyText, readNumber } from './market-words';

type Kept = 'retention' | 'advanceRepaid' | 'rs' | 'vatWithheld';
type Field = Kept | 'number' | 'received' | 'note' | 'reason';
const EMPTY: Record<Field, string> = { number: '', retention: '', advanceRepaid: '', rs: '', vatWithheld: '', received: '', note: '', reason: '' };
const KEPT: { key: Kept; label: string }[] = [
  { key: 'retention', label: 'Retenue de garantie' }, { key: 'advanceRepaid', label: 'Avance remboursée' },
  { key: 'rs', label: 'Retenue à la source' }, { key: 'vatWithheld', label: 'Retenue de TVA' },
];
const text = (v: number) => (v ? String(v).replace('.', ',') : '');

/**
 * « Situation de départ » of a client market already running (T55, SD1 to SD8): the cumul and the amounts of the last décompte. The retentions are
 * proposed by the rates of the market; what is typed from the paper wins. The balance is shown before saving (DS-06).
 */
@Component({
  selector: 'app-market-opening-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Situation de départ" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="hint">Ce qui a été fait <strong>avant HYDRA</strong>, à un jour précis : recopiez le dernier décompte et ce que le client a versé. La suite se saisit normalement.</p>
        @if (locked()) { <p class="warn"><hydra-icon name="info" /> Un décompte existe après cette situation : seul le montant encaissé se corrige, avec le motif.</p> }
        <div class="two">
          <hydra-field label="Situation au" for="mo-day" help="Le jour du dernier décompte.">
            <hydra-date-input inputId="mo-day" [value]="day()" [disabled]="locked()" (valueChange)="day.set($event); changed()" />
          </hydra-field>
          <hydra-field label="N° du dernier décompte" for="mo-number" help="Le prochain suivra ce numéro.">
            <input #n id="mo-number" class="hy-input num" inputmode="numeric" maxlength="3" [value]="f().number" [disabled]="locked()" (input)="set('number', n.value)" />
          </hydra-field>
        </div>
        <h3>Travaux décomptés depuis le début (cumul)</h3>
        <ol class="lines">
          @for (l of detail()?.lines ?? []; track l.key) {
            <li>
              <span class="what">{{ l.articleNo }} {{ l.designation }} <small>{{ l.gone ? 'Plus dans le bordereau' : 'Marché : ' + qty(l.quantity) + ' ' + l.unit + ' à ' + money(l.unitPrice) }}</small></span>
              <label class="qty">
                <span class="sr">Cumul, {{ l.designation }}</span>
                <input class="hy-input num" inputmode="decimal" placeholder="0" [value]="cumul()[l.key] ?? ''" [disabled]="locked()" (input)="type(l.key, $any($event.target).value)" />
                <span class="unit">{{ l.unit }}</span>
              </label>
            </li>
          }
        </ol>
        <h3>Retenues gardées par le client depuis le début (TND)</h3>
        <p class="hint">Calculées par les taux du marché. Si votre dernier décompte dit autre chose, écrivez son montant.</p>
        <div class="two">
          @for (k of kept; track k.key) {
            <hydra-field [label]="k.label" [for]="'mo-' + k.key" [optional]="true">
              <input class="hy-input num" inputmode="decimal" [id]="'mo-' + k.key" [placeholder]="proposed(k.key)" [value]="f()[k.key]" [disabled]="locked()"
                     (input)="set(k.key, $any($event.target).value)" />
            </hydra-field>
          }
        </div>
        <hydra-field label="Déjà encaissé (TND)" for="mo-received" [help]="receivedHelp()">
          <input #p id="mo-received" class="hy-input num" inputmode="decimal" placeholder="0" [value]="f().received" (input)="set('received', p.value)" />
        </hydra-field>
        @if (preview(); as v) {
          <div class="result" role="status" aria-label="Compte après enregistrement">
            <div><span>Travaux HT</span><b>{{ money(v.figures.worksHt) }}</b></div>
            <div><span>Net des décomptes</span><b>{{ money(v.figures.net) }}</b></div>
            <div><span>Avance de démarrage</span><b>+ {{ money(v.account.advance) }}</b></div>
            <div><span>Encaissé</span><b>− {{ money(v.account.received) }}</b></div>
            <div class="main"><span>Reste à encaisser</span><b>{{ money(v.account.left) }}</b></div>
          </div>
        }
        @for (w of preview()?.warnings ?? []; track $index) { <p class="warn"><hydra-icon name="late" /> {{ w }}</p> }
        @if (tried()) { @for (e of preview()?.errors ?? []; track $index) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ e }}</p> } }
        @if (locked()) {
          <hydra-field label="Motif de la correction" for="mo-reason" [error]="tried() && f().reason.trim().length < 5 ? 'Écrivez le motif (5 caractères au moins).' : ''">
            <input #m id="mo-reason" class="hy-input" maxlength="300" [value]="f().reason" (input)="set('reason', m.value)" />
          </hydra-field>
        }
        <hydra-field label="Note" for="mo-note" [optional]="true" help="D'où viennent ces chiffres : décompte signé, relevé de banque.">
          <textarea #t id="mo-note" class="hy-input" rows="2" maxlength="1000" [value]="f().note" (input)="set('note', t.value)"></textarea>
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la situation" [busy]="busy()" (press)="save()" />
      @if (detail()?.opening?.editable) { <hydra-button foot kind="quiet" icon="remove" label="Retirer la situation" [busy]="busy()" (press)="remove()" /> }
    </hydra-panel>
  `,
  styleUrl: '../../shared/forms/opening-form.scss',
})
export class MarketOpeningFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);
  private readonly ask = new Subject<void>();

  protected readonly kept = KEPT;
  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly day = signal('');
  protected readonly f = signal(EMPTY);
  protected readonly cumul = signal<Partial<Record<string, string>>>({});
  protected readonly preview = signal<OpeningPreview | null>(null);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly money = (v: number) => moneyText(v) + ' TND';
  protected readonly qty = qtyText;
  protected readonly locked = computed(() => this.detail()?.opening?.editable === false);
  protected readonly proposed = (k: Kept) => moneyText(this.preview()?.proposed[k] ?? 0);
  protected readonly receivedHelp = computed(() => {
    const p = this.preview();
    return p?.knownCount ? `HYDRA a déjà ${p.knownCount === 1 ? '1 encaissement' : p.knownCount + ' encaissements'} jusqu'à ce jour (${this.money(p.known)}) : ${p.knownCount === 1 ? 'comptez-le' : 'comptez-les'} dans ce montant.`
      : 'Tout ce que le client a versé depuis le début, avance de démarrage comprise.';
  });
  /** On « Corriger », an amount equal to the one of the rates is shown as proposed, so it follows the quantities again. */
  private clean = false;

  constructor() {
    this.ask.pipe(debounceTime(300), switchMap(() => this.api.previewOpening(this.detail()!.market.id, this.request()).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(inject(DestroyRef))).subscribe(p => {
      if (!p) return;
      this.preview.set(p);
      if (!this.clean) return;
      this.clean = false;
      this.f.update(f => ({ ...f, ...Object.fromEntries(KEPT.filter(k => (readNumber(f[k.key]) ?? 0) === p.proposed[k.key]).map(k => [k.key, ''])) }));
    });
  }

  show(d: Detail, today: string): void {
    const o = d.opening, g = d.decomptes.find(x => x.number === o?.number)?.figures;
    this.detail.set(d);
    this.day.set(o?.asOf ?? today);
    this.f.set(o && g ? { number: String(o.number), retention: String(g.retention).replace('.', ','), advanceRepaid: String(g.advanceRepaid).replace('.', ','),
      rs: String(g.rs).replace('.', ','), vatWithheld: String(g.vatWithheld).replace('.', ','), received: text(o.received), note: o.note ?? '', reason: '' } : EMPTY);
    this.cumul.set(o ? Object.fromEntries(d.openingLines!.map(l => [l.key, text(l.quantity)])) : {});
    this.clean = !!o?.editable;
    this.preview.set(null);
    this.tried.set(false);
    this.dirty.set(false);
    this.ask.next();
    this.open.set(true);
  }

  protected set(k: Field, v: string): void { this.clean = false; this.f.update(f => ({ ...f, [k]: v })); this.changed(); }
  protected type(key: string, v: string): void { this.cumul.update(c => ({ ...c, [key]: v })); this.changed(); }
  protected changed(): void { this.dirty.set(true); this.ask.next(); }

  private request(): OpeningRequest {
    const f = this.f();
    return { asOf: this.day() || null, number: readNumber(f.number), retention: readNumber(f.retention), advanceRepaid: readNumber(f.advanceRepaid), rs: readNumber(f.rs),
      vatWithheld: readNumber(f.vatWithheld), received: readNumber(f.received) ?? 0, note: f.note.trim() || null, reason: f.reason.trim() || null,
      version: this.detail()?.opening?.version ?? null, lines: Object.entries(this.cumul()).map(([key, t]) => ({ key, quantity: readNumber(t ?? '') ?? 0 })) };
  }

  protected save(): void {
    this.tried.set(true);
    if (this.locked() && this.f().reason.trim().length < 5) return;
    const f = this.f();
    if ([f.number, f.received, ...KEPT.map(k => f[k.key]), ...Object.values(this.cumul())].some(t => Number.isNaN(readNumber(t ?? '')))) {
      this.msgs.add({ severity: 'warn', summary: 'Nombre illisible', detail: 'Écrivez les nombres comme 1 500,5.' });
      return;
    }
    this.send(this.api.saveOpening(this.detail()!.market.id, this.request()), 'Situation de départ enregistrée');
  }

  protected remove(): void {
    this.send(this.api.removeOpening(this.detail()!.market.id, this.detail()!.opening!.version), 'Situation de départ retirée');
  }

  private send(call: Observable<void>, done: string): void {
    this.busy.set(true);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: done });
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Situation non enregistrée', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
