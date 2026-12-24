import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { BonLivraison, blStatusVisual, formatDateTime } from '@app/core/models/stock.model';
import { PERM } from '@app/core/permissions';
import { DocumentService, OpenOutcome } from '@app/core/services/document.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';

/** One delivery: what came in, where, for which order, and the supplier's paper. */
@Component({
    selector: 'app-bl-detail',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, ErrorComponent, HistoryComponent, IconComponent, PageComponent, RouterLink, StatusComponent],
    template: `
    <a class="back" routerLink="/stock/receptions"><hydra-icon name="back" /> Réceptions</a>
    @if (bl(); as b) {
      <hydra-page [title]="b.reference ? 'Livraison ' + b.reference : 'Livraison sans numéro'" [sub]="b.projectName ?? ''">
        <p class="state"><hydra-status [tone]="tone(b.status)" [label]="label(b.status)" /></p>
        <section class="card">
          <dl>
            <div><dt>Commande</dt><dd>{{ b.bcReference || 'Sans commande' }}</dd></div>
            <div><dt>Lieu</dt><dd>{{ b.locationName || '—' }}</dd></div>
            <div><dt>Reçu le</dt><dd>{{ fmt(b.receivedAt) }}</dd></div>
          </dl>
          <h2>Articles reçus</h2>
          <ul>
            @for (line of b.lines; track line.id) { <li><span>{{ line.itemName || 'Article sans nom' }}</span><strong>{{ qty(line.qtyReceived) }} {{ line.uom }}</strong></li> }
            @empty { <li>Aucun article.</li> }
          </ul>
          @if (b.documentId) {
            <h2>Bon de livraison du fournisseur</h2>
            <div class="acts"><hydra-button icon="read" label="Ouvrir" (press)="openProof()" /><hydra-button icon="download" label="Télécharger" (press)="downloadProof()" /></div>
          }
        </section>
        @if (b.status === 'CANCELLED') { <p class="muted">Cette réception ne compte plus : ses articles sont sortis du stock et la commande les attend de nouveau. Le motif est dans l'historique.</p> }
        @if (canMove() && b.status !== 'CANCELLED') {
          <div class="acts">
            @if (b.status === 'DRAFT') {
              <hydra-button class="first" kind="main" icon="ok" label="Recevoir" [busy]="posting()" (press)="post()" />
              <hydra-button icon="remove" label="Abandonner le brouillon" [disabled]="posting()" (press)="cancel()" />
            } @else { <hydra-button icon="redo" label="Annuler la réception" [busy]="posting()" (press)="takeBack()" /> }
          </div>
        }
        <hydra-history kind="RECEIPT" [id]="b.id" [mark]="b" />
      </hydra-page>
    } @else if (loading()) { <p role="status"><hydra-icon name="busy" /> Chargement…</p> }
    @else { <hydra-error text="Impossible de charger cette livraison." (retry)="load()" /> }
  `,
    styles: `
    :host { display: grid; gap: var(--hy-3); max-width: 800px; }
    .back { display: inline-flex; align-items: center; justify-self: start; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; text-decoration: none; }
    .state { margin: 0 0 var(--hy-4); }
    .card { display: grid; gap: var(--hy-3); margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dl, ul, h2 { margin: 0; padding: 0; }
    dl { display: grid; gap: var(--hy-2); }
    dl div, li { display: flex; justify-content: space-between; gap: var(--hy-3); }
    dt, .muted { color: var(--hy-ink-2); }
    dd { margin: 0; font-weight: 600; text-align: right; overflow-wrap: anywhere; }
    h2 { font-size: var(--hy-text-l); }
    li { padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    li span { overflow-wrap: anywhere; }
    li strong { white-space: nowrap; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    hydra-page > .acts { margin-bottom: var(--hy-4); }
    @media (max-width: 640px) { .acts > * { flex: 1 1 auto; } .first { flex-basis: 100%; } }
  `
})
export class BlDetailComponent implements OnInit {
  private purchase = inject(PurchaseService);
  private documentService = inject(DocumentService);
  private asker = inject(AskService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private msgs = inject(MessageService);
  bl = signal<BonLivraison | null>(null);
  loading = signal(true);
  posting = signal(false);
  canMove = computed(() => this.auth.can(PERM.STOCK_MOVE) || !!this.auth.me()?.isOwner);
  tone(status: string): Tone { return status === 'POSTED' ? 'ok' : status === 'CANCELLED' ? 'off' : 'wait'; }
  label = (status: string) => blStatusVisual(status).label;
  /** What was received, written the French way. */
  qty = (n: number) => n.toLocaleString('fr-FR', { maximumFractionDigits: 3 });
  fmt = formatDateTime;
  ngOnInit(): void { this.load(); }
  load(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) { this.loading.set(false); return; }
    this.loading.set(true);
    this.purchase.getBl(id).subscribe(bl => { this.bl.set(bl); this.loading.set(false); });
  }
  post(): void {
    const bl = this.bl(); if (!bl) return;
    this.posting.set(true);
    this.purchase.postBl(bl.id).subscribe(updated => {
      this.posting.set(false);
      if (updated) { this.bl.set(updated); this.msgs.add({ severity: 'success', summary: 'Livraison reçue', detail: 'Le stock est à jour.' }); }
    });
  }
  async cancel(): Promise<void> {
    const bl = this.bl(); if (!bl) return;
    if (!await this.asker.ask({ title: 'Abandonner ce brouillon ?', text: 'Rien n\'est entré en stock. Le brouillon ne pourra plus être reçu.', yes: 'Abandonner le brouillon', no: 'Le garder', danger: true })) return;
    this.posting.set(true);
    this.purchase.cancelBl(bl.id, 'Brouillon abandonné').subscribe(updated => {
      this.posting.set(false);
      if (updated) { this.bl.set(updated); this.msgs.add({ severity: 'success', summary: 'Brouillon abandonné' }); }
    });
  }

