import { Component, Input, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ControleStore } from './controle.store';
import { ControleDrawerService } from './controle-drawer.service';
import { CtlLine } from '@app/core/services/controle.service';
import {
  STATUS, STATUS_LABEL, FLAGS, money, pct, dfmt, csvAmount, downloadCsv,
} from './controle-format';

interface FilterState {
  q: string;
  sens: string;
  mode: string;
  poste: string;
  statut: string;
  flag: string;
  acct: string;
  proj: string;
  party: string;
  article: string;
  piece: string;
  shown: number;
}

const SENS_LABELS: Record<string, string> = {
  in: 'Entrées seulement',
  out: 'Sorties seulement',
  tr: 'Transferts',
};

/**
 * LinesTableComponent — standalone, reusable. Port of linesTable() from the
 * prototype. A computed() of the store signals + filter signals drives the
 * rows, so a saved justification updates the pill without a redraw call.
 */
@Component({
    selector: 'ctl-lines-table',
    imports: [FormsModule],
    templateUrl: './lines-table.component.html',
    styleUrl: './lines-table.component.scss'
})
export class LinesTableComponent implements OnInit {
  protected store = inject(ControleStore);
  private drawer = inject(ControleDrawerService);

  // Exposed to template
  protected STATUS = STATUS;
  protected STATUS_LABEL = STATUS_LABEL;
  protected FLAGS = FLAGS;
  protected money = money;
  protected pct = pct;
  protected dfmt = dfmt;

  // ── Inputs ──────────────────────────────────────────────────────────────
  preset = input.required<(l: CtlLine) => boolean>();
  @Input() title = '';
  @Input() hideAcct = false;
  @Input() hideProj = false;
  @Input() sort?: (a: CtlLine, b: CtlLine) => number;
  /** Optional: lines to highlight (row colour + chip {@link highlightLabel}, « Alerte » column in the export). */
  @Input() highlight?: (l: CtlLine) => boolean;
  @Input() highlightLabel = '';

  isHighlighted(l: CtlLine): boolean {
    return !!this.highlight && this.highlight(l);
  }

  private _initialFiltersValue: Partial<FilterState> = {};
  @Input()
  set initialFilters(value: Partial<FilterState> | undefined) {
    if (value) this._initialFiltersValue = value;
  }

  // ── Filter signals ──────────────────────────────────────────────────────
  protected filters = signal<FilterState>({
    q: '', sens: '', mode: '', poste: '', statut: '', flag: '',
    acct: '', proj: '', party: '', article: '', piece: '', shown: 150,
  });

  private searchTimer: ReturnType<typeof setTimeout> | null = null;

  ngOnInit(): void {
    // Apply initial filters if any were set before init
    if (Object.keys(this._initialFiltersValue).length > 0) {
      this.filters.update((f: FilterState) => ({ ...f, ...this._initialFiltersValue, shown: 150 }));
    }
  }

  // ── Filter options (unique values from the pool) ─────────────────────────
  private pool = computed(() => {
    const data = this.store.data();
    if (!data) return [] as CtlLine[];
    return data.lines.filter(l => this.preset()(l));
  });

  private uniqValues = (fn: (l: CtlLine) => string | null | undefined): string[] => {
    const set = new Set<string>();
    for (const l of this.pool()) {
      const v = fn(l);
      if (v) set.add(v);
    }
    return [...set].sort((a, b) => a.localeCompare(b, 'fr'));
  };

  acctOptions = computed(() => this.uniqValues(l => l.acct));
  projOptions = computed(() => this.uniqValues(l => l.proj));
  modeOptions = computed(() => this.uniqValues(l => l.mode));
  posteOptions = computed(() => this.uniqValues(l => l.poste));
  partyOptions = computed(() => this.uniqValues(l => l.party));
  articleOptions = computed(() => this.uniqValues(l => l.article));
  pieceOptions = computed(() => this.uniqValues(l => l.piece));
  flagKeys = computed(() => Object.keys(FLAGS).filter(k => k !== 'non-retrouve'));

