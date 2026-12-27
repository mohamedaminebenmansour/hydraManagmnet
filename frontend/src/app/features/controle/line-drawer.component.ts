import { Component, HostListener, computed, effect, inject, signal } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';
import { ControleStore } from './controle.store';
import { ControleDrawerService } from './controle-drawer.service';
import { ControleService, JustifBody } from '@app/core/services/controle.service';
import { AuthService } from '@app/core/auth.service';
import {
  STATUS, DOCS, FLAGS, money, dfmt, slug,
} from './controle-format';

/**
 * LineDrawerComponent — placed ONCE in ControleLayoutComponent. Port of
 * openLine() from the prototype: a right-side drawer showing a money line
 * or a subcontractor line, with its justification form.
 */
@Component({
    selector: 'ctl-line-drawer',
    imports: [DateInputComponent, FormsModule, DrawerModule],
    templateUrl: './line-drawer.component.html',
    styleUrl: './line-drawer.component.scss'
})
export class LineDrawerComponent {
  protected store = inject(ControleStore);
  private drawer = inject(ControleDrawerService);
  private api = inject(ControleService);
  protected auth = inject(AuthService);
  private msgs = inject(MessageService);
  private router = inject(Router);

  // Exposed to template
  protected STATUS = STATUS;
  protected DOCS = DOCS;
  protected FLAGS = FLAGS;
  protected money = money;

  protected visible = signal(false);
  protected saving = signal(false);
  protected staleError = signal(false);
  protected fieldErrors = signal<Record<string, string>>({});

  // Form signals
  protected statut = signal<JustifStatut>('none');
  protected docType = signal('');
  protected reference = signal('');
  protected docDate = signal('');
  protected docAmount = signal('');
  protected note = signal('');

  // The current line (money line or st line)
  protected line = signal<{ kind: 'line'; data: import('@app/core/services/controle.service').CtlLine }
    | { kind: 'st'; data: import('@app/core/services/controle.service').CtlStLine } | null>(null);

  private lineKey = signal<string | null>(null);

  // ── Computed ────────────────────────────────────────────────────────────
  protected title = computed(() => {
    const l = this.line();
    if (!l) return '';
    if (l.kind === 'line') return l.data.desig || 'Ligne sans désignation';
    return l.data.desig || 'Ligne du compte sous-traitant';
  });

  protected amount = computed(() => {
    const l = this.line();
    if (!l) return 0;
    if (l.kind === 'line') return l.data.d || l.data.e;
    return l.data.paye || l.data.travaux;
  });

  protected currentFlags = computed(() => {
    const l = this.line();
    if (!l) return [];
    return l.data.flags;
  });

  protected canWrite = computed(() => this.auth.can('CTL_JUSTIFY'));

  protected updatedAtDisplay = computed(() => {
    const key = this.lineKey();
    if (!key) return null;
    const j = this.store.jOf(key);
    if (!j?.updatedAt) return null;
    return new Date(j.updatedAt).toLocaleString('fr-FR');
  });

  protected diffText = computed(() => {
    const v = parseFloat(this.docAmount().replace(/\s/g, '').replace(',', '.'));
    if (isNaN(v)) return '';
    const amt = this.amount();
    if (Math.abs(v - amt) < 0.0005) return 'Le document couvre exactement la ligne.';
    return `Écart avec la ligne : ${money(v - amt)} TND`;
  });

