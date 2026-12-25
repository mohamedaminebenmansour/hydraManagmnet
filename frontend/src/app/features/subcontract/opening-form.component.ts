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
import { Detail, OpeningPreview, OpeningRequest, SubcontractApi } from './subcontract.api';
import { qtyText, readNumber } from './subcontract-words';

type Field = 'number' | 'paid' | 'supplied' | 'paidFor' | 'note' | 'reason' | 'advance';
const EMPTY: Record<Field, string> = { number: '', paid: '', supplied: '', paidFor: '', advance: '', note: '', reason: '' };
const text = (v: number) => (v ? String(v).replace('.', ',') : '');

/**
 * « Situation de départ » of a subcontract already running (T55, SD1 to SD7): the cumul and the amounts of one day, copied from the last paper.
 * The server gives the balance before saving (DS-06). Once another attachement exists, only the amounts change, with a reason (SD6).
 */
@Component({
  selector: 'app-opening-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Situation de départ" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="hint">Ce qui a été fait <strong>avant HYDRA</strong>, à un jour précis : recopiez le dernier attachement signé et ce qui a été payé. La suite se saisit normalement.</p>
        @if (locked()) { <p class="warn"><hydra-icon name="info" /> Un attachement existe après cette situation : seuls les montants se corrigent, avec le motif.</p> }
        <div class="two">
          <hydra-field label="Situation au" for="op-day" help="Le jour du dernier attachement signé.">
            <hydra-date-input inputId="op-day" [value]="day()" [disabled]="locked()" (valueChange)="day.set($event); changed()" />
          </hydra-field>
          <hydra-field label="N° du dernier attachement" for="op-number" help="Le prochain suivra ce numéro.">
            <input #n id="op-number" class="hy-input num" inputmode="numeric" maxlength="3" [value]="f().number" [disabled]="locked()" (input)="set('number', n.value)" />
          </hydra-field>
        </div>
        <h3>Travaux faits depuis le début (cumul)</h3>
        <ol class="lines">
          @for (l of detail()?.lines ?? []; track l.id) {
            <li>
              <span class="what">{{ l.designation }} <small>Contrat : {{ qty(l.quantity) }} {{ l.unit }} à {{ money(l.unitPrice) }}</small></span>
              <label class="qty">
                <span class="sr">Cumul, {{ l.designation }}</span>
                <input class="hy-input num" inputmode="decimal" placeholder="0" [value]="cumul()[l.id] ?? ''" [disabled]="locked()" (input)="type(l.id, $any($event.target).value)" />
                <span class="unit">{{ l.unit }}</span>
              </label>
            </li>
          }
        </ol>
        <hydra-field label="Déjà payé (TND)" for="op-paid" [help]="paidHelp()">
          <input #p id="op-paid" class="hy-input num" inputmode="decimal" placeholder="0" [value]="f().paid" (input)="set('paid', p.value)" />
        </hydra-field>
        <hydra-field label="Dont avance encore à reprendre (TND)" for="op-advance" [optional]="true" help="Seulement si le contrat reprend l'avance petit à petit : ce qu'il doit encore rembourser ce jour-là.">
          <input #x id="op-advance" class="hy-input num" inputmode="decimal" placeholder="0" [value]="f().advance" [disabled]="locked()" (input)="set('advance', x.value)" />
        </hydra-field>
        <div class="two">
          <hydra-field label="Fourni par nous, déduit (TND)" for="op-supplied" [optional]="true" help="Tuyaux, sable, gasoil déjà déduits de son compte.">
            <input #s id="op-supplied" class="hy-input num" inputmode="decimal" placeholder="0" [value]="f().supplied" (input)="set('supplied', s.value)" />
          </hydra-field>
          <hydra-field label="Payé à sa place, déduit (TND)" for="op-paidfor" [optional]="true" help="Engins, transport payés pour lui.">
            <input #q id="op-paidfor" class="hy-input num" inputmode="decimal" placeholder="0" [value]="f().paidFor" (input)="set('paidFor', q.value)" />
          </hydra-field>
        </div>
        @if (preview(); as v) {
          <div class="result" role="status" aria-label="Compte après enregistrement">
            <div><span>Travaux TTC</span><b>{{ money(v.account.worksTtc) }}</b></div>
            <div><span>Retenue de garantie</span><b>− {{ money(v.account.retention) }}</b></div>
            <div><span>Déductions</span><b>− {{ money(v.account.supplied + v.account.paidForHim) }}</b></div>
            <div><span>Payé</span><b>− {{ money(v.account.paid) }}</b></div>
            @if (v.account.advanceOpen; as o) { <div><span>Avance encore ouverte</span><b>+ {{ money(o) }}</b></div> }
            <div class="main"><span>Reste à payer</span><b>{{ money(v.account.left) }}</b></div>
          </div>
        }
        @for (w of preview()?.warnings ?? []; track $index) { <p class="warn"><hydra-icon name="late" /> {{ w }}</p> }
        @if (tried()) { @for (e of preview()?.errors ?? []; track $index) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ e }}</p> } }
        @if (locked()) {
          <hydra-field label="Motif de la correction" for="op-reason" [error]="tried() && f().reason.trim().length < 5 ? 'Écrivez le motif (5 caractères au moins).' : ''">
            <input #m id="op-reason" class="hy-input" maxlength="300" [value]="f().reason" (input)="set('reason', m.value)" />
          </hydra-field>
        }
        <hydra-field label="Note" for="op-note" [optional]="true" help="D'où viennent ces chiffres : décompte signé, relevé, cahier.">
          <textarea #t id="op-note" class="hy-input" rows="2" maxlength="1000" [value]="f().note" (input)="set('note', t.value)"></textarea>
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la situation" [busy]="busy()" (press)="save()" />
      @if (detail()?.opening?.editable) { <hydra-button foot kind="quiet" icon="remove" label="Retirer la situation" [busy]="busy()" (press)="remove()" /> }
    </hydra-panel>
  `,
  styleUrl: '../../shared/forms/opening-form.scss',
})
export class OpeningFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  private readonly ask = new Subject<void>();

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
  protected readonly paidHelp = computed(() => {
    const p = this.preview();
    return p?.knownCount ? `HYDRA a déjà ${p.knownCount === 1 ? '1 paiement' : p.knownCount + ' paiements'} jusqu'à ce jour (${this.money(p.known)}) : ${p.knownCount === 1 ? 'comptez-le' : 'comptez-les'} dans ce montant.`
      : 'Tout ce qu\'il a reçu depuis le début, avances comprises.';
  });

  constructor() {
    this.ask.pipe(debounceTime(300), switchMap(() => this.api.previewOpening(this.detail()!.contract.id, this.request()).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(inject(DestroyRef))).subscribe(p => { if (p) this.preview.set(p); });
  }

  show(d: Detail, today: string): void {
    const o = d.opening, lines = d.attachments.find(a => a.number === o?.number)?.lines ?? [];
    this.detail.set(d);
    this.day.set(o?.asOf ?? today);
    this.f.set(o ? { number: String(o.number), paid: text(o.paid), supplied: text(o.supplied), paidFor: text(o.paidFor), advance: text(o.advance ?? 0), note: o.note ?? '', reason: '' } : EMPTY);
    this.cumul.set(Object.fromEntries(lines.map(q => [q.contractLineId, text(q.quantity)])));
    this.preview.set(null);
    this.tried.set(false);
    this.dirty.set(false);
    this.ask.next();
    this.open.set(true);
  }

  protected set(k: Field, v: string): void { this.f.update(f => ({ ...f, [k]: v })); this.changed(); }
  protected type(id: string, v: string): void { this.cumul.update(c => ({ ...c, [id]: v })); this.changed(); }
  protected changed(): void { this.dirty.set(true); this.ask.next(); }

  private request(): OpeningRequest {
    const f = this.f(), n = (s: string) => readNumber(s) ?? 0;
    return { asOf: this.day() || null, number: readNumber(f.number), paid: n(f.paid), supplied: n(f.supplied), paidFor: n(f.paidFor), advance: n(f.advance), note: f.note.trim() || null,
      reason: f.reason.trim() || null, version: this.detail()?.opening?.version ?? null,
      lines: Object.entries(this.cumul()).map(([contractLineId, t]) => ({ contractLineId, quantity: n(t ?? '') })) };
  }

  protected save(): void {
    this.tried.set(true);
    if (this.locked() && this.f().reason.trim().length < 5) return;
    this.send(this.api.saveOpening(this.detail()!.contract.id, this.request()), 'Situation de départ enregistrée');
  }

  protected remove(): void {
    this.send(this.api.removeOpening(this.detail()!.contract.id, this.detail()!.opening!.version), 'Situation de départ retirée');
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