  // ── Filtered + sorted rows ───────────────────────────────────────────────
  private filteredRows = computed(() => {
    const st = this.filters();
    const pool = this.pool();
    return pool.filter(l => {
      if (st.sens === 'in' && !(this.store.inAmt(l) > 0)) return false;
      if (st.sens === 'out' && !(this.store.outAmt(l) > 0)) return false;
      if (st.sens === 'tr' && !this.store.isTransfer(l)) return false;
      if (st.acct && l.acct !== st.acct) return false;
      if (st.proj && l.proj !== st.proj) return false;
      if (st.mode && l.mode !== st.mode) return false;
      if (st.poste && l.poste !== st.poste) return false;
      if (st.party && l.party !== st.party) return false;
      if (st.article && l.article !== st.article) return false;
      if (st.piece && l.piece !== st.piece) return false;
      if (st.statut && this.store.jStatus(l.id) !== st.statut) return false;
      if (st.flag === 'any' && !l.flags.length) return false;
      if (st.flag && st.flag !== 'any' && !l.flags.includes(st.flag)) return false;
      if (st.q) {
        const j = this.store.jOf(l.id);
        const hay = (
          l.desig + ' ' + l.cat + ' ' + l.party + ' ' + l.poste + ' ' + l.article + ' ' +
          l.bon + ' ' + l.fct + ' ' + l.sheet + ' ' + l.row + ' ' +
          money(l.e) + ' ' + money(l.d) + ' ' +
          (j ? (j.reference ?? '') + ' ' + (j.note ?? '') : '')
        ).toLowerCase();
        if (!hay.includes(st.q) && !hay.replace(/\s/g, '').includes(st.q.replace(/\s/g, ''))) return false;
      }
      return true;
    }).sort(this.sort || ((a, b) =>
      (b.date ?? '').localeCompare(a.date ?? '') || a.row - b.row));
  });

  visibleRows = computed(() => this.filteredRows().slice(0, this.filters().shown));

  summary = computed(() => {
    const rows = this.filteredRows();
    let e = 0, d = 0, dj = 0;
    for (const l of rows) {
      e += this.store.inAmt(l);
      d += this.store.outAmt(l);
      if (this.store.jStatus(l.id) === 'justifie') dj += this.store.outAmt(l);
    }
    return { e, d, dj, n: rows.length };
  });

  // ── Filter change handlers ───────────────────────────────────────────────
  onSearch(value: string): void {
    if (this.searchTimer) clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => {
      this.filters.update(f => ({ ...f, q: value.trim().toLowerCase(), shown: 150 }));
    }, 180);
  }

  onFilter(key: keyof FilterState, value: string): void {
    this.filters.update(f => ({ ...f, [key]: value, shown: 150 }));
  }

  showMore(): void {
    this.filters.update((f: FilterState) => ({ ...f, shown: f.shown + 300 }));
  }

  // ── Row click ────────────────────────────────────────────────────────────
  openLine(id: string): void {
    this.drawer.open(id);
  }

  onRowKey(ev: KeyboardEvent, id: string): void {
    if (ev.key === 'Enter') this.openLine(id);
  }

  // ── Helpers ──────────────────────────────────────────────────────────────
  acctName(id: string): string {
    return this.store.acctById().get(id)?.name ?? 'Sans compte';
  }

  // ── Export CSV for French Excel (Phase 3 replaces it with a real .xlsx) ───
  exportCsv(): void {
    const head = [
      'Date', 'Compte', 'Projet', 'Désignation', 'Catégorie', 'Sous-traitant',
      'Article', 'Pièce', 'Paiement', 'Entrée', 'Sortie', 'Bon', 'Facture (Excel)', 'Feuille',
      'Ligne Excel', 'Alertes', 'Justificatif', 'Type de document', 'Référence',
      'Date document', 'Montant document', 'Note',
    ];
    const rows = this.filteredRows().map(l => {
      const j = this.store.jOf(l.id);
      return [
        dfmt(l.date), this.acctName(l.acct), l.proj, l.desig, l.poste, l.party,
        l.article, l.piece, l.mode, csvAmount(l.e), csvAmount(l.d), l.bon, l.fct, l.sheet, l.row,
        [...l.flags.map(f => FLAGS[f]?.[0] || f), ...(this.isHighlighted(l) ? [this.highlightLabel] : [])].join(', '),
        STATUS_LABEL[j?.statut ?? 'none'],
        j?.docType ?? '', j?.reference ?? '',
        j?.docDate ? dfmt(j.docDate) : '',
        csvAmount(j?.docAmount), j?.note ?? '',
      ];
    });
    downloadCsv(this.title || 'lignes', head, rows);
  }
}
