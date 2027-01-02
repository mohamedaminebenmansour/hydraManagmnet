import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { HistoryComponent } from '@app/shared/history/history.component';
import { dateText } from '@app/shared/forms/date-text';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { AskService } from '@app/shared/ui/ask.service';
import { DossierLinkComponent, dossierLink } from '@app/shared/chain/dossier-link.component';
import { RockPriceComponent } from '@app/shared/rock-price/rock-price.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { SubAdvanceComponent } from './advance.component';
import { StatementAnswerComponent } from './statement-answer.component';
import { ContractHandsComponent } from './contract-hands.component';
import { AmendmentFormComponent } from './amendment-form.component';
import { AttachmentFormComponent } from './attachment-form.component';
import { ChargeAddComponent } from './charge-add.component';
import { ContractFormComponent } from './contract-form.component';
import { ContractFactsComponent } from './contract-facts.component';
import { ContractReadyComponent } from './contract-ready.component';
import { ContractSiteComponent } from './contract-site.component';
import { ContractTextComponent } from './contract-text.component';
import { ContractProofsComponent } from './contract-proofs.component';
import { OpeningFormComponent } from './opening-form.component';
import { ReleaseFormComponent } from './release-form.component';
import { RetentionAskComponent } from './retention-ask.component';
import { Candidate, Charge, Decision, Detail, Evidence, InvoiceBoard, SubcontractApi } from './subcontract.api';
import { DECISIONS, SOURCES, STATES, qtyText, rateText, readNumber, releasedText, SOURCE_ICONS, handedWords, priceMissing } from './subcontract-words';
import { LineProofComponent, proofDoor } from './line-proof.component';
import { LawPapersComponent } from './law-papers.component';
import { SupplyTableComponent } from './supply-table.component';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';
import { RemindComponent } from '@app/features/letter/remind.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type TabKey = 'compte' | 'travaux' | 'chantier' | 'attachements' | 'deductions' | 'paiements' | 'contrat';

/** One line of « Compte » (ST1): the sign is in the words, the amount is positive. tab: where its documents are. */
interface AccountRow { label: string; amount: number; strong?: boolean; bad?: boolean; minus?: boolean; plus?: boolean; tab?: TabKey; /** T434: the key of its evidence. */ proof?: string; note?: string }