  // Details list (dl) — computed from the line type
  protected details = computed<{ label: string; html: string }[]>(() => {
    const l = this.line();
    if (!l) return [];
    const items: { label: string; html: string }[] = [];
    if (l.kind === 'line') {
      const line = l.data;
      items.push({ label: 'Date', html: dfmt(line.date) });
      items.push({ label: 'Compte', html: this.escape(this.store.acctById().get(line.acct)?.name ?? 'Sans compte') });
      items.push({ label: 'Projet', html: this.escape(line.proj) });
      items.push({ label: 'Sens', html: this.escape(
        this.store.isTransfer(line) ? 'Transfert entre comptes'
        : (line.e && line.d ? 'Entrée et sortie (payé par le partenaire)'
           : (line.e ? 'Entrée' : 'Sortie'))) });
      items.push({ label: 'Montant', html: `<span class="num">${money(this.amount())} TND</span>` });
      if (line.mode) items.push({ label: 'Paiement', html: this.escape(line.mode) });
      if (line.poste) items.push({ label: 'Catégorie', html: this.escape(line.poste) });
      if (line.cat) items.push({ label: "Catégorie dans l'Excel", html: this.escape(line.cat) });
      if (line.party) items.push({ label: 'Sous-traitant', html: this.escape(line.party) });
      if (line.bon) items.push({ label: 'N° de bon', html: this.escape(line.bon) });
      if (line.fct) items.push({ label: 'Facture (Excel)', html: this.escape(line.fct) });
      if (line.obs) items.push({ label: 'Observation', html: this.escape(line.obs) });
      items.push({ label: "Dans l'Excel", html: this.escape(`Feuille « ${line.sheet} », ligne ${line.row}`) });
      // Linked subcontractor account
      if (line.stLink) {
        const stLine = this.store.stById().get(line.stLink);
        const stAcct = stLine ? this.store.stAcctById().get(stLine.st) : null;
        if (stAcct) {
          const href = `/controle/sous-traitants/${slug(stAcct.person)}`;
          items.push({ label: 'Compte sous-traitant',
            html: `<a href="${href}">${this.escape(`${stAcct.person} · ${stAcct.proj} (feuille « ${stAcct.sheet} », ligne ${stLine?.row})`)}</a>` });
        }
      }
    } else {
      const s = l.data;
      const a = this.store.stAcctById().get(s.st);
      items.push({ label: 'Date', html: dfmt(s.date) });
      if (a) items.push({ label: 'Sous-traitant', html: this.escape(`${a.person} · ${a.proj}`) });
      items.push({ label: 'Nature', html: this.escape(
        s.travaux ? 'Travaux (crédit du sous-traitant)' : 'Paiement au sous-traitant') });
      items.push({ label: 'Montant', html: `<span class="num">${money(this.amount())} TND</span>` });
      if (s.mode) items.push({ label: 'Paiement', html: this.escape(s.mode) });
      items.push({ label: "Dans l'Excel", html: this.escape(`Feuille « ${s.sheet} », ligne ${s.row}`) });
      // Payé depuis
      if (s.paye) {
        if (s.link) {
          const m = this.store.lineById().get(s.link);
          if (m) {
            const acctName = this.store.acctById().get(m.acct)?.name ?? 'Sans compte';
            items.push({ label: 'Payé depuis',
              html: `<button class="link-btn" onclick="void(0)" data-link="${m.id}">${this.escape(`${acctName} · ${m.sheet} ligne ${m.row}`)}</button>` });
          } else {
            items.push({ label: 'Payé depuis', html: '<span class="chip red">Non retrouvé dans les caisses</span>' });
          }
        } else {
          items.push({ label: 'Payé depuis', html: '<span class="chip red">Non retrouvé dans les caisses</span>' });
        }
      }
    }
    return items;
  });

  // Field error entries for template iteration
  protected fieldErrorEntries = computed(() => Object.entries(this.fieldErrors()));

