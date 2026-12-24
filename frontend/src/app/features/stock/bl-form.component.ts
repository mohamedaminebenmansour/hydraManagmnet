import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BonLivraison } from '@app/core/models/stock.model';
import { ProjectService } from '@app/core/services/project.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { StockService } from '@app/core/services/stock.service';
import { num, qty } from '@app/features/field/site-day-words';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LeftLine, ReceptionApi } from './reception.api';

interface Line extends LeftLine { typed: string }

/**
 * « Nouvelle réception ». T127: the quantity still to come is proposed (before: the whole order again, refused at the second delivery) and one press on
 * « Recevoir » puts the articles in the stock; « Garder en brouillon » is for who must count again. `?bcId=` opens it on an order.
 */
@Component({
  selector: 'app-bl-form',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, IconComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Nouvelle réception">
      <div class="form">
        <hydra-field label="Chantier" for="bl-site">
          <select id="bl-site" class="hy-input" (change)="pickSite($any($event.target).value)">
            @if (!site()) { <option value="">Choisir…</option> }
            @for (p of projects(); track p.id) { <option [value]="p.id" [selected]="p.id === site()">{{ p.name }}</option> }
          </select>
        </hydra-field>
        @if (site()) {
          <hydra-field label="Commande" for="bl-bc" [help]="orders().length ? '' : 'Rien à recevoir sur ce chantier.'">
            <select id="bl-bc" class="hy-input" (change)="pickOrder($any($event.target).value)">
              <option value="" [selected]="!order()">Choisir…</option>
              @if (order() && !known()) { <option [value]="order()" selected>Commande déjà reçue</option> }
              @for (o of orders(); track o.id) { <option [value]="o.id" [selected]="o.id === order()">{{ o.label }}</option> }
            </select>
          </hydra-field>
          @if (!order() && photo) {
            <p class="hint"><hydra-icon name="photo" /> <span>Pas de commande ? Envoyez la photo du bon, le bureau fera la réception.</span>
              <hydra-button label="Photo d'une livraison" link="/terrain" [params]="{ nouveau: 'RECEPTION' }" /></p>
          }
        }
        @if (failed()) { <hydra-error text="Impossible de lire cette commande." (retry)="pickOrder(order())" /> }
        @if (lines().length) {
          <section>
            <h2>Ce qui est arrivé</h2>
            @for (l of lines(); track l.lineId; let i = $index) {
              <div class="line" [class.done]="l.left === 0">
                <strong>{{ l.item }}</strong>
                @if (l.left > 0) {
                  <label><input class="hy-input" inputmode="decimal" [attr.aria-label]="'Quantité reçue, ' + l.item" [value]="l.typed" (input)="type(i, $any($event.target).value)" /> {{ l.uom }}</label>
                }
                <small [class.bad]="wrong(l)">{{ l.left === 0 ? 'Déjà tout reçu' : 'Reste à recevoir : ' + qty(l.left) + ' ' + l.uom + (l.left === l.ordered ? '' : ' sur ' + qty(l.ordered)) }}</small>
              </div>
            }
          </section>
          @if (left()) {
            <hydra-field label="Rangé dans" for="bl-place">
              <select id="bl-place" class="hy-input" (change)="place.set($any($event.target).value)">
                @if (!place()) { <option value="">Choisir…</option> }
                @for (l of places(); track l.id) { <option [value]="l.id" [selected]="l.id === place()">{{ l.label }}</option> }
              </select>
            </hydra-field>
            <hydra-field label="N° du bon de livraison" for="bl-ref" [optional]="true"><input #r id="bl-ref" class="hy-input" maxlength="100" placeholder="Comme sur le papier" [value]="reference()" (input)="reference.set(r.value)" /></hydra-field>
            <hydra-field label="Note" for="bl-notes" [optional]="true"><textarea #n id="bl-notes" class="hy-input" rows="2" placeholder="Ex. : deux tubes cassés, laissés au camion" [value]="notes()" (input)="notes.set(n.value)"></textarea></hydra-field>
          }
        }
        @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        @if (left()) {
          <div class="save">
            <hydra-button kind="main" icon="ok" label="Recevoir" [busy]="busy() === 'post'" [disabled]="busy() === 'draft'" (press)="save('post')" />
            <hydra-button label="Garder en brouillon" [busy]="busy() === 'draft'" [disabled]="busy() === 'post'" (press)="save('draft')" />
          </div>
        }
      </div>
    </hydra-page>
  `,
  styles: `
    .form, section { display: grid; gap: var(--hy-4); max-width: 640px; }
    section { gap: var(--hy-2); }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    select { min-width: 0; text-overflow: ellipsis; }
    .line { display: grid; grid-template-columns: minmax(0, 1fr) 150px; gap: var(--hy-1) var(--hy-3); align-items: center; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .line label { display: flex; align-items: center; gap: var(--hy-2); }
    .line input { min-width: 0; text-align: end; font-weight: 700; }
    .line small { grid-column: 1 / -1; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .done { grid-template-columns: 1fr; background: var(--hy-ground); }
    .hint { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); }
    .hint span { flex: 1 1 200px; }
    .line small.bad, .bad { color: var(--hy-bad); font-weight: 600; }
    p.bad { display: flex; gap: var(--hy-2); }
    .save { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 640px) { .save { display: grid; } }
  `,
})
export class BlFormComponent {
  private readonly api = inject(ReceptionApi);
  private readonly purchase = inject(PurchaseService);
  private readonly stock = inject(StockService);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly photo = inject(AuthService).can(PERM.FIELD_CREATE);
  protected readonly qty = qty;

  protected readonly projects = signal<{ id: string; name: string }[]>([]);
  protected readonly orders = signal<{ id: string; label: string }[]>([]);
  protected readonly site = signal('');
  protected readonly order = signal('');
  protected readonly place = signal('');
  protected readonly reference = signal('');
  protected readonly notes = signal('');
  protected readonly lines = signal<Line[]>([]);
  protected readonly failed = signal(false);
  protected readonly problem = signal('');
  protected readonly busy = signal<'' | 'post' | 'draft'>('');
  protected readonly known = computed(() => this.orders().some(o => o.id === this.order()));
  protected readonly left = computed(() => this.lines().some(l => l.left > 0));
  protected readonly places = computed(() => this.stock.locations().filter(l => l.active).map(l => ({
    id: l.id, label: `${l.name}${l.type === 'CENTRAL' ? ' (central)' : l.projectName ? ' · ' + l.projectName : ''}`,
  })));

  constructor() {
    const asked = inject(ActivatedRoute).snapshot.queryParamMap.get('bcId');
    this.stock.loadLocations().pipe(takeUntilDestroyed()).subscribe(() => this.onlyPlace());
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe(list => {
      this.projects.set((list ?? []).map(o => ({ id: o.id, name: o.name })));
      if (!asked && !this.site() && this.projects().length === 1) this.pickSite(this.projects()[0].id);
    });
    if (asked) this.purchase.getBc(asked).pipe(takeUntilDestroyed()).subscribe(bc => {
      if (!bc) return;
      this.pickSite(bc.projectId);
      this.pickOrder(bc.id);
    });
  }

  protected pickSite(id: string): void {
    this.site.set(id);
    this.place.set('');
    this.orders.set([]);
    this.pickOrder('');
    this.onlyPlace();
    if (id) this.api.orders(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: list => {
        if (this.site() !== id) return;
        this.orders.set(list.map(o => ({ id: o.id, label: [o.order || 'Sans numéro', o.supplierName].filter(Boolean).join(' · ') })));
        if (!this.order() && list.length === 1) this.pickOrder(list[0].id);
      },
      error: () => this.problem.set('Impossible de lire les commandes. Choisissez de nouveau le chantier.'),
    });
  }

  protected pickOrder(id: string): void {
    this.order.set(id);
    this.lines.set([]);
    this.failed.set(false);
    this.problem.set('');
    if (id) this.api.left(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: list => { if (this.order() === id) this.lines.set(list.map(l => ({ ...l, typed: l.left > 0 ? qty(l.left) : '' }))); },
      error: () => this.failed.set(this.order() === id),
    });
  }

  /** The chantier has one place: it is chosen, and can still be changed. */
  private onlyPlace(): void {
    const mine = this.stock.locations().filter(l => l.active && l.projectId === this.site());
    if (this.site() && !this.place() && mine.length === 1) this.place.set(mine[0].id);
  }

  protected type(i: number, typed: string): void { this.lines.update(all => all.map((l, x) => x === i ? { ...l, typed } : l)); this.problem.set(''); }

  /** Not a number, or more than what is left: the server refuses it too. */
  protected wrong(l: Line): boolean { const n = num(l.typed) ?? 0; return Number.isNaN(n) || n > l.left; }

  private missing(): string {
    const bad = this.lines().find(l => this.wrong(l));
    if (bad) return Number.isNaN(num(bad.typed) ?? 0) ? `« ${bad.item} » : la quantité n'est pas un nombre.` : `« ${bad.item} » : il reste ${qty(bad.left)} ${bad.uom} à recevoir. Pour plus, demandez au bureau de changer la commande.`;
    if (!this.lines().some(l => (num(l.typed) ?? 0) > 0)) return 'Écrivez au moins une quantité reçue.';
    return this.place() ? '' : 'Choisissez où le matériel est rangé.';
  }

  protected save(how: 'post' | 'draft'): void {
    const problem = this.missing();
    this.problem.set(problem);
    if (problem || this.busy()) return;
    this.busy.set(how);
    this.purchase.createBl({
      projectId: this.site(), bcId: this.order(), locationId: this.place(), reference: this.reference().trim() || null, notes: this.notes().trim() || null,
      lines: this.lines().filter(l => (num(l.typed) ?? 0) > 0).map(l => ({ bcLineId: l.lineId, itemId: l.itemId, qtyReceived: num(l.typed), uom: l.uom })),
    }).pipe(takeUntilDestroyed(this.gone)).subscribe(bl => {
      if (!bl) return this.busy.set('');
      if (how === 'draft') return this.done(bl, 'Brouillon gardé', 'Le stock ne change pas encore.');
      // Refused at this step: the draft is there and the reason is said, nothing has to be typed again.
      this.purchase.postBl(bl.id).pipe(takeUntilDestroyed(this.gone)).subscribe(ok => ok ? this.done(ok, 'Livraison reçue', 'Le matériel est dans le stock.') : this.done(bl));
    });
  }

  private done(bl: BonLivraison, summary = '', detail = ''): void {
    this.busy.set('');
    if (summary) this.msgs.add({ severity: 'success', summary, detail });
    void this.router.navigate(['/stock/receptions', bl.id]);
  }
}
