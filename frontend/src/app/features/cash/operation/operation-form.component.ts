import { NATURE_OPTIONS } from '@app/core/models/cash.model';
import { ChangeDetectionStrategy, Component, ElementRef, OnInit, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { Observable, Subject, catchError, debounceTime, of, switchMap, tap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashService } from '@app/core/services/cash.service';
import { VoucherService } from '@app/core/services/voucher.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { CountDialogComponent } from '../count/count-dialog.component';
import { SourceReasonComponent } from '../source/reason-field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { BarComponent, BarPart } from '@app/shared/ui/bar.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { NextComponent, NextFirstComponent } from '@app/shared/ui/next.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PeekComponent } from '@app/shared/ui/peek.component';
import { OpenInvoice, OperationApi, OperationKind, OperationResult } from './operation.api';
import { OperationOptionsComponent } from './operation-options.component';
import { OperationWentComponent } from './operation-went.component';
import { OperationWithholdingComponent } from './operation-withholding.component';
import { PartyCreateComponent } from '../party/party-create.component';
import { OperationStart, OperationState } from './operation.state';

const KINDS: ChoiceOption[] = [
  { value: 'OUT', label: 'Payer', icon: 'pay' }, { value: 'IN', label: 'Encaisser', icon: 'receive' }, { value: 'TRANSFER', label: 'Transférer', icon: 'transfer' },
];
const TYPES: Record<string, string> = { SUPPLIER: 'Fournisseur', SUB: 'Sous-traitant', OTHER: 'Autre' };

/**
 * T21 (D156): the one form for all money, on its page or in a side panel. One column, read from top to bottom: who, how much,
 * from which account, for which chantier, what for. Everything HYDRA already knows is filled; the rest waits in « Plus d'options ».
 */
@Component({
  selector: 'app-operation-form',
  imports: [BarComponent, DatePipe, ButtonComponent, ChoiceComponent, ControlPointsComponent, CountDialogComponent, ErrorComponent, FieldComponent, FileInputComponent, IconComponent, MoneyInputComponent, NextComponent, NextFirstComponent,
    OperationOptionsComponent, OperationWentComponent, OperationWithholdingComponent, PanelComponent, PartyCreateComponent, PeekComponent, PickComponent, SourceReasonComponent],
  providers: [OperationState],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './operation-form.component.html',
  styleUrl: './operation-form.component.scss',
  host: { '(input)': 's.dirty.set(true)', '(change)': 's.dirty.set(true)' },
})
export class OperationFormComponent implements OnInit {
  /** Values given by the page that opens it. */
  readonly start = input.required<OperationStart>();
  /** In a panel everything stays in one column. */
  readonly narrow = input(false);
  readonly done = output<OperationResult>();

  readonly s = inject(OperationState);
  private readonly api = inject(OperationApi);
  private readonly cash = inject(CashService);
  private readonly vouchers = inject(VoucherService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly auth = inject(AuthService);

  protected readonly kinds = KINDS;
  protected readonly money = moneyText;
  /** Amounts of the server, as they are. « En validation » only when there is some. */
  protected progress(f: OpenInvoice): BarPart[] {
    return [{ label: 'Payé', value: f.paid, tone: 'done' }, ...(f.inProgress ? [{ label: 'En validation', value: f.inProgress, tone: 'doing' as const }] : []),
      { label: 'Reste à payer', value: f.leftToPay, tone: 'left' }];
  }
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  protected readonly whoOptions = signal<PickOption[]>([]);
  protected readonly whoBusy = signal(false);
  private readonly whoText = new Subject<string>();
  private readonly maySubmit = this.auth.can(PERM.CASH_SUBMIT);
  private readonly mayPost = this.auth.can(PERM.CASH_POST);
  /** T454: the supplier of the first payment is created here, with the same search for a double as in « Tiers ». */
  protected readonly mayParty = this.auth.can(PERM.PARTY_MANAGE);
  protected readonly creating = signal(false);
  protected readonly newParty = signal('');
  protected readonly mayDraft = this.auth.can(PERM.CASH_DRAFT);

  /** T325: the money that is missing is written beside, so what is typed here stays. */
  protected readonly entry = signal<OperationStart | null>(null);
  protected readonly entered = signal<OperationResult | null>(null);
  protected readonly counting = signal(false);
  protected readonly countPot = signal('');
  protected readonly inner = viewChild(OperationFormComponent);

  protected readonly errors = computed(() => this.s.tried() ? this.s.problems() : {});
  /** ST16: the subcontractors of the chantier, not the one being paid. */
  protected readonly forWhom = computed<PickOption[]>(() => this.s.forOptions().filter(o => o.id !== this.s.party()?.id)
    .map(o => ({ id: o.id, label: o.label, icon: 'work' as const })));
  protected readonly natures = NATURE_OPTIONS;
  protected readonly forName = computed(() => this.forWhom().find(o => o.id === this.s.forParty())?.label ?? '');
  protected readonly siteOptions = computed<PickOption[]>(() => this.s.sites().map(p => ({ id: p.id, label: p.name, icon: 'site' })));
  protected readonly siteName = computed(() => this.s.sites().find(p => p.id === this.s.project())?.name ?? '');
  protected readonly accounts = computed<PickOption[]>(() => this.s.pots().map(p => ({
    id: p.id, label: p.name, icon: p.type === 'BANK' ? 'bank' : p.type === 'CURRENT' ? 'person' : 'money',
    detail: p.type === 'BANK' ? p.bankName || 'Banque' : p.type === 'CURRENT' ? 'Compte courant' : 'Caisse',
  })));
  protected readonly accountName = (id: string | null) => this.s.pots().find(p => p.id === id)?.name ?? '';

  /** True: this person sends it. False: too large for them alone, or not their right: it stays a draft for someone else. */
  protected readonly direct = computed(() => this.s.kind() === 'OUT' ? this.maySubmit : this.mayPost && this.s.preview().canPost);
  protected readonly mainLabel = computed(() => {
    const sum = this.s.net()! > 0 ? ` ${moneyText(this.s.net())} TND` : '';
    if (!this.direct()) return 'Enregistrer le brouillon';
    switch (this.s.kind()) {
      case 'OUT': return `Envoyer${sum} pour validation`;
      case 'IN': return `Encaisser${sum}`;
      default: return `Transférer${sum}`;
    }
  });

  constructor() {
    this.whoText.pipe(
      tap(() => this.whoBusy.set(true)), debounceTime(200),
      switchMap(q => this.api.who(q).pipe(catchError(() => of([])))),
      takeUntilDestroyed(),
    ).subscribe(list => {
      this.whoBusy.set(false);
      this.whoOptions.set(list.filter(w => !w.factureId || this.s.kind() === 'OUT').map(w => w.factureId
        ? { id: `${w.partyId}/${w.factureId}`, label: `Facture ${w.reference ?? 'sans numéro'}`, icon: 'document' as const, detail: `${w.name}, reste ${moneyText(w.leftToPay)} TND` }
        : { id: w.partyId, label: w.name, icon: 'person' as const, detail: TYPES[w.type] ?? 'Autre' }));
    });
  }

  ngOnInit(): void { this.s.open(this.start()); }

  protected kind(value: string): void { this.refused.set(''); this.s.setKind(value as OperationKind); }

  protected searchWho(q: string): void { this.whoText.next(q); }

  protected who(o: PickOption | null): void {
    const [party, invoice] = o?.id.split('/') ?? [];
    this.s.dirty.set(true);
    this.s.choose(party ?? null, invoice ?? null);
  }

  protected amount(value: number | null): void { this.s.amount.set(value); this.s.followAmount(); }

  protected use(text: string): void { this.s.label.set(text); this.s.dirty.set(true); }

  protected submit(send: boolean): void {
    if (this.busy()) return;
    this.refused.set('');
    this.s.tried.set(true);
    // A draft may wait for its details; only the amount, the accounts and the date are needed to keep it.
    const p = this.s.problems();
    const blocked = send ? Object.keys(p).length > 0 : !!(p.amount || p.from || p.to || p.date || p.variance);
    if (blocked) return this.showFirst('[aria-invalid], .bad');
    // An answer still on its way says nothing about what is written now: the server decides.
    if (send && !this.s.checking() && !this.s.preview().canSend) return this.showFirst('.BLOCK');
    if (send && !this.s.checking() && !mayGoOn(this.s.preview().points ?? [], this.s.controlReason())) return this.showFirst('#cp-reason');
    this.busy.set(true);
    this.s.send(send).subscribe({
      next: r => this.attach(r),
      error: err => {
        this.busy.set(false);
        this.refused.set(err?.error?.message ?? "L'envoi n'a pas abouti. Réessayez : rien ne sera payé deux fois.");
        this.showFirst('.refused');
      },
    });
  }

  protected writeEntry(): void { this.entered.set(null); this.entry.set({ kind: 'IN', toPotId: this.s.from() }); }

  protected closeEntry(): void {
    if (this.entered()) { this.cash.invalidatePots(); this.s.recheck(); }
    this.entry.set(null);
  }

  /** The money is already written: a file that does not go through is said, and nothing is sent again. */
  private attach(r: OperationResult): void {
    const file = this.s.file();
    const end = (warnings: string[]) => { this.busy.set(false); this.s.dirty.set(false); this.done.emit({ ...r, warnings }); };
    if (!file) return end(r.warnings);
    // T432: the photo of the bon written by hand is the bon itself, not one paper more. A draft has no bon yet.
    const sent: Observable<unknown> = this.s.ownBon() && this.s.voucherNo().trim() && r.state === 'SENT'
      ? this.vouchers.attachProof(r.id, file).pipe(catchError(() => of(null))) : this.cash.uploadAttachment(r.id, file, this.s.label().trim() || file.name);
    sent.subscribe(ok => end(ok ? r.warnings : [...r.warnings, "La pièce n'a pas été jointe : ajoutez-la depuis la fiche de l'opération."]));
  }

  private showFirst(css: string): void {
    setTimeout(() => {
      const el = this.host.nativeElement.querySelector<HTMLElement>(css);
      el?.scrollIntoView({ block: 'center' });
      el?.focus({ preventScroll: true });
    });
  }
}