  /** D248: the wrong article, unit, quantity or chantier was received. Nothing is erased; the right delivery is typed again. */
  async takeBack(): Promise<void> {
    const bl = this.bl(); if (!bl) return;
    const reason = await this.asker.askWhy({ title: 'Annuler cette réception ?', why: 'Pourquoi ?', yes: 'Annuler la réception', no: 'La garder', danger: true,
      text: 'Ses articles sortent du stock et la commande les attend de nouveau. Saisissez ensuite la bonne réception.' });
    if (!reason) return;
    this.posting.set(true);
    this.purchase.cancelBl(bl.id, reason).subscribe(updated => {
      this.posting.set(false);
      if (updated) { this.bl.set(updated); this.msgs.add({ severity: 'success', summary: 'Réception annulée', detail: 'Saisissez maintenant la bonne réception.' }); }
    });
  }

  /** The supplier's paper, latest version. */
  onProofOutcome(o: OpenOutcome, verb: 'Ouverture' | 'Téléchargement'): void {
    if (o.kind === 'error') this.msgs.add({ severity: 'error', summary: verb + ' impossible', detail: o.message });
    else if (o.kind === 'downloaded' && o.reason === 'popup-blocked')
      this.msgs.add({ severity: 'info', summary: 'Fenêtre bloquée', detail: 'Le fichier a été téléchargé à la place.' });
  }
  openProof(): void {
    const bl = this.bl(); if (!bl?.documentId) return;
    this.documentService.openDocument(bl.documentId, bl.reference || 'livraison').subscribe(o => this.onProofOutcome(o, 'Ouverture'));
  }
  downloadProof(): void {
    const bl = this.bl(); if (!bl?.documentId) return;
    this.documentService.downloadDocument(bl.documentId, bl.reference || 'livraison').subscribe(o => this.onProofOutcome(o, 'Téléchargement'));
  }
}
