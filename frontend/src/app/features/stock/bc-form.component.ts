import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink, ActivatedRoute } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { InputNumberModule } from 'primeng/inputnumber';
import { SelectModule } from 'primeng/select';
import { TextareaModule } from 'primeng/textarea';
import { DatePickerModule } from 'primeng/datepicker';
import { MessageService } from 'primeng/api';
import { PurchaseService } from '@app/core/services/purchase.service';
import { StockService } from '@app/core/services/stock.service';
import { ProjectService } from '@app/core/services/project.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { StockItem } from '@app/core/models/stock.model';

/** The day the person chose. toISOString() would give the day before: midnight in Tunis is 23:00 UTC. */
function localDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

@Component({
    selector: 'app-bc-form',
    imports: [FormsModule, RouterLink, ButtonModule, InputTextModule, InputNumberModule, SelectModule, TextareaModule, DatePickerModule],
    template: `
    <section class="bc-form">
      <header class="head">
        <h1>Nouveau bon de commande</h1>
        <a class="back" [routerLink]="'/stock/commandes'"><i class="pi pi-arrow-left" aria-hidden="true"></i> Retour</a>
      </header>
      <div class="card">
        <div class="grid">
          <div class="field">
            <label for="bc-site">Chantier <span class="req">*</span></label>
            <p-select inputId="bc-site" [options]="projects()" [(ngModel)]="projectId" placeholder="Choisir le chantier"
                      optionLabel="name" optionValue="id" filter="true" styleClass="w-100" />
          </div>
          <div class="field">
            <label for="bc-ref">Référence</label>
            <input pInputText id="bc-ref" [(ngModel)]="reference" placeholder="BC-2026-001" />
          </div>
          <div class="field">
            <label for="bc-date">Date de commande</label>
            <p-datepicker inputId="bc-date" [(ngModel)]="orderedAt" dateFormat="dd/mm/yy" [showIcon]="true" styleClass="w-100" />
          </div>
          <div class="field">
            <label for="bc-due">Livraison prévue</label>
            <p-datepicker inputId="bc-due" [(ngModel)]="expectedAt" dateFormat="dd/mm/yy" [showIcon]="true" styleClass="w-100" />
          </div>
          <div class="field field-wide">
            <label for="bc-notes">Notes</label>
            <textarea pTextarea id="bc-notes" [(ngModel)]="notes" rows="2"></textarea>
          </div>
        </div>

        <div class="lines-section">
          <h2>Lignes</h2>
          @for (line of lines(); track $index; let i = $index) {
            <!-- On a phone each line is a small card: article on its own row, then quantity, unit and the remove button. -->
            <div class="line-row">
              <p-select [options]="itemOptions()" [(ngModel)]="line.itemId" placeholder="Article" [ariaLabel]="'Article, ligne ' + (i + 1)"
                        optionLabel="label" optionValue="id" filter="true" styleClass="line-item" />
              <p-inputNumber [(ngModel)]="line.qty" mode="decimal" [minFractionDigits]="0" [maxFractionDigits]="3" [ariaLabel]="'Quantité, ligne ' + (i + 1)"
                             [min]="0.001" placeholder="Quantité" styleClass="line-qty" />
              <input pInputText [(ngModel)]="line.uom" placeholder="Unité" class="uom-input" [attr.aria-label]="'Unité, ligne ' + (i + 1)" />
              <button pButton icon="pi pi-times" [text]="true" severity="danger" [attr.aria-label]="'Retirer la ligne ' + (i + 1)" (click)="removeLine(i)"></button>
            </div>
          }
          <button pButton label="Ajouter une ligne" icon="pi pi-plus" [text]="true" (click)="addLine()"></button>
        </div>

        <div class="actions">
          <p-button label="Annuler" [text]="true" routerLink="/stock/commandes" />
          <p-button label="Créer le bon de commande" icon="pi pi-check"
                    [disabled]="!projectId || lines().length === 0" [loading]="saving()"
                    (onClick)="submit()"></p-button>
        </div>
      </div>
    </section>
  `,
    styles: [`.bc-form { max-width: 800px; }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-2); margin-bottom: var(--hy-4); }
    .head h1 { margin: 0; font-size: var(--hy-title); }
    .back { color: var(--hy-ink-2); text-decoration: none; font-weight: 600; display: inline-flex; align-items: center; gap: var(--hy-2); }
    .card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-6); display: flex; flex-direction: column; gap: var(--hy-4); }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); }
    .field.field-wide { grid-column: 1 / -1; }
    .field label { font-weight: 600; }
    .req { color: var(--hy-bad); }
    :host ::ng-deep .w-100 { width: 100%; }
    :host ::ng-deep textarea { width: 100%; resize: vertical; }
    .lines-section { border-top: 1px solid var(--hy-line); padding-top: var(--hy-4); }
    .lines-section h2 { font-size: var(--hy-text-l); margin: 0 0 var(--hy-3); }
    .line-row { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr) 80px auto; gap: var(--hy-2); align-items: center; margin-bottom: var(--hy-2); }
    :host ::ng-deep .line-item, :host ::ng-deep .line-qty, :host ::ng-deep .line-qty input { width: 100%; min-width: 0; }
    .uom-input { width: 100%; min-width: 0; }
    .actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); border-top: 1px solid var(--hy-line); padding-top: var(--hy-4); }
    @media (max-width: 640px) {
      .card { padding: var(--hy-4); }
      .grid { grid-template-columns: 1fr; }
      .line-row { grid-template-columns: minmax(0, 1fr) 80px auto; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
      :host ::ng-deep .line-item { grid-column: 1 / -1; }
    }
  `]
})
export class BcFormComponent implements OnInit {
  private purchase = inject(PurchaseService);
  private stock = inject(StockService);
  private projectService = inject(ProjectService);
  private auth = inject(AuthService);
  private router = inject(Router);
  private msgs = inject(MessageService);

