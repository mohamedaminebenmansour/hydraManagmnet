import { Component, computed, inject, output, signal, viewChildren } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { MultiSelectModule } from 'primeng/multiselect';
import { ToggleSwitchModule } from 'primeng/toggleswitch'; // PHASE-OUVRAGE-UI
import { TextareaModule } from 'primeng/textarea';
import { DialogModule } from 'primeng/dialog';
import { MessageService } from 'primeng/api';
import { finalize } from 'rxjs';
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
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import {
  typeVisual, CHANTIER_TYPE_VISUAL
} from '@app/shared/chantier-visual';
import { ButtonComponent } from '@app/shared/ui/button.component';

const STATUS_OPTS = [
  { label: 'Actif', value: 'ACTIF' },
  { label: 'Clôturé', value: 'CLOTURE' }
];

type Field = 'name' | 'start' | 'end' | 'code' | 'amount';
/** T305: the refusals of the server, the field each one speaks of, and the step where this field is. */
const REFUSED: Record<string, Field> = { SITE_JUST_CREATED: 'name', SITE_END_BEFORE_START: 'end', SITE_CODE_TAKEN: 'code', SITE_AMOUNT_NEGATIVE: 'amount' };
const STEP_OF: Record<Field, number> = { name: 1, start: 3, end: 3, code: 4, amount: 4 };

/** T73: creation of a chantier in four steps, and change of one. It stays on the page that opened it: `form().openCreate()`, `form().openEdit(p)`. */
@Component({
    selector: 'app-site-form',
    imports: [ButtonComponent, FormsModule,
        InputTextModule,
        SelectModule,
        MultiSelectModule,
        MoneyInputComponent,
        NumberInputComponent,
        TextareaModule,
        DateInputComponent,
        FieldComponent,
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
  /** ISO (« 2026-12-20 ») or ''. */
  formStartDate = '';
  formEndDate = '';
  formContractValue: number | null = null;
  formMembers: string[] = [];
  formDescription = '';
  formStatus = 'ACTIF';
  private editTarget: Project | null = null;
  readonly busy = signal(false);
  /** T333: the sizes of the ouvrages, and the amount: while one cannot be read, nothing is left and nothing is sent. */
  private readonly boxes = viewChildren(NumberInputComponent);
  private amountUnread = false;
  /** One sentence beside each field that is wrong. */
  readonly errors = signal<Partial<Record<Field, string>>>({});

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

  forget(field: Field): void { this.errors.update(e => ({ ...e, [field]: undefined })); }

  /** A text that is not a date is never dropped in silence. */
  unread(field: 'start' | 'end', wrong: boolean): void {
    this.errors.update(e => ({ ...e, [field]: wrong ? 'Cette date n\'existe pas. Écrivez jj/mm/aaaa.' : undefined }));
    if (!wrong) { this.datesChanged(); }
  }

  unreadAmount(wrong: boolean): void {
    this.amountUnread = wrong;
    this.errors.update(e => ({ ...e, amount: wrong ? 'Ce montant ne se lit pas. Exemple : 350 000,500' : undefined }));
  }

  datesChanged(): void {
    const backwards = !!this.formStartDate && !!this.formEndDate && this.formEndDate < this.formStartDate;
    this.errors.update(e => ({ ...e, end: backwards ? 'La date de fin est avant la date de début.' : e.end?.startsWith('La date') ? undefined : e.end }));
  }

  /** The step is left only when what is written on it can be kept. */
  private stepIsWrong(): boolean {
    const e = this.errors();
    return this.step() === 3 && !!(e.start || e.end) || this.amountUnread || this.boxes().some(b => b.wrong());
  }

  wNext(): void { if (this.stepIsWrong()) { return; } if (this.step() < 4) { this.step.set(this.step() + 1); } } // PHASE-OUVRAGE-UI: 4 steps

  wBack(): void { if (this.stepIsWrong()) { return; } if (this.step() > 1) { this.step.set(this.step() - 1); } }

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
    this.formStartDate = '';
    this.formEndDate = '';
    this.errors.set({}); this.amountUnread = false;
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
    this.formStartDate = p.startDate?.slice(0, 10) ?? '';
    this.formEndDate = p.endDate?.slice(0, 10) ?? '';
    this.errors.set({}); this.amountUnread = false;
    this.datesChanged();
    this.formContractValue = p.contractValue ?? null;
    this.formMembers = [];
    this.formDescription = p.description ?? '';
    this.formStatus = p.status ?? 'ACTIF';
    this.showDialog = true;
  }

  submit(): void {
    if (!this.formName.trim() || this.busy() || this.amountUnread || this.boxes().some(b => b.wrong())) { return; }
    if (this.mode === 'edit') { this.saveEdit(); } else { this.create(); }
  }

  /** Beside its field, on the step where it is; false when the refusal speaks of no field. */
  private besideField(err: { error?: { code?: string; message?: string } }): boolean {
    const field = REFUSED[err.error?.code ?? ''];
    if (!field) { return false; }
    this.errors.update(e => ({ ...e, [field]: err.error?.message }));
    this.step.set(STEP_OF[field]);
    return true;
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
      startDate: this.formStartDate || null,
      endDate: this.formEndDate || null,
      contractValue: this.formContractValue ?? null,
      description: this.formDescription.trim() || null,
      memberUserIds: this.formMembers,
      ouvrages
    };
  }

  create(): void {
    this.busy.set(true);
    this.projectService.create(this.createBody()).pipe(finalize(() => this.busy.set(false))).subscribe({
      next: (project) => {
        this.msgs.add({ severity: 'success',
          summary: 'Chantier créé — dossiers créés automatiquement' });
        this.showDialog = false;
        this.saved.emit(project);
      },
      error: (err) => this.besideField(err) || this.msgs.add({ severity: 'error', summary: 'Erreur',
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
      startDate: this.formStartDate || null,
      endDate: this.formEndDate || null,
      contractValue: this.formContractValue ?? null,
      description: this.formDescription.trim() || null
    };
    this.busy.set(true);
    this.projectService.update(this.editTarget.id, body, this.editTarget.edition).pipe(finalize(() => this.busy.set(false))).subscribe({
      next: project => {
        this.msgs.add({ severity: 'success', summary: 'Chantier modifié' });
        this.showDialog = false; this.saved.emit(project);
      },
      error: (err) => changedByOther(err) || this.besideField(err) || this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Modification impossible' })
    });
  }
}
