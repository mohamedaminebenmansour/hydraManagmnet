import { Component, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';
import { CompanyService, Groupement, GroupementMember } from '@app/core/services/company.service';
import { ProjectService } from '@app/core/services/project.service';
import { CompanyProfile } from '@app/core/services/company.service';
import { ButtonComponent } from '@app/shared/ui/button.component';

interface MemberRow {
  isSelf: boolean;
  raisonSociale: string;
  matriculeFiscal: string;
  pays: string;
  role: string;
  partPct: string; // string for input binding, parsed to number on save
  prestations: string;
  fieldErrors: { raisonSociale?: string; matriculeFiscal?: string; role?: string; partPct?: string };
}

interface ProjectOption { id: string; name: string; }

@Component({
    selector: 'app-groupement-panel',
    imports: [ButtonComponent, FormsModule, InputTextModule, SelectModule, DrawerModule],
    templateUrl: './groupement-panel.component.html',
    styleUrl: './groupement-panel.component.scss'
})
export class GroupementPanelComponent {
  private company = inject(CompanyService);
  private projectService = inject(ProjectService);
  private msgs = inject(MessageService);

  visible = signal(false);
  editing = signal(false);
  editingId = signal<string | null>(null);
  version = signal(0);
  saving = signal(false);
  staleError = signal(false);

  // Form fields (plain properties — ngModel binds to these directly)
  nom = '';
  type: 'CONJOINT' | 'SOLIDAIRE' | '' = '';
  projectId: string | null = null;
  referenceMarche = '';
  notes = '';
  members = signal<MemberRow[]>([]);

  // Server field errors keyed by "nom" / "type" / "membres" / "parts" / "membres[i].x"
  fieldErrors = signal<Record<string, string>>({});

  projects = signal<ProjectOption[]>([]);

  // Profile (for isSelf row)
  private profileData: CompanyProfile | null = null;

  @Input() set profile(p: CompanyProfile | null) {
    this.profileData = p;
    // If the panel is open and the self row exists, refresh its read-only fields
    const rows = this.members();
    if (rows.length > 0 && rows[0].isSelf && p) {
      rows[0].raisonSociale = p.raisonSociale ?? '';
      rows[0].matriculeFiscal = p.matriculeFiscal ?? '';
      this.members.set([...rows]);
    }
  }
  @Output() saved = new EventEmitter<void>();

  constructor() {
    this.projectService.options().subscribe({
      next: opts => this.projects.set((opts ?? []).map(o => ({ id: o.id, name: o.name }))),
      error: () => this.projects.set([])
    });
  }

  openNew(): void {
    this.editing.set(false);
    this.editingId.set(null);
    this.version.set(0);
    this.nom = '';
    this.type = '';
    this.projectId = null;
    this.referenceMarche = '';
    this.notes = '';
    this.fieldErrors.set({});
    this.staleError.set(false);
    // Start with row 1 (self) + one empty partner row
    const selfRow: MemberRow = {
      isSelf: true,
      raisonSociale: this.profileData?.raisonSociale ?? '',
      matriculeFiscal: this.profileData?.matriculeFiscal ?? '',
      pays: 'TN',
      role: 'MANDATAIRE',
      partPct: '',
      prestations: '',
      fieldErrors: {}
    };
    const partnerRow: MemberRow = {
      isSelf: false,
      raisonSociale: '',
      matriculeFiscal: '',
      pays: 'TN',
      role: 'MEMBRE',
      partPct: '',
      prestations: '',
      fieldErrors: {}
    };
    this.members.set([selfRow, partnerRow]);
    this.visible.set(true);
  }

  openEdit(g: Groupement): void {
    this.editing.set(true);
    this.editingId.set(g.id);
    this.version.set(g.version);
    this.nom = g.nom;
    this.type = g.type as 'CONJOINT' | 'SOLIDAIRE';
    this.projectId = g.projectId ?? null;
    this.referenceMarche = g.referenceMarche ?? '';
    this.notes = g.notes ?? '';
    this.fieldErrors.set({});
    this.staleError.set(false);
    this.members.set(g.membres.map(m => ({
      isSelf: m.isSelf,
      raisonSociale: m.isSelf ? (this.profileData?.raisonSociale ?? m.raisonSociale) : m.raisonSociale,
      matriculeFiscal: m.isSelf ? (this.profileData?.matriculeFiscal ?? m.matriculeFiscal ?? '') : (m.matriculeFiscal ?? ''),
      pays: m.pays ?? 'TN',
      role: m.role,
      partPct: m.partPct != null ? String(m.partPct) : '',
      prestations: m.prestations ?? '',
      fieldErrors: {}
    })));
    this.visible.set(true);
  }

  close(): void {
    this.visible.set(false);
  }

  reloadFromServer(): void {
    const id = this.editingId();
    if (!id) return;
    this.company.getGroupement(id).subscribe({
      next: g => this.openEdit(g),
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Rechargement impossible.' })
    });
  }

  addMember(): void {
    this.members.update(rows => [...rows, {
      isSelf: false, raisonSociale: '', matriculeFiscal: '', pays: 'TN',
      role: 'MEMBRE', partPct: '', prestations: '', fieldErrors: {}
    }]);
  }

  removeMember(idx: number): void {
    this.members.update(rows => rows.filter((_, i) => i !== idx));
  }

  setMandataire(idx: number): void {
    this.members.update(rows => rows.map((r, i) => ({ ...r, role: i === idx ? 'MANDATAIRE' : 'MEMBRE' })));
  }

  clearFieldError(field: string): void {
    if (this.fieldErrors()[field]) {
      const next = { ...this.fieldErrors() };
      delete next[field];
      this.fieldErrors.set(next);
    }
  }

  clearMemberError(idx: number, field: 'raisonSociale' | 'matriculeFiscal' | 'role' | 'partPct'): void {
    const rows = this.members();
    if (rows[idx]?.fieldErrors[field]) {
      rows[idx].fieldErrors[field] = undefined;
      this.members.set([...rows]);
    }
    // Also clear the server-side key
    const key = `membres[${idx}].${field}`;
    if (this.fieldErrors()[key]) {
      const next = { ...this.fieldErrors() };
      delete next[key];
      this.fieldErrors.set(next);
    }
  }

  // ── Live total: computed with integer hundredths (no float sums) ────────

  /** Parse a partPct string into hundredths (integer). Returns null if invalid. */
  private parseHundredths(s: string): number | null {
    if (!s || !s.trim()) return null;
    const t = s.trim().replace(',', '.');
    if (!/^\d+(\.\d{1,2})?$/.test(t)) return null;
    const n = Math.round(Number(t) * 100);
    return n > 0 ? n : null;
  }

  /** Sum of all member parts in hundredths. */
  totalHundredths = computed(() => {
    let sum = 0;
    for (const m of this.members()) {
      const h = this.parseHundredths(m.partPct);
      if (h == null) continue;
      sum += h;
    }
    return sum;
  });

  /**
   * Format an integer number of hundredths as a French decimal string.
   *   9000  -> "90"
   *   9010  -> "90,1"
   *   9005  -> "90,05"
   * Uses only integer arithmetic (Math.floor + modulo), never float division,
   * so 90.1 % never shows "9.900000000000006 %".
   */
  formatHundredths(h: number): string {
    const intPart = Math.floor(h / 100);
    const cents = h % 100;
    if (cents === 0) return String(intPart);
    if (cents % 10 === 0) return `${intPart},${cents / 10}`;
    return `${intPart},${cents.toString().padStart(2, '0')}`;
  }

  totalPct = computed(() => {
    const h = this.totalHundredths();
    return this.formatHundredths(h);
  });

  totalState = computed<'ok' | 'under' | 'over' | 'empty'>(() => {
    const h = this.totalHundredths();
    if (h === 0) return 'empty';
    if (h === 10000) return 'ok';
    return h < 10000 ? 'under' : 'over';
  });

  // ── Save validation ─────────────────────────────────────────────────────

  /** The first thing that is missing, in the order of the page. */
  saveWhy(): string {
    if (!this.nom.trim()) return 'Écrivez le nom.';
    if (this.type !== 'CONJOINT' && this.type !== 'SOLIDAIRE') return 'Choisissez conjoint ou solidaire.';
    const rows = this.members();
    if (rows.length < 2) return 'Il faut au moins deux sociétés.';
    if (rows.some(m => !m.isSelf && !m.raisonSociale.trim())) return 'Écrivez le nom de chaque société.';
    if (rows.some(m => this.parseHundredths(m.partPct) == null)) return 'Écrivez la part de chaque société.';
    return rows.filter(m => m.role === 'MANDATAIRE').length !== 1 ? 'Choisissez un seul mandataire.' : this.totalHundredths() !== 10000 ? 'Les parts doivent faire 100 %.' : '';
  }

  canSave(): boolean {
    if (!this.nom.trim()) return false;
    if (this.type !== 'CONJOINT' && this.type !== 'SOLIDAIRE') return false;
    const rows = this.members();
    if (rows.length < 2) return false;
    let mandataire = 0;
    for (const m of rows) {
      if (!m.isSelf && !m.raisonSociale.trim()) return false;
      if (m.role === 'MANDATAIRE') mandataire++;
      const h = this.parseHundredths(m.partPct);
      if (h == null) return false;
    }
    if (mandataire !== 1) return false;
    return this.totalHundredths() === 10000;
  }

  save(): void {
    if (!this.canSave()) return;
    this.saving.set(true);
    this.fieldErrors.set({});
    this.staleError.set(false);

    const body = {
      nom: this.nom.trim(),
      type: this.type,
      projectId: this.projectId ?? null,
      referenceMarche: this.referenceMarche || null,
      notes: this.notes || null,
      version: this.version(),
      membres: this.members().map(m => ({
        isSelf: m.isSelf,
        raisonSociale: m.raisonSociale || null,
        matriculeFiscal: m.matriculeFiscal || null,
        pays: m.pays,
        role: m.role,
        partPct: Number(m.partPct.replace(',', '.')),
        prestations: m.prestations || null
      }))
    };

    const id = this.editingId();
    const op = id ? this.company.updateGroupement(id, body) : this.company.createGroupement(body);
    op.subscribe({
      next: () => {
        this.saving.set(false);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Groupement enregistré' });
        this.saved.emit();
      },
      error: (err) => {
        this.saving.set(false);
        if (err?.status === 400 && err?.error?.code === 'VALIDATION') {
          this.applyServerFieldErrors(err.error.fields ?? {});
        } else if (err?.status === 409) {
          this.staleError.set(true);
        } else {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Enregistrement impossible.' });
        }
      }
    });
  }

  /** Map server field errors like "membres[1].raisonSociale" to the matching input. */
  private applyServerFieldErrors(fields: Record<string, string>): void {
    const next: Record<string, string> = {};
    const rows = this.members();
    for (const k of Object.keys(fields)) {
      next[k] = fields[k];
      const m = /^membres\[(\d+)\]\.(raisonSociale|matriculeFiscal|role|partPct)$/.exec(k);
      if (m) {
        const idx = Number(m[1]);
        const field = m[2] as 'raisonSociale' | 'matriculeFiscal' | 'role' | 'partPct';
        if (rows[idx]) {
          rows[idx].fieldErrors[field] = fields[k];
        }
      }
    }
    this.fieldErrors.set(next);
    this.members.set([...rows]);
    // Switch to the tab/section of the first error (the panel is one section, so just scroll up)
    this.msgs.add({ severity: 'error', summary: 'Erreur de validation', detail: 'Vérifiez les champs en rouge.' });
  }
}
