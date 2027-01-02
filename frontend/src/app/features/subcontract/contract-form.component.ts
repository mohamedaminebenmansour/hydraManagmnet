import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { TaxRateService } from '@app/core/services/tax-rate.service';
import { PaperSettingsService } from '@app/core/services/paper-settings.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AdvanceWayComponent } from './advance-way.component';
import { LineRow, LinesEditorComponent, blankLine, lineRequests } from './lines-editor.component';
import { AdvanceWay, Article, Basis, ContractRequest, Decision, Detail, Option, SubcontractApi } from './subcontract.api';
import { SUPPLY_RULES, contractErrors, qtyText, readNumber } from './subcontract-words';

/**
 * « Nouveau contrat » and « Modifier le contrat » (spec §5, ST3, ST12): a subcontractor, a chantier, prices per line. Once an attachement is
 * validated, HT/TTC, the TVA and the retention are locked, and the lines change only by an avenant (ST13; the server says so too).
 */
@Component({
  selector: 'app-contract-form',
  imports: [AdvanceWayComponent, ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, LinesEditorComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contract-form.component.html',
  styleUrl: './contract-form.component.scss',
})
export class ContractFormComponent {
  readonly saved = output<string>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  private readonly taxes = inject(TaxRateService);
  private readonly papers = inject(PaperSettingsService);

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
  /** T443: days after the réception, when the contract says it. */
  protected readonly backDays = signal('');
  protected readonly cap = signal('10');
  protected readonly advanceWay = signal<AdvanceWay>('ONCE');
  protected readonly advanceValue = signal('');
  protected readonly rule = signal<Decision>('ASK');
  protected readonly note = signal('');
  protected readonly rows = signal<LineRow[]>([]);
  protected readonly articles = signal<Article[]>([]);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  private readonly tried = signal(false);

  /** Locked once an attachement is validated (ST12). */
  protected readonly locked = computed(() => (this.detail()?.validatedCount ?? 0) > 0 || !!this.detail()?.signed);
  protected readonly request = computed<ContractRequest>(() => ({
    reference: this.reference(), title: this.title(), projectId: this.projectId() || null, partyId: this.partyId() || null, signedOn: this.signedOn() || null,
    priceBasis: this.basis(), vatRate: readNumber(this.vat()), retentionRate: readNumber(this.retention()), advanceCapRate: readNumber(this.cap()),
    supplyRule: this.rule(), note: this.note().trim() || null, version: this.detail()?.contract.version ?? null,
    ...(this.detail() ? {} : { advanceWay: this.advanceWay(), advanceShare: this.advanceWay() === 'SHARE' ? readNumber(this.advanceValue()) : null,
      advanceFixed: this.advanceWay() === 'FIXED' ? readNumber(this.advanceValue()) : null }),
    ...(this.backDays().trim() || this.detail()?.retention?.backDays != null ? { retentionBackDays: readNumber(this.backDays()) ?? (this.backDays().trim() ? -1 : null) } : {}),
    lines: this.locked() ? null : lineRequests(this.rows()),
  }));
  private readonly errors = computed(() => contractErrors(this.request()));
  /** Amount of the contract as typed, in its basis (the server gives the true one once saved). */
  protected readonly total = computed(() => (this.request().lines ?? []).reduce((n, l) => n + Math.round((l.quantity ?? 0) * (l.unitPrice ?? 0) * 1000) / 1000, 0));
  protected readonly triedNow = this.tried.asReadonly();
  protected readonly lineErrorsShown = computed(() => (this.tried() ? this.errors() : {}));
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
    if (!d) this.taxes.current().subscribe({ next: now => { const v = now.find(n => n.kind === 'VAT'); if (v && !this.dirty() && !this.detail()) this.vat.set(String(v.rate).replace('.', ',')); }, error: () => undefined });
    if (!d) this.propose();
    this.retention.set(String(c?.retentionRate ?? 5).replace('.', ','));
    this.backDays.set(d?.retention?.backDays == null ? '' : String(d.retention.backDays));
    this.cap.set(String(c?.advanceCapRate ?? 10).replace('.', ','));
    this.advanceWay.set('ONCE');
    this.advanceValue.set('');
    this.rule.set(c?.supplyRule ?? 'ASK');
    this.note.set(c?.note ?? '');
    this.rows.set(d ? d.lines.map(l => ({ id: l.id, code: l.code, designation: l.designation, unit: l.unit, quantity: l.quantity, unitPrice: l.unitPrice, articleId: l.articleId ?? null,
      used: l.used, qtyText: qtyText(l.quantity), priceText: String(l.unitPrice).replace('.', ',') })) : [blankLine()]);
    this.loadArticles();
    this.tried.set(false);
    this.dirty.set(false);
    this.api.options().subscribe({
      next: o => { this.projects.set(o.projects); this.parties.set(o.parties); },
      error: () => this.msgs.add({ severity: 'error', summary: 'Listes indisponibles', detail: 'Réessayez dans un instant.' }),
    });
    this.open.set(true);
  }

  /** T456 (DE2): a new contract begins with what this company usually signs, unless the person already typed. */
  private propose(): void {
    this.papers.usual().subscribe({
      next: u => {
        if (this.dirty() || this.detail()) return;
        const text = (n: number | null) => (n == null ? '' : String(n).replace('.', ','));
        this.basis.set(u.subBasis); this.retention.set(text(u.subRetention)); this.cap.set(text(u.subAdvanceCap)); this.rule.set(u.subSupply); this.backDays.set(text(u.subBackDays));
      },
      error: () => undefined,      // the values of HYDRA stay in the fields
    });
  }

  protected shown(key: string): string | null { return this.tried() ? this.errors()[key] ?? null : null; }

  /** Another chantier, another bordereau: the articles chosen before mean nothing there. */
  protected setProject(id: string): void {
    this.projectId.set(id);
    this.dirty.set(true);
    this.rows.update(rows => rows.map(r => ({ ...r, articleId: null })));
    this.loadArticles();
  }

  private loadArticles(): void {
    const id = this.projectId();
    this.articles.set([]);
    if (id) this.api.articles(id).subscribe({ next: a => { if (id === this.projectId()) this.articles.set(a ?? []); }, error: () => undefined });   // optional: the form works without
  }

  protected setRows(rows: LineRow[]): void { this.rows.set(rows); this.dirty.set(true); }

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
}
