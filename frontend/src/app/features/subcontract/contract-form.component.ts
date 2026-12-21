import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Basis, ContractRequest, Decision, Detail, LineRequest, Option, SubcontractApi } from './subcontract.api';
import { SUPPLY_RULES, contractErrors, qtyText, readNumber } from './subcontract-words';

interface Row extends LineRequest { used: boolean; qtyText: string; priceText: string }

/**
 * « Nouveau contrat » and « Modifier le contrat » (spec §5, ST3, ST12): a subcontractor, a chantier, prices per line. Once an attachement is
 * validated, the lines it uses keep their price and quantity, and HT/TTC, the TVA and the retention are locked (the server says so too).
 */
@Component({
  selector: 'app-contract-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contract-form.component.html',
  styleUrl: './contract-form.component.scss',
})
export class ContractFormComponent {
  readonly saved = output<string>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);

  protected readonly bases: ChoiceOption[] = [{ value: 'TTC', label: 'Prix TTC', icon: 'money' }, { value: 'HT', label: 'Prix HT + TVA', icon: 'taxes' }];
  protected readonly rules = SUPPLY_RULES;
  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly projects = signal<Option[]>([]);
  protected readonly parties = signal<Option[]>([]);
  protected readonly reference = signal('');
  protected readonly title = signal('');
  protected readonly projectId = signal('');
  protected readonly partyId = signal('');
  protected readonly signedOn = signal('');
  protected readonly basis = signal<Basis>('TTC');
  protected readonly vat = signal('19');
  protected readonly retention = signal('5');
  protected readonly cap = signal('10');
  protected readonly rule = signal<Decision>('ASK');
  protected readonly note = signal('');
  protected readonly rows = signal<Row[]>([]);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  private readonly tried = signal(false);

  /** Locked once an attachement is validated (ST12). */
  protected readonly locked = computed(() => (this.detail()?.validatedCount ?? 0) > 0);
  protected readonly request = computed<ContractRequest>(() => ({
    reference: this.reference(), title: this.title(), projectId: this.projectId() || null, partyId: this.partyId() || null, signedOn: this.signedOn() || null,
    priceBasis: this.basis(), vatRate: readNumber(this.vat()), retentionRate: readNumber(this.retention()), advanceCapRate: readNumber(this.cap()),
    supplyRule: this.rule(), note: this.note().trim() || null, version: this.detail()?.contract.version ?? null,
    lines: this.rows().map(r => ({ id: r.id, code: r.code?.trim() || null, designation: r.designation, unit: r.unit, quantity: readNumber(r.qtyText), unitPrice: readNumber(r.priceText) })),
  }));
  private readonly errors = computed(() => contractErrors(this.request()));
  /** Amount of the contract as typed, in its basis (the server gives the true one once saved). */
  protected readonly total = computed(() => this.request().lines.reduce((n, l) => n + Math.round((l.quantity ?? 0) * (l.unitPrice ?? 0) * 1000) / 1000, 0));
  protected readonly totalText = computed(() => moneyText(this.total()) + (this.basis() === 'HT' ? ' TND HT' : ' TND TTC'));

  /** A new contract (null) or the change of one. */
  show(d: Detail | null): void {
    this.detail.set(d);
    const c = d?.contract;
    this.reference.set(c?.reference ?? '');
    this.title.set(c?.title ?? '');
    this.projectId.set(c?.projectId ?? '');
    this.partyId.set(c?.partyId ?? '');
    this.signedOn.set(c?.signedOn ?? '');
    this.basis.set(c?.priceBasis ?? 'TTC');
    this.vat.set(String(c?.vatRate ?? 19).replace('.', ','));
    this.retention.set(String(c?.retentionRate ?? 5).replace('.', ','));
    this.cap.set(String(c?.advanceCapRate ?? 10).replace('.', ','));
    this.rule.set(c?.supplyRule ?? 'ASK');
    this.note.set(c?.note ?? '');
    this.rows.set(d ? d.lines.map(l => ({ id: l.id, code: l.code, designation: l.designation, unit: l.unit, quantity: l.quantity, unitPrice: l.unitPrice,
      used: l.used, qtyText: qtyText(l.quantity), priceText: String(l.unitPrice).replace('.', ',') })) : [this.blank()]);
    this.tried.set(false);
    this.dirty.set(false);
    this.api.options().subscribe({
      next: o => { this.projects.set(o.projects); this.parties.set(o.parties); },
      error: () => this.msgs.add({ severity: 'error', summary: 'Listes indisponibles', detail: 'Réessayez dans un instant.' }),
    });
    this.open.set(true);
  }

  protected shown(key: string): string | null { return this.tried() ? this.errors()[key] ?? null : null; }

  protected set(i: number, change: Partial<Row>): void {
    this.rows.update(rows => rows.map((r, n) => (n === i ? { ...r, ...change } : r)));
    this.dirty.set(true);
  }

  protected add(): void { this.rows.update(r => [...r, this.blank()]); this.dirty.set(true); }

  protected remove(i: number): void { this.rows.update(r => r.filter((_, n) => n !== i)); this.dirty.set(true); }

  protected lineAmount(r: Row): string {
    const q = readNumber(r.qtyText), p = readNumber(r.priceText);
    return q == null || p == null ? '—' : moneyText(Math.round(q * p * 1000) / 1000);
  }

  protected save(): void {
    this.tried.set(true);
    if (Object.keys(this.errors()).length) {
      this.msgs.add({ severity: 'warn', summary: 'Formulaire incomplet', detail: Object.values(this.errors())[0] });
      return;
    }
    this.busy.set(true);
    const d = this.detail();
    const done = (id: string) => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.saved.emit(id); };
    const fail = (e: unknown) => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Contrat non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); };
    if (d) this.api.change(d.contract.id, this.request()).subscribe({ next: () => done(d.contract.id), error: fail });
    else this.api.create(this.request()).subscribe({ next: r => done(r.id), error: fail });
  }

  private blank(): Row {
    return { id: null, code: '', designation: '', unit: '', quantity: null, unitPrice: null, used: false, qtyText: '', priceText: '' };
  }
}
