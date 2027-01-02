import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Params, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { VoiceSoundComponent } from '@app/features/voice/voice-sound.component';
import { DossierKind, dossierKind } from '@app/shared/chain/dossier-link.component';
import { dateText } from '@app/shared/forms/date-text';
import { AttachmentPrintComponent } from '@app/shared/proof/attachment-print.component';
import { ProofSheetComponent } from '@app/shared/proof/proof-sheet.component';
import { SumLinesComponent } from '@app/shared/proof/sum-lines.component';
import { ProofPaper } from '@app/shared/proof/proof.api';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { DossierApi, DossierPage, DossierPaper, DossierStep, afterText, hourText, saveBlob, waitText } from './dossier.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const PAGES: Record<DossierKind, { path: string; param?: string; perms: string[] }> = {
  PAYMENT: { path: '/tresorerie/operations/', perms: [PERM.CASH_READ, PERM.CASH_DRAFT] }, INVOICE: { path: '/stock/factures/', perms: [PERM.INVOICE_READ] },
  ORDER: { path: '/stock/commandes/', perms: [PERM.PURCHASE_READ] }, DELIVERY: { path: '/stock/receptions/', perms: [PERM.STOCK_VIEW] },
  CONTRACT: { path: '/sous-traitants/', perms: [PERM.SUBCONTRACT_READ] }, ATTACHMENT: { path: '', perms: [] }, BILL: { path: '', perms: [] }, ENTRY: { path: '/terrain/', perms: [PERM.FIELD_CREATE, PERM.PAPER_SEND] },
  NEED: { path: '/besoins', param: 'demande', perms: [PERM.FIELD_CREATE, PERM.STOCK_MOVE, PERM.PURCHASE_WRITE] }, MESSAGE: { path: '/a-ecouter', param: 'message', perms: [PERM.FIELD_CREATE, PERM.VOICE_LISTEN] },
  LETTER: { path: '/courriers', param: 'courrier', perms: [PERM.LETTER_READ] },
};

