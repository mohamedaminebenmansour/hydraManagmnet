import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { serverMessage } from '@app/core/services/bank.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { RATE_LABELS, RateKind, rateOn } from '@app/core/services/tax-rate.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { HistoryComponent } from '@app/shared/history/history.component';
import { dateText } from '@app/shared/forms/date-text';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { DossierLinkComponent } from '@app/shared/chain/dossier-link.component';
import { RockPriceComponent } from '@app/shared/rock-price/rock-price.component';
import { ProofSheetComponent } from '@app/shared/proof/proof-sheet.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { BillLifeComponent } from './bill-life.component';
import { BILL_STATES, awaited, delayText, placesText } from './bill-words';
import { ClosingComponent } from './closing.component';
import { ClientDelaysComponent } from './client-delays.component';
import { DelayTabComponent } from './delay/delay-tab.component';
import { DecompteFormComponent } from './decompte-form.component';
import { MarketFormComponent } from './market-form.component';
import { BillState, DecompteRow, Detail, MarketApi } from './market.api';
import { MarketOpeningFormComponent } from './opening-form.component';
import { MoneyToComeComponent } from './money-to-come.component';
import { ProofsApi, SignedPage } from './proofs.api';
import { ReceiptPlacesComponent } from './receipt-places.component';
import { LineProofComponent } from '@app/features/subcontract/line-proof.component';
import { moneyProofs } from '@app/features/cash/proof/money-proofs';
import { SignedPaperComponent } from './signed-paper.component';
import { TestsComponent } from './tests.component';
import { CHECK_LOOK, STATES, doneText, figureLines, missingLines, qtyText, rateText } from './market-words';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';
import { RemindComponent } from '@app/features/letter/remind.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type TabKey = 'compte' | 'travaux' | 'decomptes' | 'encaissements' | 'essais' | 'attendu' | 'delai' | 'fin';

/** One line of « Compte » (MK3): the sign is in the words, the amount is positive. */
interface AccountRow { label: string; amount: number; strong?: boolean; minus?: boolean; tab?: TabKey; note?: string }