  canMove = computed(() => this.auth.can(PERM.PURCHASE_WRITE) || !!this.auth.me()?.isOwner);
  saving = signal(false);

  projectId: string | null = null;
  reference = '';
  orderedAt: Date = new Date();
  expectedAt: Date | null = null;
  notes = '';

  lines = signal<{ itemId: string | null; qty: number | null; uom: string }[]>([{ itemId: null, qty: null, uom: 'sac' }]);

  projects = signal<{ id: string; name: string }[]>([]);
  itemOptions = computed(() => this.stock.items().filter(i => i.active).map(i => ({ id: i.id, label: `${i.name}${i.code ? ' (' + i.code + ')' : ''}` })));

  ngOnInit(): void {
    this.stock.loadItems().subscribe();
    this.projectService.carriers().subscribe(opts => this.projects.set((opts ?? []).map(o => ({ id: o.id, name: o.name }))));
  }

  addLine(): void { this.lines.update(l => [...l, { itemId: null, qty: null, uom: 'sac' }]); }
  removeLine(idx: number): void { this.lines.update(l => l.filter((_, i) => i !== idx)); }

  submit(): void {
    if (!this.projectId || this.lines().length === 0) return;
    this.saving.set(true);
    this.purchase.createBc({
      projectId: this.projectId,
      reference: this.reference.trim() || null,
      orderedAt: localDay(this.orderedAt),
      expectedAt: this.expectedAt ? localDay(this.expectedAt) : null,
      notes: this.notes.trim() || null,
      lines: this.lines().filter(l => l.itemId && l.qty && l.qty > 0).map(l => ({
        itemId: l.itemId,
        qtyOrdered: l.qty,
        uom: l.uom || 'sac',
      })),
    }).subscribe(bc => {
      this.saving.set(false);
      if (bc) {
        this.msgs.add({ severity: 'success', summary: 'BC créé', detail: bc.reference || bc.id });
        this.router.navigate(['/stock/commandes', bc.id]);
      }
    });
  }
}