/** T159 « Le dossier »: the whole story of one payment, invoice, order, delivery, contract or site paper: who, when, which paper, how long. It only reads. */
@Component({
  selector: 'app-dossier',
  imports: [AttachmentPrintComponent, LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PageComponent, ProofSheetComponent, SumLinesComponent, RouterLink, StatusComponent, VoiceSoundComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="page() ? 'Le dossier : ' + page()!.title : 'Le dossier'" [sub]="sub()">
      @if (page()) { <hydra-button action icon="pdf" label="Dossier en PDF" [busy]="making()" (press)="pdf()" /> }
      @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else if (page(); as p) {
        <ol>
          @for (s of p.steps; track s.kind + s.id) {
            <li [class.self]="s.id === p.id">
              <div class="head">
                <h2>@if (link(s); as to) { <a [routerLink]="to.path" [queryParams]="to.params">{{ s.title }} {{ s.ref }}</a> } @else { {{ s.title }} {{ s.ref }} }</h2>
                <hydra-status [tone]="s.state === 'DONE' ? 'ok' : s.state === 'REFUSED' ? 'bad' : 'wait'" [label]="wait(s)" />
              </div>
              <p class="facts">{{ facts(s) }}</p>
              @if (s.sum?.length) { <app-sum-lines [lines]="s.sum!" [open]="s.id === p.id" /> }
              <div class="papers">
                @for (x of s.papers; track x.id) {
                  <a [href]="file(x)" target="_blank" rel="noopener" [attr.aria-label]="'Ouvrir ' + x.name">
                    @if (x.type.startsWith('image/')) { <img [src]="file(x)" alt="" loading="lazy" /> } @else { <span><hydra-icon name="pdf" /> {{ x.name }}</span> }</a>
                } @empty { @if (!s.sounds.length && !s.proofs) { <p class="none"><hydra-icon name="info" /> Pas de papier</p> } }
              </div>
              @for (x of s.sounds; track x) { <app-voice-sound [message]="s.id" [part]="x" [label]="'Voix de ' + (s.party ?? 'la personne')" /> }
              <ul>@for (a of s.acts; track $index) { <li><span>{{ hour(a.at) }}</span> <strong>{{ a.what }}</strong>{{ a.who ? ' : ' + a.who : '' }}@if (a.note) { <em>{{ a.note }}</em> }</li> }</ul>
              @if (paper(s) === 'ATTACHMENT') { <app-attachment-print [attachment]="s.id" /> }
              @if (wrong(s); as to) { <div><hydra-button icon="sign" label="Corriger une quantité" [link]="to" [params]="{ attachement: 'corriger', de: s.ref }" /></div> }
              @if (paper(s); as k) { <app-proof-sheet [kind]="k" [paper]="s.id" /> }
            </li>
          }
        </ol>
        @if (p.hidden) { <p class="none"><hydra-icon name="info" /> Votre rôle ne voit pas toutes les étapes de ce dossier.</p> }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    ol, ul { margin: 0; padding: 0; list-style: none; }
    ol { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); max-width: 900px; }
    ol > li { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    ol > li.self { border-color: var(--hy-brand); }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    a { color: var(--hy-brand); }
    .facts { margin: 0; }
    .papers { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .papers img { display: block; width: 120px; height: 120px; object-fit: cover; object-position: top; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .papers span { display: flex; align-items: center; gap: var(--hy-2); min-height: 44px; padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); overflow-wrap: anywhere; }
    .none { display: flex; gap: var(--hy-2); margin: 0; color: var(--hy-ink-2); }
    ul li { overflow-wrap: anywhere; }
    ul span { margin-inline-end: var(--hy-2); color: var(--hy-ink-2); font-variant-numeric: tabular-nums; }
    em { display: block; color: var(--hy-ink-2); font-style: normal; font-size: var(--hy-text-s); }
  `,
})
export class DossierComponent {
  private readonly api = inject(DossierApi);
  private readonly auth = inject(AuthService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private kind: DossierKind | null = null;
  private id = '';
  protected readonly page = signal<DossierPage | null>(null);
  protected readonly failed = signal('');
  protected readonly making = signal(false);
  protected readonly wait = waitText;
  protected readonly hour = hourText;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.kind = dossierKind(p.get('kind') ?? ''); this.id = p.get('id') ?? ''; this.load(); });
  }

  protected load(): void {
    this.failed.set('');
    this.page.set(null);
    if (!this.kind) { this.failed.set('Dossier introuvable.'); return; }
    this.api.read(this.kind, this.id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => this.page.set(p),
      error: (e: HttpErrorResponse) => this.failed.set(e.status === 404 ? 'Dossier introuvable, ou vous ne le voyez pas.' : 'Impossible de lire ce dossier.'),
    });
  }

  protected sub(): string {
    const p = this.page();
    return p ? [p.party, p.project, p.amount === null ? '' : `${moneyText(p.amount)} TND`].filter(Boolean).join(' · ') : '';
  }

  protected facts(s: DossierStep): string {
    return [s.party, s.date ? dateText(s.date) : '', s.amount === null ? '' : `${moneyText(s.amount)} TND`, afterText(s)].filter(Boolean).join(' · ');
  }

  protected link(s: DossierStep): { path: string; params: Params } | null {
    const to = PAGES[s.kind];
    return to.path && to.perms.some(x => this.auth.can(x)) ? { path: to.param ? to.path : to.path + s.id, params: to.param ? { [to.param]: s.id } : {} } : null;
  }
  /** T459: a validated attachement never changes; its mistake is corrected by the next one, which opens filled with what is validated. */
  protected wrong(s: DossierStep): string | null {
    const contract = this.page()?.steps.find(x => x.kind === 'CONTRACT')?.id;
    return s.kind === 'ATTACHMENT' && s.id === this.id && s.state === 'DONE' && contract && this.auth.can(PERM.SUBCONTRACT_WRITE) ? `/sous-traitants/${contract}` : null;
  }
  protected paper(s: DossierStep): ProofPaper | null { return s.kind === 'ATTACHMENT' || s.kind === 'BILL' ? s.kind : null; }
  protected file(x: DossierPaper): string { return `/api/dossiers/${this.kind}/${this.id}/files/${x.id}`; }

  protected pdf(): void {
    this.making.set(true);
    this.api.pdf(this.kind!, this.id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: f => { this.making.set(false); saveBlob(f, `dossier-${(this.page()?.steps.find(s => s.id === this.id)?.ref ?? 'paiement').replace(/[^\w-]+/g, '-')}.pdf`); },
      error: () => { this.making.set(false); this.msgs.add({ severity: 'error', summary: "Le PDF n'a pas pu être fait. Réessayez." }); },
    });
  }
}