const ATT_LOOK: Record<string, StatusLook> = {
  VALIDATED: { label: 'Validé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  DRAFT: { label: 'Brouillon', icon: 'pi-pencil', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  PAID: { label: 'Payé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  IN_PROGRESS: { label: 'En attente de visa', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  OPENING: { label: 'Avant HYDRA', icon: 'pi-history', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  GIVEN_BACK: { label: 'Rendu', icon: 'pi-undo', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  COVERED: { label: 'Déjà compris', icon: 'pi-check', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/**
 * T24, the page of one subcontract (spec §8): « Reste à payer » first (DS-06), then the account line by line, each line with its documents.
 * Every figure comes from the server (ContractDetail); « Demander le paiement » opens the one money form, filled (ST8).
 */
@Component({
  selector: 'app-contract',
  imports: [NgTemplateOutlet, RockPriceComponent, LoadingComponent, ContractSiteComponent, ContractTextComponent, RemindComponent, DossierLinkComponent, StartMarkComponent, HistoryComponent, AmendmentFormComponent, AttachmentFormComponent, ButtonComponent, ChargeAddComponent, ContractFactsComponent, ContractFormComponent, ContractProofsComponent, ContractReadyComponent, DocumentFileActionsComponent, ErrorComponent, GridComponent, IconComponent,
    OpeningFormComponent, ReleaseFormComponent, RetentionAskComponent, LineProofComponent, LawPapersComponent, ContractHandsComponent, StatementAnswerComponent, SubAdvanceComponent, SupplyTableComponent,
    MoneyComponent, PageComponent, StatusComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contract.component.html',
  styleUrl: './contract.component.scss',
})
export class ContractComponent {
  private readonly api = inject(SubcontractApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly form = viewChild.required(ContractFormComponent);
  protected readonly attachment = viewChild.required(AttachmentFormComponent);
  protected readonly charge = viewChild.required(ChargeAddComponent);
  protected readonly amendment = viewChild.required(AmendmentFormComponent);
  protected readonly opening = viewChild.required(OpeningFormComponent);
  protected readonly release = viewChild.required(ReleaseFormComponent);
  /** ST14: the price typed for a stock exit given to him, before « Rattacher » (the proposed price otherwise). */
  protected readonly prices = signal<Partial<Record<string, string>>>({});

  protected readonly data = signal<Detail | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly tab = signal<TabKey>('compte');
  private id = '';

  protected readonly states = STATES;
  protected readonly decisions = DECISIONS;
  protected readonly sources = SOURCES;
  protected readonly sourceIcons = SOURCE_ICONS;
  protected readonly day = dateText;
  protected readonly qty = qtyText;
  protected readonly abs = Math.abs;
  protected readonly rate = rateText;
  protected readonly money = (v: number | null | undefined) => moneyText(v) + ' TND';
  protected readonly look = (s: string) => ATT_LOOK[s] ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

  protected readonly tabs = computed<{ key: TabKey; label: string }[]>(() => {
    const d = this.data();
    const n = (k: number) => (k ? ` (${k})` : '');
    return [
      { key: 'compte', label: 'Compte' }, { key: 'travaux', label: 'Travaux' + n(d?.lines.length ?? 0) }, { key: 'chantier', label: 'Sur le chantier' },
      { key: 'attachements', label: 'Attachements' + n(d?.attachments.length ?? 0) }, { key: 'deductions', label: 'Déductions' + n((d?.charges.length ?? 0) + (d?.handed.length ?? 0)) },
      { key: 'paiements', label: 'Paiements' + n(d?.payments.length ?? 0) },
      { key: 'contrat', label: d?.signed ? 'Contrat signé' : 'Contrat à signer' },
    ];
  });
  protected readonly title = computed(() => { const c = this.data()?.contract; return c ? `${c.partyName} · ${c.reference}` : 'Sous-traitant'; });
  protected readonly sub = computed(() => { const c = this.data()?.contract; return c ? `${c.projectName} — ${c.title}` : ''; });
  protected readonly terms = computed(() => {
    const c = this.data()!.contract;
    return [c.priceBasis === 'HT' ? `Prix HT, TVA ${this.vatText(this.data()!)}` : 'Prix TTC', `retenue de garantie ${rateText(c.retentionRate)}`,
      `avance au plus ${rateText(c.advanceCapRate)} du contrat`, c.signedOn ? `signé le ${dateText(c.signedOn)}` : 'date de signature non saisie'].join(' · ');
  });
  /** T85 (TX6): « 19 %, puis 20 % à partir du 01/01/2027 »: each attachement keeps the rate of its last day. */
  private vatText(d: Detail): string {
    return [rateText(d.contract.vatRate), ...(d.rates ?? []).filter(r => r.kind === 'VAT').map(r => `${rateText(r.rate)} à partir du ${dateText(r.from)}`)].join(', puis ');
  }
  protected readonly rows = computed<AccountRow[]>(() => {
    const d = this.data()!, a = d.account, c = d.contract, ht = c.priceBasis === 'HT';
    const out: AccountRow[] = [{ label: 'Travaux validés' + (ht ? ' HT' : ''), amount: a.works, tab: 'travaux', note: this.worksNote(d) }];
    const back = d.payments.filter(p => p.state === 'GIVEN_BACK').reduce((n, p) => n - p.amount, 0);
    const before = (v: number | undefined) => (v ? `dont ${this.money(v)} avant HYDRA` : undefined);
    if (ht) out.push({ label: `TVA ${this.vatText(d)}`, amount: a.vat, proof: 'TAX' }, { label: 'Travaux TTC', amount: a.worksTtc, strong: true });
    out.push(
      { label: c.receivedOn ? `Retenue de garantie ${releasedText(c.receivedOn, c.releaseBasis, c.releaseRef, dateText)}` : `Retenue de garantie ${rateText(c.retentionRate)}`,
        amount: a.retention, minus: true, proof: 'GUARANTEE' },
      { label: 'Fourni ou prêté par nous', amount: a.supplied, minus: true, tab: 'deductions', note: before(d.opening?.supplied) },
      { label: 'Payé à sa place', amount: a.paidForHim, minus: true, tab: 'deductions', note: before(d.opening?.paidFor) },
      ...(a.late ? [{ label: 'Retard', amount: a.late, minus: true, tab: 'deductions' as const }] : []),
      { label: 'Dû au sous-traitant', amount: a.due, strong: true },
      { label: 'Déjà payé', amount: a.paid, minus: true, tab: 'paiements', note: [a.advanceGiven ? `dont ${this.money(a.advanceGiven)} d'avance` : before(d.opening?.paid),
        back ? `${this.money(back)} rendus par lui, déjà enlevés` : ''].filter(Boolean).join(' ; ') || undefined },
    );
    if (a.inCircuit) out.push({ label: 'Bons en circuit (en attente de visa)', amount: a.inCircuit, minus: true, tab: 'paiements' });
    if (a.advanceOpen) out.push({ label: 'Avance encore ouverte', amount: a.advanceOpen, plus: true, note: 'ses prochaines situations la rembourseront' });
    out.push({ label: 'Reste à payer', amount: a.left, strong: true, bad: a.aboveCap });
    return out;
  });
  protected readonly lineColumns: GridColumn[] = [
    { key: 'code', label: 'N°', kind: 'mono' }, { key: 'designation', label: 'Désignation', sub: 'unit' }, { key: 'quantityText', label: 'Quantité du contrat' },
    { key: 'unitPrice', label: 'Prix unitaire', kind: 'money' }, { key: 'amount', label: 'Montant', kind: 'money' }, { key: 'doneText', label: 'Cumul validé', sub: 'percent' },
    { key: 'doneAmount', label: 'Travaux validés', kind: 'money' }, { key: 'proof', label: 'Preuve', kind: 'door' },
  ];
  protected readonly lineRows = computed(() => this.data()!.lines.map(l => ({ ...l, proof: this.proof('WORK:' + l.id), code: l.code ?? String(l.position),
    unit: 'Unité : ' + l.unit + (l.addedBy ? ` · ajoutée par l'avenant n°${l.addedBy}` : '') + (l.article ? ` · article ${l.article}` : ''),
    quantityText: `${qtyText(l.quantity)} ${l.unit}` + (l.amended ? ` (avenant ${l.amended > 0 ? '+' : '−'}${qtyText(Math.abs(l.amended))})` : ''), doneText: `${qtyText(l.done)} ${l.unit}`, percent: `${Math.round((l.done / l.quantity) * 100)} %`
      + (l.done > l.quantity ? ' · au-delà du contrat' : '') + (l.draft ? ` · brouillon ${qtyText(l.draft)}` : '') }) as Record<string, unknown>));
  protected readonly lineTotals = computed(() => ({ amount: this.data()!.lines.reduce((n, l) => n + l.amount, 0), doneAmount: this.data()!.lines.reduce((n, l) => n + l.doneAmount, 0) }));
  protected readonly attColumns: GridColumn[] = [
    { key: 'status', label: 'État', kind: 'status' }, { key: 'name', label: 'Attachement', sub: 'by' }, { key: 'periodEnd', label: 'Fin de période', kind: 'date' },
    { key: 'invoiceText', label: 'Facture' }, { key: 'periodAmount', label: 'De la période', kind: 'money' }, { key: 'cumulAmount', label: 'Cumul', kind: 'money' },
  ];
  /** T155 (FS4): which invoice proves each attachement, and the ones still to receive. null while unknown. */
  protected readonly invoices = signal<InvoiceBoard | null>(null);
  protected readonly toClass = computed(() => [...(this.invoices()?.unsaid ?? []).map(f => ({ ...f, why: 'personne n\'a dit pour quelle situation' })),
    ...(this.invoices()?.waiting ?? []).map(f => ({ ...f, why: 'arrivée avant la situation' }))]);
  private invoiceText(id: string): string {
    const s = this.invoices()?.situations.find(x => x.id === id);
    if (!s) return '—';
    return s.invoice ? (s.invoice.reference ?? 'Sans numéro') + (s.invoice.status === 'DRAFT' ? ' (à valider)' : '') : s.opening ? 'Avant HYDRA' : s.amount > 0 ? 'À recevoir' : '—';
  }
  protected readonly attRows = computed(() => this.data()!.attachments.map(a => ({ ...a, invoiceText: this.invoiceText(a.id), name: `N°${a.number}` + (a.number === this.data()!.opening?.number ? ' · situation de départ' : ''),
    by: a.status === 'VALIDATED' ? `Validé par ${a.validatedBy ?? '—'}` : a.overBy ? `Dépasse le contrat : demandé par ${a.overBy}, une deuxième personne confirme. Ne compte pas encore.` : 'Ne compte pas tant qu\'il n\'est pas validé' }) as Record<string, unknown>));
  protected readonly attTotals = computed(() => ({ periodAmount: this.data()!.attachments.filter(a => a.status === 'VALIDATED').reduce((n, a) => n + a.periodAmount, 0) }));
  protected readonly payColumns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'date', label: 'Date', kind: 'date' }, { key: 'label', label: 'Libellé', sub: 'numberText' },
    { key: 'modeText', label: 'Payé par', sub: 'withheldText' }, { key: 'amount', label: 'Montant', kind: 'money' }, { key: 'proof', label: 'Preuve', kind: 'door' },
  ];
  protected readonly payRows = computed(() => this.data()!.payments.map(p => ({ ...p, proof: p.id ? this.proof('PAYMENT:' + p.id) : { label: 'Pas de papier : avant HYDRA', open: false }, modeText: [p.mode, p.reference].filter(Boolean).join(' ') || '—',
    withheldText: p.withheld ? `dont ${moneyText(p.withheld)} retenus pour l'État` : '', numberText: p.state === 'OPENING' ? 'Total payé avant HYDRA' : p.number ?? 'Pas encore de numéro' }) as Record<string, unknown>));
  protected readonly payTotals = computed(() => ({ amount: this.data()!.payments.filter(p => p.state !== 'COVERED').reduce((n, p) => n + p.amount, 0) }));
  /** The money form, filled (ST8). */
  protected readonly bonParams = computed(() => this.params(this.data()?.bon ?? null));
  protected readonly advanceParams = computed(() => { const p = this.params(this.data()?.advance ?? null); return p && { ...p, moneyKind: 'ADVANCE' }; });

  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id = p.get('id') ?? ''; this.load(); });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const t = p.get('onglet') as TabKey;
      this.tab.set(['compte', 'travaux', 'chantier', 'attachements', 'deductions', 'paiements', 'contrat'].includes(t) ? t : 'compte');
    });
  }

  /** T434: the papers behind each line, beside the account. null while unknown: then no line speaks of proof. */
  private readonly evidence = signal<Map<string, Evidence> | null>(null);
  protected readonly lineProof = viewChild.required(LineProofComponent);
  protected proof(key: string) { return proofDoor(this.evidence()?.get(key)); }
  protected seeProof(title: unknown, key: string): void { this.lineProof().show(String(title), this.evidence()?.get(key)); }

  load(): void {
    this.failed.set(false);
    this.api.read(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.data.set(d); this.loadInvoices(); this.loadEvidence(); this.asked(); },
      error: () => { this.data.set(null); this.failed.set(true); },
    });
  }

  /** Beside the account: without it the page stays whole. */
  private loadInvoices(): void {
    this.api.invoices(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: b => this.invoices.set(b), error: () => this.invoices.set(null) });
  }

  private loadEvidence(): void {
    this.api.evidence(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: all => this.evidence.set(new Map(all.map(e => [e.key, e]))), error: () => this.evidence.set(null) });
  }

  /** T42: read again when the contract changes, or only his guarantee. */
  private readonly said = signal(0);
  protected readonly mark = computed(() => [this.data(), this.said()]);
  protected again(): void { this.said.update(n => n + 1); }

  /** To the part of « Contrat » that corrects a missing thing. The parts load one after the other, so it goes there twice. */
  /** The tab « Contrat » is long: its parts, one press away. */
  protected readonly jumps = [{ code: 'FACTS', label: 'Réponses' }, { code: 'TEXT', label: 'Texte' }, { code: 'SIGNED', label: 'Signature' }, { code: 'GUARANTEE', label: 'Garantie et papiers' }, { code: 'SUPPLY', label: 'Qui fournit quoi' }];

  protected goFix(code: string): void {
    this.show('contrat');
    for (const wait of [150, 900]) setTimeout(() => document.getElementById('ct-' + code.toLowerCase())?.scrollIntoView({ block: 'start' }), wait);
  }

  protected show(t: TabKey | undefined): void {
    if (t) void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: t === 'compte' ? null : t }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** T158: « Ouvrir l'attachement » of a gap opens the draft once. */
  private asked(): void {
    const asked = this.route.snapshot?.queryParamMap?.get('attachement'), wrong = this.route.snapshot?.queryParamMap?.get('de') ?? '';
    if (asked !== '1' && asked !== 'corriger') return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { attachement: null, de: null }, queryParamsHandling: 'merge', replaceUrl: true });
    setTimeout(() => { this.openAttachment(); if (asked === 'corriger') this.attachment().correct(wrong); });
  }

  protected openAttachment(r?: Record<string, unknown>): void {
    const d = this.data()!;
    if (r && r['status'] !== 'DRAFT') { void this.router.navigateByUrl(dossierLink('ATTACHMENT', String(r['id']))); return; }           // validated: its story and its paper
    if (d.rights.write) this.attachment().show(d, new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' }));
  }

  protected openOpening(): void {
    this.opening().show(this.data()!, new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' }));
  }

  private worksNote(d: Detail): string {
    const n = d.validatedCount - (d.opening ? 1 : 0), count = n === 1 ? '1 attachement validé' : `${n} attachements validés`;
    return d.opening ? `Situation de départ n°${d.opening.number}` + (n ? ` + ${count}` : '') : count;
  }

  protected attached(warnings: string[]): void {
    this.msgs.add({ severity: 'success', summary: 'Attachement enregistré' });
    for (const w of warnings) this.msgs.add({ severity: 'warn', summary: 'À vérifier', detail: w, life: 10000 });
    this.load();
  }

  protected decide(c: Charge, decision: Decision, why: string | null = null): void {
    this.busy.set(c.id + decision);
    this.api.decide(c.id, { decision, unitPrice: null, note: why ?? c.note, version: c.version }).subscribe({
      next: () => { this.busy.set(''); this.load(); },
      error: async e => {
        this.busy.set('');
        // QA-4: against the contract, the server asks why; the same press goes again with the reason.
        if (e.error?.code === 'SUB_CHARGE_REASON' && why === null) {
          const said = await this.asker.askWhy({ title: 'Décider autrement que le contrat ?', text: serverMessage(e, ''), why: 'Pourquoi ?', yes: 'Enregistrer' });
          if (said) this.decide(c, decision, said);
          return;
        }
        this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
      },
    });
  }

  protected unlink(c: Charge): void {
    this.busy.set(c.id);
    this.api.unlink(c.id, c.version).subscribe({
      next: () => { this.busy.set(''); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non retiré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected readonly handedText = computed(() => handedWords(this.data()!.handed, this.data()!.contract.partyName));
  /** QA-9: what one press can link: his contract says it all. The server decides again. */
  protected readonly ready = computed(() => (this.data()?.handed ?? []).filter(c => !c.doubt && (c.decision === 'DEDUCT' && c.fixed || c.decision === 'OFFERED' && c.source === 'LENT')).length);

  protected attachReady(): void {
    this.busy.set('ready');
    this.api.linkReady(this.data()!.contract.id).subscribe({
      next: r => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: r.linked === 1 ? '1 ligne rattachée' : `${r.linked} lignes rattachées` }); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non rattaché', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected openRelease(): void {
    this.release().show(this.data()!, new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' }));
  }

  /** ST11/ST17: takes the release back (the retention is kept again). */
  protected reception(): void {
    const c = this.data()!.contract;
    const today = new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });
    this.busy.set('reception');
    this.api.reception(c.id, c.receivedOn ? null : today, c.version).subscribe({
      next: () => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: c.receivedOn ? 'Libération retirée : la retenue est gardée' : 'Retenue de garantie libérée' }); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Impossible', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected async remove(): Promise<void> {
    const c = this.data()!.contract;
    if (!await this.asker.ask({ title: 'Supprimer ce contrat ?', text: `${c.reference}, ${c.partyName} : il quitte la liste.`, yes: 'Oui, supprimer le contrat', no: 'Le garder', danger: true })) return;
    this.busy.set('remove');
    this.api.archive(c.id, c.version).subscribe({
      next: () => { this.msgs.add({ severity: 'success', summary: 'Contrat supprimé' }); void this.router.navigate(['/sous-traitants']); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Impossible', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected pdf(): void {
    const c = this.data()!.contract;
    this.busy.set('pdf');
    this.api.statement(c.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `releve-${c.reference}.pdf`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.busy.set('');
      },
      error: () => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }

  protected openAmendment(): void {
    this.amendment().show(this.data()!, new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' }));
  }

  protected amended(): void { this.load(); this.show('travaux'); }

  protected typePrice(c: Candidate, text: string): void { this.prices.update(p => ({ ...p, [c.refId]: text })); }

  protected handedPrice(c: Candidate): string { return this.prices()[c.refId] ?? (c.price == null ? '' : String(c.price).replace('.', ',')); }

  protected handedAmount(c: Candidate): string {
    const p = readNumber(this.handedPrice(c));
    return p == null || c.quantity == null ? '—' : this.money(Math.round(c.quantity * p * 1000) / 1000);
  }

  /** ST14: one click links the exit at the price shown; the contract rule then says whether it is deducted (ST7). */
  protected attach(c: Candidate): void {
    const price = c.source === 'PAYMENT' ? null : readNumber(this.handedPrice(c));
    if (priceMissing(c, price)) {
      this.msgs.add({ severity: 'warn', summary: 'Prix manquant', detail: `Indiquez le prix unitaire de « ${c.label} ».` });
      return;
    }
    this.busy.set(c.refId);
    this.api.link(this.data()!.contract.id, { source: c.source, refId: c.refId, unitPrice: price, note: null }).subscribe({
      next: () => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: 'Rattaché au compte' }); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non rattaché', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected chargeWhat(c: Charge): string {
    return c.source === 'LATE' ? 'D\'après son contrat' : c.source === 'PAYMENT' ? c.who ?? 'Paiement' : `${qtyText(c.quantity)} ${c.unit ?? ''}` + (c.unitPrice == null ? '' : ` × ${moneyText(c.unitPrice)}`);
  }

  private params(b: { amount: number; label: string } | null): Record<string, string> | undefined {
    const c = this.data()?.contract;
    return b && c ? { type: 'OUT', amount: String(b.amount), partyId: c.partyId, projectId: c.projectId, label: b.label } : undefined;
  }
}