const DEC_LOOK: Record<string, StatusLook> = {
  ISSUED: { label: 'Émis', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  DRAFT: { label: 'Brouillon', icon: 'pi-pencil', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  COUNTED: { label: 'Encaissé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  OPENING: { label: 'Avant HYDRA', icon: 'pi-history', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  RETENTION: { label: 'Retenue rendue', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  GIVEN_BACK: { label: 'Rendu au client', icon: 'pi-undo', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  COVERED: { label: 'Déjà compris', icon: 'pi-check', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

const today = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

/**
 * T27, the page of one client market (spec §7): « Reste à encaisser » first (DS-06), then the account, the works of the bordereau, the décomptes
 * (lines A–J of each, its Excel) and the money received. Every figure comes from the server (MarketDetail).
 */
@Component({
  selector: 'app-market',
  imports: [LineProofComponent, RockPriceComponent, LoadingComponent, ClosingComponent, DossierLinkComponent, ProofSheetComponent, RemindComponent, StartMarkComponent, HistoryComponent, BillLifeComponent, ButtonComponent, ClientDelaysComponent, DecompteFormComponent, DelayTabComponent, ErrorComponent, GridComponent, IconComponent, MarketFormComponent, MarketOpeningFormComponent, MoneyComponent, MoneyToComeComponent, PageComponent,
    ReceiptPlacesComponent, RouterLink, SignedPaperComponent, StatusComponent, TestsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './market.component.html',
  styleUrl: './market.component.scss',
})
export class MarketComponent {
  private readonly api = inject(MarketApi);
  private readonly proofs = inject(ProofsApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly form = viewChild.required(MarketFormComponent);
  protected readonly opening = viewChild.required(MarketOpeningFormComponent);
  protected readonly decompte = viewChild.required(DecompteFormComponent);
  protected readonly places = viewChild.required(ReceiptPlacesComponent);
  protected readonly delays = viewChild.required(ClientDelaysComponent);
  protected readonly today = today();

  private id = '';
  protected readonly data = signal<Detail | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly tab = signal<TabKey>('compte');
  /** The issued décompte whose lines A–J are shown (the last one by default). */
  protected readonly picked = signal<string | null>(null);
  protected readonly states = STATES;
  protected readonly money = (v: number | null | undefined) => moneyText(v ?? 0) + ' TND';
  protected readonly day = dateText;
  protected readonly look = (s: string) => DEC_LOOK[s] ?? BILL_STATES[s as BillState]?.look ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

  protected readonly tabs = computed<{ key: TabKey; label: string }[]>(() => {
    const d = this.data(), n = (k: number) => (k ? ` (${k})` : '');
    return [
      { key: 'compte', label: 'Compte' }, { key: 'travaux', label: 'Travaux' + n(d?.lines.length ?? 0) },
      { key: 'decomptes', label: 'Décomptes' + n(d?.decomptes.length ?? 0) }, { key: 'encaissements', label: 'Encaissements' + n(d?.receipts.length ?? 0) },
      { key: 'essais', label: 'Essais' }, { key: 'attendu', label: 'À recevoir' }, { key: 'delai', label: 'Délai et arrêts' }, { key: 'fin', label: 'Fin de chantier' },
    ];
  });
  protected readonly title = computed(() => { const m = this.data()?.market; return m ? `${m.projectName} · ${m.reference}` : 'Marché client'; });
  protected readonly sub = computed(() => { const m = this.data()?.market; return m ? `Client : ${m.partyName}` : ''; });
  protected readonly issued = computed(() => (this.data()?.decomptes ?? []).filter(d => d.status === 'ISSUED'));
  protected readonly terms = computed(() => {
    const m = this.data()!.market;
    const on = this.ratesOn(this.today);
    return [`TVA ${rateText(on.vat)}`, `retenue de garantie ${rateText(m.retentionRate)} du ${m.retentionBase}`, `retenue à la source ${rateText(on.rs)}`,
      `retenue de TVA ${rateText(on.vatWithheld)}`,
      m.advanceAmount ? `avance ${this.money(m.advanceAmount)} remboursée à ${rateText(m.advanceRecoveryRate)}` : 'aucune avance reçue',
      m.signedOn ? `signé le ${dateText(m.signedOn)}` : 'date de signature non saisie'].join(' · ');
  });
  /** T85: « TVA 20 % à partir du 01/01/2027 »: each change, past or to come. */
  protected readonly changes = computed(() => (this.data()?.rates ?? []).map(c => `${RATE_LABELS[c.kind].label} ${rateText(c.rate)} à partir du ${dateText(c.from)}`).join(' · '));
  private ratesOn(day: string) {
    const d = this.data()!, m = d.market, at = (k: RateKind, start: number) => rateOn(d.rates, k, day, start);
    return { vat: at('VAT', m.vatRate), rs: at('CLIENT_RS', m.rsRate), vatWithheld: at('CLIENT_VAT', m.vatWithholdingRate) };
  }
  protected readonly sentence = computed(() => {
    const d = this.data()!, a = d.account, n = this.issued().filter(x => !x.opening).length;
    if (!n && !d.opening) return 'Aucun décompte émis : le client ne doit encore rien pour les travaux.';
    const pct = a.marketHt ? Math.round((a.worksHt / a.marketHt) * 1000) / 10 : 0;
    const count = n === 1 ? '1 décompte émis' : `${n} décomptes émis`;
    const from = d.opening ? `Situation de départ au ${dateText(d.opening.asOf)}` + (n ? `, puis ${count}` : '') : count;
    return `${from} : ${this.money(a.worksHt)} HT de travaux, ${String(pct).replace('.', ',')} % du marché.`;
  });
  protected readonly checkLook = CHECK_LOOK;
  protected readonly missing = computed(() => missingLines(this.data()?.missing ?? [], this.data()?.market.partyId ?? '',
    this.auth.can(PERM.CASH_READ) && this.auth.can(PERM.PARTY_MANAGE), this.auth.can(PERM.ORG_SETTINGS)));
  protected readonly rows = computed<AccountRow[]>(() => {
    const a = this.data()!.account;
    const out: AccountRow[] = [];
    if (a.advance) out.push({ label: 'Avance de démarrage', amount: a.advance, note: 'Versée par le client, remboursée sur chaque décompte' });
    out.push(
      { label: 'Net des décomptes émis', amount: a.netIssued, tab: 'decomptes', note: `Après retenue de garantie ${this.money(a.retentionKept)}, retenues fiscales ${this.money(a.taxesKept)}` },
      { label: 'Dû par le client', amount: a.due, strong: true },
      { label: 'Encaissé', amount: a.received, minus: true, tab: 'encaissements', note: this.receivedNote() },
      { label: 'Reste à encaisser', amount: a.left, strong: true },
    );
    return out;
  });
  /** What « Encaissé » already holds: the money before HYDRA, less the money given back (T295). */
  private receivedNote(): string | undefined {
    const d = this.data()!, back = d.receipts.filter(r => r.state === 'GIVEN_BACK').reduce((n, r) => n - r.amount, 0);
    return [d.opening?.received ? `dont ${this.money(d.opening.received)} avant HYDRA` : '', back ? `${this.money(back)} rendus au client, déjà enlevés` : ''].filter(Boolean).join(' ; ') || undefined;
  }
  protected readonly lineColumns: GridColumn[] = [
    { key: 'articleNo', label: 'N°', kind: 'mono' }, { key: 'designation', label: 'Désignation', sub: 'unit' }, { key: 'quantityText', label: 'Quantité du marché' },
    { key: 'unitPrice', label: 'Prix unitaire HT', kind: 'money' }, { key: 'amount', label: 'Montant HT', kind: 'money' },
    { key: 'doneText', label: 'Cumul décompté', sub: 'percent' }, { key: 'siteText', label: 'Accepté sur chantier' }, { key: 'doneAmount', label: 'Travaux HT', kind: 'money' },
  ];
  protected readonly lineRows = computed(() => (this.data()?.lines ?? []).map(l => ({ ...l, designation: l.provisional ? l.designation + ' (prix provisoire)' : l.designation, quantityText: l.gone ? 'Plus dans le bordereau' : qtyText(l.quantity), doneText: qtyText(l.done),
    siteText: qtyText(this.data()!.site[l.key]),
    percent: doneText(l) })));
  protected readonly lineTotals = computed(() => {
    const ls = this.data()?.lines ?? [];
    return { amount: ls.reduce((n, l) => n + l.amount, 0), doneAmount: ls.reduce((n, l) => n + l.doneAmount, 0) };
  });
  /** T452: the attachement signed behind a décompte, the paper behind money received. */
  protected readonly papers = moneyProofs();
  protected readonly decColumns: GridColumn[] = [
    { key: 'status', label: 'État', kind: 'status' }, { key: 'name', label: 'Décompte', sub: 'by' }, { key: 'periodEnd', label: 'Fin de période', kind: 'date' },
    { key: 'periodHt', label: 'Travaux HT de la période', kind: 'money' }, { key: 'net', label: 'Net à payer', kind: 'money' },
    { key: 'left', label: 'Reste à recevoir', kind: 'money' }, { key: 'proof', label: 'Preuve', kind: 'door' },
  ];
  protected readonly decRows = computed(() => (this.data()?.decomptes ?? []).map(d => ({ ...d, proof: d.opening ? null : this.papers.door(d.id), status: this.billOf(d.id)?.state.code ?? d.status, left: this.billOf(d.id)?.left ?? null, name: `N°${d.number}` + (d.clientRef ? ` (client ${d.clientRef})` : ''),
    by: this.lateOf(d.id) || (d.opening ? 'Situation de départ' : d.issuedBy ? `Émis par ${d.issuedBy}` : 'Ne compte pas tant qu\'il n\'est pas émis'), periodHt: d.figures?.periodHt ?? null, net: d.figures?.net ?? null })));
  protected readonly decTotals = computed(() => {
    const is = this.issued();
    return { periodHt: is.reduce((n, d) => n + (d.figures?.periodHt ?? 0), 0), net: is.reduce((n, d) => n + (d.figures?.net ?? 0), 0), left: is.reduce((n, d) => n + (this.billOf(d.id)?.left ?? 0), 0) };
  });
  protected readonly shown = computed<DecompteRow | null>(() => {
    const is = this.issued();
    return is.find(d => d.id === this.picked()) ?? is[is.length - 1] ?? null;
  });
  protected readonly draft = computed(() => this.data()?.decomptes.find(d => d.status === 'DRAFT') ?? null);
  /** The attachements signed by the client; null: not read, the page works without. */
  protected readonly signed = signal<SignedPage | null>(null);
  protected readonly shownLines = computed(() => { const s = this.shown(); return s?.figures ? figureLines(s.figures, s.opening ? undefined : this.ratesOn(s.periodEnd)) : []; });
  protected readonly recColumns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'date', label: 'Date', kind: 'date' }, { key: 'label', label: 'Libellé', sub: 'number' }, { key: 'amount', label: 'Montant', kind: 'money' }, { key: 'pays', label: 'Paie' }, { key: 'proof', label: 'Preuve', kind: 'door' },
  ];
  protected readonly recRows = computed(() => (this.data()?.receipts ?? []).map(r => ({ ...r, proof: r.id ? this.papers.door(r.id) : null, state: r.state ?? 'COUNTED', number: r.state === 'OPENING' ? 'Total reçu avant HYDRA' : r.number ? `Opération ${r.number}` : '',
    pays: r.state === 'COVERED' ? '' : r.state === 'RETENTION' ? 'La retenue de garantie' : r.state === 'GIVEN_BACK' ? 'Enlevé des derniers encaissements' : placesText(this.data()?.life?.receipts.find(x => x.id === r.id)) })));
  protected readonly recTotals = computed(() => ({ amount: (this.data()?.receipts ?? []).filter(r => r.state !== 'COVERED' && r.state !== 'RETENTION').reduce((n, r) => n + r.amount, 0) }));

  /** T88: the life of the bill shown, and the delay of the client. */
  protected readonly bill = computed(() => { const s = this.shown(); return s ? this.billOf(s.id) : null; });
  protected readonly delay = computed(() => { const l = this.data()?.life; return l ? delayText(l.delay) : ''; });
  /** D249: only the last bill, while the client has nothing in hand. The server decides. */
  protected readonly canTakeBack = computed(() => {
    const d = this.data(), b = this.bill(), is = this.issued();
    return !!d?.rights.issue && !d.draftId && !!b && !b.steps.length && !b.opening && is[is.length - 1]?.id === b.id;
  });
  private billOf(id: string) { return this.data()?.life?.bills.find(b => b.id === id) ?? null; }
  private lateOf(id: string): string { const b = this.billOf(id); return b && b.state.lateDays > 0 ? awaited(b) : ''; }

  constructor() {
    const tab = this.route.snapshot?.queryParamMap?.get('onglet');
    if (tab === 'delai' || tab === 'attendu' || tab === 'fin' || tab === 'decomptes') this.tab.set(tab);
    this.picked.set(this.route.snapshot?.queryParamMap?.get('voir') ?? null);
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id = p.get('id') ?? ''; this.load(); });
  }

  load(): void {
    this.failed.set(false);
    this.api.read(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.data.set(d); this.loadSigned(); this.asked(); this.papers.ask('operations', d.receipts.filter(r => r.id).map(r => r.id), true); },
      error: () => { this.data.set(null); this.failed.set(true); },
    });
  }

  protected loadSigned(): void {
    this.proofs.signed(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: p => this.signed.set(p), error: () => this.signed.set(null) });
    this.papers.ask('bills', (this.data()?.decomptes ?? []).map(d => d.id), true);
  }

  protected show(t: TabKey | undefined): void { if (t) this.tab.set(t); }

  /** T158: « Ouvrir le décompte » of a gap opens the draft once, then the address is the page's own. */
  private asked(): void {
    if (this.route.snapshot?.queryParamMap?.get('decompte') !== '1') return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { decompte: null }, queryParamsHandling: 'merge', replaceUrl: true });
    setTimeout(() => this.openDecompte());
  }

  protected openDecompte(): void { const d = this.data(); if (d?.rights.write) this.decompte().show(d, today(), this.signed()?.papers.find(p => p.decompteId === d.draftId)?.lines); }

  protected openOpening(): void { this.opening().show(this.data()!, today()); }

  protected pick(r: Record<string, unknown>): void {
    if (r['status'] === 'DRAFT') this.openDecompte();
    else this.picked.set(r['id'] as string);
  }

  protected pickReceipt(r: Record<string, unknown>): void {
    const d = this.data(), found = d?.receipts.find(x => x.id && x.id === r['id'] && x.state !== 'COVERED' && x.state !== 'GIVEN_BACK');
    if (d?.life?.rights.place && found) this.places().show(d, found);
  }

  protected decompteDone(warnings: string[]): void {
    for (const w of warnings) this.msgs.add({ severity: 'warn', summary: 'À vérifier', detail: w, life: 10000 });
    this.picked.set(null);
    this.tab.set('decomptes');
    this.load();
  }

  protected async takeBack(d: DecompteRow): Promise<void> {
    const reason = await this.asker.askWhy({ title: `Reprendre le décompte n°${d.number} ?`, why: 'Quelle erreur ?', yes: 'Reprendre en brouillon', no: 'Le garder',
      text: 'Il ne compte plus. Un brouillon avec les mêmes quantités prend sa place : corrigez-le, puis émettez-le. L\'ancien reste dans l\'historique.' });
    if (!reason) return;
    this.api.takeBack(d.id, d.version, reason).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.msgs.add({ severity: 'success', summary: 'Décompte repris en brouillon', detail: 'Corrigez les quantités, puis émettez-le.', life: 8000 }); this.decompteDone([]); },
      error: e => this.msgs.add({ severity: 'error', summary: 'Décompte non repris', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }),
    });
  }

  protected excel(d: DecompteRow): void {
    this.busy.set('excel');
    this.api.excel(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `decompte-${this.data()!.market.reference}-n${d.number}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.busy.set('');
      },
      error: () => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
