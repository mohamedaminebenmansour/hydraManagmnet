import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, ActivatedRoute } from '@angular/router';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { MultiSelectModule } from 'primeng/multiselect';
import { ToggleSwitchModule } from 'primeng/toggleswitch';
import { MessageService } from 'primeng/api';
import { ProcessService } from '@app/core/services/process.service';
import { ProjectService } from '@app/core/services/project.service';
import { Project } from '@app/core/models/project.model';
import {
  TemplateDetail, TemplateStep, TestRuleResponse,
  MOVEMENT_NATURES, NATURE_LABELS, PAYMENT_MODES, PAYMENT_MODE_LABELS,
} from '@app/core/models/process.model';
import { ROLE_OPTIONS, roleVisual } from '@app/shared/process-visual';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

interface DraftStep {
  id: string;
  stepOrder: number;
  stepKey: string;
  name: string;
  assigneeRole: string;
  requiresAttachment: boolean;
  approvalMode: 'ANY' | 'ALL';
  dueDays: number | null;
}

@Component({
    selector: 'app-process-builder',
    imports: [LoadingComponent, PageComponent, ButtonComponent, FormsModule, InputTextModule, SelectModule, MultiSelectModule, ToggleSwitchModule,
    ],
    styleUrl: './process-builder.component.scss',
    templateUrl: './process-builder.component.html'
})
export class ProcessBuilderComponent implements OnInit {
  private processService = inject(ProcessService);
  private projectService = inject(ProjectService);
  private msgs = inject(MessageService);
  router = inject(Router);
  private route = inject(ActivatedRoute);

  // Wizard state
  screen = signal<1 | 2 | 3 | 4>(1);
  saving = signal(false);
  templateId = signal('');
  isEdit = computed(() => !!this.templateId());

  // Template fields
  name = signal('');
  active = signal(false);
  priority = signal(100);
  conditions = signal<Record<string, any>>({});
  chipErrors = signal<Record<string, string>>({});

  // Steps
  steps = signal<DraftStep[]>([]);
  running = signal(0);

  // Aperçu
  sentence = signal('');
  testResult = signal<TestRuleResponse | null>(null);
  testing = signal(false);
  testAmount = signal<number | null>(null);
  testNature = signal<string | null>(null);
  testMode = signal<string | null>(null);
  testProject = signal<string | null>(null);

  // Reference data
  projects = signal<Project[]>([]);
  roleOptions = ROLE_OPTIONS;
  natureOptions = MOVEMENT_NATURES.map(c => ({ code: c, label: NATURE_LABELS[c] ?? c }));
  modeOptions = PAYMENT_MODES.map(c => ({ code: c, label: PAYMENT_MODE_LABELS[c] ?? c }));
  approvalModeOptions = [
    { code: 'ANY', label: 'Un seul suffit' },
    { code: 'ALL', label: 'Tous' },
  ];

  roleV = roleVisual;