  // ── Init ──────────────────────────────────────────────────────────────────
  constructor() {
    // React to drawer.openKey changes
    effect(() => {
      const key = this.drawer.openKey();
      if (key) {
        this.openForKey(key);
      } else {
        this.visible.set(false);
        this.line.set(null);
      }
    }, { allowSignalWrites: true });
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.visible()) this.close();
  }

  private openForKey(key: string): void {
    const moneyLine = this.store.lineById().get(key);
    if (moneyLine) {
      this.line.set({ kind: 'line', data: moneyLine });
    } else {
      const stLine = this.store.stById().get(key);
      if (stLine) {
        this.line.set({ kind: 'st', data: stLine });
      } else {
        this.line.set(null);
        this.visible.set(false);
        return;
      }
    }
    this.lineKey.set(key);
    this.staleError.set(false);
    this.fieldErrors.set({});
    // Load justification values
    const j = this.store.jOf(key);
    this.statut.set((j?.statut ?? 'none') as JustifStatut);
    this.docType.set(j?.docType ?? '');
    this.reference.set(j?.reference ?? '');
    this.docDate.set(j?.docDate ?? '');
    this.docAmount.set(j?.docAmount != null ? String(j.docAmount).replace('.', ',') : '');
    this.note.set(j?.note ?? '');
    this.visible.set(true);
  }

  // ── Actions ───────────────────────────────────────────────────────────────
  onVisibleChange(v: boolean): void {
    if (!v) this.close();
  }

  close(): void {
    this.drawer.close();
  }

  reload(): void {
    this.staleError.set(false);
    this.store.reload();
    // After reload, the store data changes, re-open the drawer with the same key
    const key = this.lineKey();
    if (key) this.openForKey(key);
  }

  onAmountChange(value: string): void {
    this.docAmount.set(value);
  }

  setStatus(value: string): void {
    this.statut.set(value as JustifStatut);
  }

  // Handle clicks on dynamic content (the "Payé depuis" button)
  onContentClick(ev: MouseEvent): void {
    const target = ev.target as HTMLElement;
    const link = target?.dataset?.['link'];
    if (link) {
      ev.preventDefault();
      this.openForKey(link);
    }
  }

  save(): void {
    const key = this.lineKey();
    if (!key || !this.canWrite()) return;
    this.saving.set(true);
    this.staleError.set(false);
    this.fieldErrors.set({});

    const j = this.store.jOf(key);
    const version = j?.version ?? 0;
    const v = parseFloat(this.docAmount().replace(/\s/g, '').replace(',', '.'));

    // « Non vérifié » = always delete the justification row.
    const isEmpty = this.statut() === 'none';

    // If statut 'none' and no existing justification, just close the drawer.
    if (isEmpty && j == null) {
      this.saving.set(false);
      this.close();
      return;
    }

    if (isEmpty) {
      // Delete: send statut none with empty body, the backend deletes
      this.api.putJustification(key, {
        statut: 'none', docType: null, reference: null, docDate: null,
        docAmount: null, note: null, version,
      }).subscribe({
        next: () => {
          this.store.setJustif(key, null);
          this.msgs.add({ severity: 'success', summary: 'Justificatif enregistré.' });
          this.saving.set(false);
          this.close();
        },
        error: (err) => this.onError(err),
      });
    } else {
      const body: JustifBody = {
        statut: this.statut(),
        docType: this.docType() || null,
        reference: this.reference().trim() || null,
        docDate: this.docDate() || null,
        docAmount: isNaN(v) ? null : v,
        note: this.note().trim() || null,
        version,
      };
      this.api.putJustification(key, body).subscribe({
        next: (result) => {
          this.store.setJustif(key, result);
          this.msgs.add({ severity: 'success', summary: 'Justificatif enregistré.' });
          this.saving.set(false);
          this.close();
        },
        error: (err) => this.onError(err),
      });
    }
  }

  private onError(err: any): void {
    this.saving.set(false);
    if (err?.status === 400 && err?.error?.code === 'VALIDATION') {
      this.fieldErrors.set(err.error.fields ?? {});
    } else if (err?.status === 409) {
      this.staleError.set(true);
    } else {
      this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Enregistrement impossible.' });
    }
  }

  private escape(s: string): string {
    return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  }
}

type JustifStatut = 'none' | 'justifie' | 'partiel' | 'non-justifie' | 'conteste';
