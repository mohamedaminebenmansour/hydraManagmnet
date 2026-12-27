import { Component, computed, inject, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { MultiSelectModule } from 'primeng/multiselect';
import { ToggleSwitchModule } from 'primeng/toggleswitch'; // PHASE-OUVRAGE-UI
import { InputNumberModule } from 'primeng/inputnumber';
import { TextareaModule } from 'primeng/textarea';
import { DatePickerModule } from 'primeng/datepicker';
import { DialogModule } from 'primeng/dialog';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { changedByOther } from '@app/core/edition';
import { ProjectService } from '@app/core/services/project.service';
import { UserService } from '@app/core/services/user.service';
import {
  Project, ProjectCreate, ProjectUpdate, ProjectType,
  TUNISIAN_GOVERNORATES
} from '@app/core/models/project.model';
import {
  OuvrageType, OuvrageSpec, OUVRAGE_TYPE_LABELS, OUVRAGE_TYPE_VISUAL,
  ouvrageTypeVisual, ouvrageTypeLabel, ouvrageCharacteristics, Troncon
} from '@app/core/models/ouvrage.model'; // PHASE-OUVRAGE-UI
import { SelectOption } from '@app/core/models/select-option';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import {
  typeVisual, CHANTIER_TYPE_VISUAL
} from '@app/shared/chantier-visual';
import { ButtonComponent } from '@app/shared/ui/button.component';

const STATUS_OPTS = [
  { label: 'Actif', value: 'ACTIF' },
  { label: 'Clôturé', value: 'CLOTURE' }
];

/** T73: creation of a chantier in four steps, and change of one. It stays on the page that opened it: `form().openCreate()`, `form().openEdit(p)`. */
@Component({
    selector: 'app-site-form',
    imports: [ButtonComponent, FormsModule,
        InputTextModule,
        SelectModule,
        MultiSelectModule,
        InputNumberModule,
        TextareaModule,
        DatePickerModule,
        DialogModule,
        ToggleSwitchModule,
        LoadErrorComponent,
    ],
    templateUrl: './site-form.component.html',
    styleUrl: './site-form.component.scss'
})
export class SiteFormComponent {
  /** After the server said yes: the new or the changed chantier. */
  readonly saved = output<Project>();

  private projectService = inject(ProjectService);
  private userService = inject(UserService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  userOptions = signal<SelectOption[]>([]);
  memberOptionsError = signal(false);
  readonly statusOpts = STATUS_OPTS;

  mode: 'create' | 'edit' = 'create';
  showDialog = false;

  // ---- Wizard de création (3 étapes) --------------------------------------
  // Étape 1 : Identité (type + nom + lieu) — le minimum vital.
  // Étape 2 : Calendrier & équipe (optionnel).
  // Étape 3 : Contrat & détails (optionnel).
  readonly WIZARD_STEPS = ['Identité', 'Ouvrages', 'Calendrier', 'Contrat']; // PHASE-OUVRAGE-UI: 4 steps
  step = signal(1);
  typeKeys = Object.keys(CHANTIER_TYPE_VISUAL);
  formName = '';
  formCode = '';
  formClientName = '';
  formLocation = '';
  formGovernorate: string | null = '';
  /** The 24 gouvernorats; an existing value outside the list is kept and shown first. */
  get governorateOptions(): string[] {
    const v = this.formGovernorate?.trim();
    return v && !TUNISIAN_GOVERNORATES.includes(v) ? [v, ...TUNISIAN_GOVERNORATES] : TUNISIAN_GOVERNORATES;
  }
  formProjectType: ProjectType | null = null;
  formStartDate: Date | null = null;
  formEndDate: Date | null = null;
  formContractValue: number | null = null;
  formMembers: string[] = [];
  formDescription = '';
  formStatus = 'ACTIF';
  private editTarget: Project | null = null;

  // ── PHASE-OUVRAGE-UI — wizard "Ouvrages" step draft state ────────────
  /** Draft ouvrages created in the wizard. Persisted as ouvrages after the
   *  chantier is created (POST /api/projects/{id}/ouvrages for each).
   *  Each draft gets a temporary negative id so the template can track it. */
  draftOuvrages = signal<Array<{
    tempId: number;
    type: OuvrageType;
    name: string;
    code: string;
    characteristics: Record<string, any>;
    troncons: Troncon[];
  }>>([]);
  private _nextDraftId = -1;

  /** The 6 ouvrage types the user can add in the wizard (COMMUN is auto). */
  readonly ADDABLE_OUVRAGE_TYPES: OuvrageType[] =
    ['RESERVOIR', 'CONDUITE', 'STATION_POMPAGE', 'FORAGE', 'OUVRAGE_ANNEXE', 'AUTRE'];

  ouvrageTypeLabel = ouvrageTypeLabel;
  ouvrageTypeVisual = ouvrageTypeVisual;
  ouvrageCharacteristics = ouvrageCharacteristics;

  /** Add a draft ouvrage of the given type to the wizard. */
  addDraftOuvrage(type: OuvrageType): void {
    const name = OUVRAGE_TYPE_LABELS[type];
    this.draftOuvrages.update(list => [...list, {
      tempId: this._nextDraftId--,
      type,
      name,
      code: '',
      characteristics: {},
      troncons: type === 'CONDUITE' ? [] : [],
    }]);
  }

  removeDraftOuvrage(tempId: number): void {
    this.draftOuvrages.update(list => list.filter(o => o.tempId !== tempId));
  }

  /** Add an empty tronçon to a CONDUITE draft. */
  addTroncon(tempId: number): void {
    this.draftOuvrages.update(list => list.map(o =>
      o.tempId === tempId ? { ...o, troncons: [...o.troncons, { de_mm: 110, pn_bar: 16, longueur_m: 0 }] } : o));
  }

  removeTroncon(tempId: number, idx: number): void {
    this.draftOuvrages.update(list => list.map(o =>
      o.tempId === tempId ? { ...o, troncons: o.troncons.filter((_, i) => i !== idx) } : o));
  }

  /** Reset the draft ouvrages list (called by openCreate). */
  resetDraftOuvrages(): void {
    this.draftOuvrages.set([]);
    this._nextDraftId = -1;
  }

  /** Whether a draft ouvrage has at least the name filled (for the "skip"
   *  hint). The step can always be skipped — this is purely cosmetic. */
  draftIsValid(o: { name: string }): boolean {
    return !!(o.name && o.name.trim());
  }

  canWrite = computed(() => this.auth.can(PERM.PROJECT_WRITE));
  memberOpts = computed(() => this.userOptions());

  tv = typeVisual;   // template helper : type → icône/couleur

  wNext(): void { if (this.step() < 4) { this.step.set(this.step() + 1); } } // PHASE-OUVRAGE-UI: 4 steps

  wBack(): void { if (this.step() > 1) { this.step.set(this.step() - 1); } }

  setType(t: string): void { this.formProjectType = t as ProjectType; }

  loadMemberOptions(): void {
    if (!this.canWrite()) { return; }
    this.memberOptionsError.set(false);
    this.userService.options().subscribe({
      next: list => this.userOptions.set(
        (list ?? []).map(u => ({ label: u.fullName || u.email, value: u.id }))
      ),
      error: () => { this.userOptions.set([]); this.memberOptionsError.set(true); }
    });
  }

  openCreate(): void {
    if (!this.userOptions().length) { this.loadMemberOptions(); }
    this.mode = 'create';
    this.editTarget = null;
    this.step.set(1);
    this.formName = '';
    this.formCode = '';
    this.formClientName = '';
    this.formLocation = '';
    this.formGovernorate = '';
    this.formProjectType = null;
    this.formStartDate = null;
    this.formEndDate = null;
    this.formContractValue = null;
    this.formMembers = [];
    this.formDescription = '';
    this.formStatus = 'ACTIF';
    this.resetDraftOuvrages(); // PHASE-OUVRAGE-UI
    this.showDialog = true;
  }

  openEdit(p: Project): void {
    this.mode = 'edit';
    this.editTarget = p;
    this.step.set(1);
    this.formName = p.name ?? '';
    this.formCode = p.code ?? '';
    this.formClientName = p.clientName ?? '';
    this.formLocation = p.location ?? '';
    this.formGovernorate = p.governorate ?? '';
    this.formProjectType = p.projectType ?? null;
    this.formStartDate = p.startDate ? this.parseDateOnly(p.startDate) : null;
    this.formEndDate = p.endDate ? this.parseDateOnly(p.endDate) : null;
    this.formContractValue = p.contractValue ?? null;
    this.formMembers = [];
    this.formDescription = p.description ?? '';
    this.formStatus = p.status ?? 'ACTIF';
    this.showDialog = true;
  }

  submit(): void {
    if (!this.formName.trim()) { return; }
    if (this.mode === 'edit') { this.saveEdit(); } else { this.create(); }
  }

  private parseDateOnly(s: string): Date | null {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s);
    if (m) { return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])); }
    const d = new Date(s);
    return isNaN(d.getTime()) ? null : d;
  }

  private createBody(): ProjectCreate {
    // PHASE-OUVRAGE-EXTRACT — send the draft ouvrages in the SAME request
    // as the project. The backend saves project + COMMUN + ouvrages in one
    // @Transactional; if any ouvrage is invalid, nothing is saved and the
    // error message says which ouvrage and which field.
    const ouvrages = this.draftOuvrages().map(d => ({
      type: d.type,
      name: d.name,
      code: d.code || null,
      characteristics: d.type === 'CONDUITE' && d.troncons.length
        ? { ...d.characteristics, troncons: d.troncons }
        : d.characteristics,
    }));
    return {
      name: this.formName.trim(),
      code: this.formCode.trim() || null,
      clientName: this.formClientName.trim() || null,
      location: this.formLocation.trim() || null,
      governorate: (this.formGovernorate ?? '').trim() || null,
      projectType: this.formProjectType,
      startDate: this.formStartDate,
      endDate: this.formEndDate,
      contractValue: this.formContractValue ?? null,
      description: this.formDescription.trim() || null,
      memberUserIds: this.formMembers,
      ouvrages
    };
  }

  create(): void {
    this.projectService.create(this.createBody()).subscribe({
      next: (project) => {
        this.msgs.add({ severity: 'success',
          summary: 'Chantier créé — dossiers créés automatiquement' });
        this.showDialog = false;
        this.saved.emit(project);
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Création impossible' })
    });
  }

  saveEdit(): void {
    if (!this.editTarget) { return; }
    const body: ProjectUpdate = {
      name: this.formName.trim(),
      code: this.formCode.trim() || null,
      status: this.formStatus,
      clientName: this.formClientName.trim() || null,
      location: this.formLocation.trim() || null,
      governorate: (this.formGovernorate ?? '').trim() || null,
      projectType: this.formProjectType,
      startDate: this.formStartDate,
      endDate: this.formEndDate,
      contractValue: this.formContractValue ?? null,
      description: this.formDescription.trim() || null
    };
    this.projectService.update(this.editTarget.id, body, this.editTarget.edition).subscribe({
      next: project => {
        this.msgs.add({ severity: 'success', summary: 'Chantier modifié' });
        this.showDialog = false; this.saved.emit(project);
      },
      error: (err) => changedByOther(err) || this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Modification impossible' })
    });
  }
}