  ngOnInit(): void {
    this.projectService.list().subscribe(p => this.projects.set(p ?? []));
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.templateId.set(id);
      this.loadTemplate(id);
    }
  }

  goto(n: 1 | 2 | 3 | 4): void {
    this.screen.set(n);
  }

  // ── Conditions (chips) ────────────────────────────────────────
  chipActive(key: string): boolean {
    return this.conditions()[key] !== undefined;
  }

  toggleChip(key: string, on: boolean): void {
    if (on) {
      const def = (key === 'amount_min' || key === 'amount_max') ? null : [];
      this.conditions.update(c => ({ ...c, [key]: def }));
    } else {
      this.conditions.update(c => {
        const copy = { ...c };
        delete copy[key];
        return copy;
      });
      this.clearChipError(key);
    }
  }

  setCondition(key: string, value: any): void {
    this.conditions.update(c => ({ ...c, [key]: value }));
    this.clearChipError(key);
  }

  /** Error under an active amount chip when the value is empty, zero or negative. */
  amountError(key: 'amount_min' | 'amount_max'): string | null {
    if (!this.chipActive(key)) return null;
    const v = this.conditions()[key];
    return v == null || v <= 0 ? 'Entrez un montant supérieur à 0' : null;
  }

  hasConditions(): boolean {
    return Object.keys(this.conditions()).length > 0;
  }

  private clearChipError(key: string): void {
    this.chipErrors.update(m => {
      const copy = { ...m };
      delete copy[key];
      return copy;
    });
  }

  /** Map a backend condition error CODE to the chip it concerns. */
  private chipForError(code: string | undefined): string {
    switch (code) {
      case 'INVALID_AMOUNT_MIN':
      case 'INVALID_AMOUNT_RANGE': return 'amount_min';
      case 'INVALID_AMOUNT_MAX': return 'amount_max';
      case 'INVALID_NATURES': return 'natures';
      case 'INVALID_PAYMENT_MODES': return 'payment_modes';
      case 'INVALID_PROJECT_IDS': return 'project_ids';
      default: return '';
    }
  }

  toAmount(v: any): number | null {
    if (v === null || v === undefined || v === '') return null;
    const n = typeof v === 'number' ? v : Number(String(v).replace(',', '.'));
    return isNaN(n) ? null : n;
  }

  asInt(ev: Event): number | null {
    const v = (ev.target as HTMLInputElement).value;
    if (v === null || v === undefined || v === '') return null;
    const n = parseInt(v, 10);
    return isNaN(n) ? null : n;
  }

  // ── Screen 1 — Quoi ───────────────────────────────────────────
  continueFromQuoi(): void {
    const name = this.name().trim();
    if (!name) return;
    this.saving.set(true);
    if (this.templateId()) {
      this.processService.updateTemplate(this.templateId(), { name }).subscribe(r => {
        this.saving.set(false);
        if (r.ok) this.goto(2);
        else this.msgs.add({ severity: 'error', summary: 'Erreur', detail: r.error });
      });
    } else {
      const slug = name.toUpperCase().replace(/[^A-Z0-9]+/g, '_').replace(/^_+|_+$/g, '') || 'REGLE';
      const key = `${slug}_${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
      this.processService.createTemplate({
        key, name, subjectType: 'CASH_PAYMENT', conditions: {}, priority: this.priority(),
      }).subscribe(r => {
        this.saving.set(false);
        if (r.ok && r.detail) {
          this.templateId.set(r.detail.id);
          this.goto(2);
        } else {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: r.error });
        }
      });
    }
  }

  // ── Screen 2 — Quand ──────────────────────────────────────────
  continueFromQuand(): void {
    if (!this.templateId()) { this.goto(1); return; }
    if (this.amountError('amount_min') || this.amountError('amount_max')) return;
    this.saving.set(true);
    this.chipErrors.set({});
    this.processService.updateTemplate(this.templateId(), { conditions: this.conditions() }).subscribe(r => {
      this.saving.set(false);
      if (r.ok) {
        this.goto(3);
      } else {
        const field = this.chipForError(r.code);
        if (field) this.chipErrors.update(m => ({ ...m, [field]: r.error! }));
        this.msgs.add({ severity: 'error', summary: 'Condition invalide', detail: r.error });
      }
    });
  }

  // ── Screen 3 — Qui ────────────────────────────────────────────
  addStep(): void {
    if (!this.templateId()) { this.goto(1); return; }
    const n = this.steps().length + 1;
    this.saving.set(true);
    this.processService.addStep(this.templateId(), {
      stepOrder: n, stepKey: `STEP_${n}`, name: `Étape ${n}`,
      assigneeRole: 'FINANCE', requiresAttachment: false, approvalMode: 'ANY', dueDays: null,
    }).subscribe(r => {
      this.saving.set(false);
      if (r.ok && r.detail) this.syncSteps(r.detail);
      else if (!r.ok) this.msgs.add({ severity: 'error', summary: 'Erreur', detail: r.error });
    });
  }

  removeStep(index: number): void {
    const step = this.steps()[index];
    if (!step?.id) return;
    this.saving.set(true);
    this.processService.deleteStep(this.templateId(), step.id).subscribe(ok => {
      this.saving.set(false);
      if (ok) this.reloadTemplate();
    });
  }

  updateStepField(index: number, field: 'assigneeRole' | 'approvalMode' | 'dueDays', value: any): void {
    const step = this.steps()[index];
    if (!step?.id) return;
    this.saving.set(true);
    const body: any = { requiresAttachment: step.requiresAttachment };
    body[field] = value;
    this.processService.updateStep(this.templateId(), step.id, body).subscribe(r => {
      this.saving.set(false);
      if (r.ok && r.detail) this.syncSteps(r.detail);
      else if (!r.ok) this.msgs.add({ severity: 'error', summary: 'Erreur', detail: r.error });
    });
  }

  moveStep(index: number, dir: -1 | 1): void {
    const target = index + dir;
    const list = this.steps();
    if (target < 0 || target >= list.length) return;
    // Swap locally + renumber.
    this.steps.update(arr => {
      const copy = [...arr];
      [copy[index], copy[target]] = [copy[target], copy[index]];
      return copy.map((s, i) => ({ ...s, stepOrder: i + 1 }));
    });
    this.persistOrder();
  }

  private persistOrder(): void {
    const id = this.templateId();
    if (!id) return;
    // Single call — the backend does the swap in one transaction (temp offset
    // then final order), so one request is enough.
    const items = this.steps().map((s, i) => ({ stepId: s.id, stepOrder: i + 1 }));
    this.saving.set(true);
    this.processService.reorderSteps(id, items).subscribe(ok => {
      this.saving.set(false);
      if (!ok) this.reloadTemplate();
    });
  }

  /** One-line verdict for the test box: green if this rule wins, orange if
   *  another wins, grey if this rule doesn't match. Uses chosenTemplateName. */
  testVerdict(): { msg: string; cls: string } | null {
    const tr = this.testResult();
    if (!tr) return null;
    if (!tr.testedMatched) return { msg: 'Cette règle ne correspond pas à ce paiement', cls: 'verdict-grey' };
    if (tr.chosenTemplateId && tr.chosenTemplateId === this.templateId()) {
      return { msg: 'Cette règle s’appliquerait à ce paiement', cls: 'verdict-green' };
    }
    return { msg: `Une autre règle s'appliquerait : ${tr.chosenTemplateName ?? '—'}`, cls: 'verdict-orange' };
  }

  // ── Screen 4 — Aperçu ─────────────────────────────────────────
  loadSentence(): void {
    if (!this.templateId()) return;
    this.processService.getTemplateSentence(this.templateId()).subscribe(s => this.sentence.set(s));
  }

  runTest(): void {
    if (!this.templateId() || this.testAmount() == null || !this.testProject()) return;
    this.testing.set(true);
    this.processService.testRule(this.templateId(), {
      projectId: this.testProject(),
      amount: this.testAmount()!,
      nature: this.testNature(),
      paymentMode: this.testMode(),
    }).subscribe(r => {
      this.testing.set(false);
      this.testResult.set(r);
    });
  }

  saveAndFinish(): void {
    if (!this.templateId()) { this.goto(1); return; }
    this.saving.set(true);
    this.processService.updateTemplate(this.templateId(), {
      name: this.name(), active: this.active(), priority: this.priority(), conditions: this.conditions(),
    }).subscribe(r => {
      this.saving.set(false);
      if (r.ok) {
        this.msgs.add({ severity: 'success', summary: 'Règle enregistrée', detail: this.active() ? 'Règle active' : 'Règle en brouillon' });
        this.router.navigate(['/processus']);
      } else {
        this.msgs.add({ severity: 'error', summary: 'Erreur', detail: r.error });
      }
    });
  }

  // ── Load / sync ───────────────────────────────────────────────
  private loadTemplate(id: string): void {
    this.saving.set(true);
    this.processService.getTemplate(id).subscribe(tpl => {
      this.saving.set(false);
      if (tpl) this.fillFromTemplate(tpl);
    });
  }

  private reloadTemplate(): void {
    if (!this.templateId()) return;
    this.processService.getTemplate(this.templateId()).subscribe(tpl => {
      if (tpl) this.fillFromTemplate(tpl);
    });
  }

  private fillFromTemplate(tpl: TemplateDetail): void {
    this.name.set(tpl.name);
    this.active.set(tpl.active);
    if (tpl.priority != null) this.priority.set(tpl.priority);
    this.conditions.set(tpl.conditions ?? {});
    this.syncSteps(tpl);
  }

  private syncSteps(detail: TemplateDetail): void {
    this.running.set(detail.running ?? 0);
    const list: DraftStep[] = (detail.steps || []).map((s: TemplateStep) => ({
      id: s.id,
      stepOrder: s.stepOrder,
      stepKey: s.stepKey,
      name: s.name,
      assigneeRole: s.assigneeRole,
      requiresAttachment: s.requiresAttachment,
      approvalMode: (s.approvalMode === 'ALL' ? 'ALL' : 'ANY'),
      dueDays: s.dueDays ?? null,
    }));
    this.steps.set(list);
  }
}
