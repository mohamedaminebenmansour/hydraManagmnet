import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { serverMessage } from '@app/core/services/bank.service';
import { num, todayInTunis } from '@app/features/field/site-day-words';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DeliveryLineComponent, TypedLine, above, aboveQuestion, accepted, arrived, lineProblem, typedLine } from './delivery/delivery-line.component';
import { DeliveryStart, NewShare, ReceptionApi } from './reception.api';

/**
 * « Nouvelle réception », in the order of the hand (T143): the order, each material (paper, counted, refused), where it went, who signed, the photo, « Recevoir ».
 * T127: only what is still to come is proposed; « Garder en brouillon » is for who must count again. `?bcId=` opens it on an order.
 */
@Component({
  selector: 'app-bl-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, DeliveryLineComponent, ErrorComponent, FieldComponent, FileInputComponent, IconComponent, PageComponent],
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
            <p class="hint">Rien à changer ? Laissez « Compté » vide : c'est conforme au bon. Pas arrivé : effacez la quantité du bon.</p>
            @for (l of lines(); track l.lineId; let i = $index) { <app-delivery-line [line]="l" [places]="also()" (changed)="change(i, $event)" /> }
          </section>
          @if (left()) {
            <hydra-field label="Livré où ?" for="bl-place" [help]="also().length ? 'Ce que vous ne partagez pas va ici.' : ''">
              <select id="bl-place" class="hy-input" (change)="goesTo($any($event.target).value)">
                @if (!place()) { <option value="">Choisir…</option> }
                @for (l of places(); track l.id) { <option [value]="l.id" [selected]="l.id === place()">{{ l.label }}</option> }
              </select>
            </hydra-field>
            @if (others().length) {
              <div class="also">
                @for (p of also(); track p.id) { <hydra-button kind="quiet" icon="close" [label]="'Ne plus partager avec ' + p.label" (press)="unshare(p.id)" /> }
                @if (sharing()) {
                  <select class="hy-input" aria-label="Partager avec" (change)="share($any($event.target).value)">
                    <option value="">Une partie va où ?</option>
                    @for (l of others(); track l.id) { <option [value]="l.id">{{ l.label }}</option> }
                  </select>
                } @else { <hydra-button kind="quiet" icon="add" label="Une partie va ailleurs" (press)="sharing.set(true)" /> }
              </div>
            }
            @if (holders().length) {
              <div class="who">
                <h3>Signé par</h3>
                <hydra-choice label="Signé par" [options]="signers" [(value)]="signer" />
                @if (signer() === 'SUB') {
                  @if (holders().length > 1) {
                    <select class="hy-input" aria-label="Quel sous-traitant a signé" (change)="hisId.set($any($event.target).value)">
                      @if (!hisId()) { <option value="">Quel sous-traitant ?</option> }
                      @for (h of holders(); track h.id) { <option [value]="h.id" [selected]="h.id === hisId()">{{ h.name }}</option> }
                    </select>
                  }
                  <p class="wait"><hydra-icon name="late" /> Quelqu'un de chez nous devra confirmer, après avoir regardé le matériel.</p>
                }
              </div>
            }
            <hydra-field label="Livré le" for="bl-day"><hydra-date-input inputId="bl-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
            <hydra-field label="Photo du bon" for="bl-paper" [optional]="true"><hydra-file-input inputId="bl-paper" [(file)]="paper" /></hydra-field>
            <hydra-field label="N° du bon de livraison" for="bl-ref" [optional]="true"><input #r id="bl-ref" class="hy-input" maxlength="100" placeholder="Comme sur le papier" [value]="reference()" (input)="reference.set(r.value)" /></hydra-field>
            <hydra-field label="Note" for="bl-notes" [optional]="true"><textarea #n id="bl-notes" class="hy-input" rows="2" [value]="notes()" (input)="notes.set(n.value)"></textarea></hydra-field>
          }
        }
        @if (problem()) { <p [class]="asking() ? 'wait' : 'bad'" role="alert"><hydra-icon [name]="asking() ? 'late' : 'refused'" /> {{ problem() }}</p> }
        @if (asking()) {
          <div class="above">
            <p>Le camion est là : écrivez ce qui est vraiment arrivé. L'acheteur dira si on garde ou si on rend.</p>
            <hydra-button kind="main" icon="ok" label="Oui, c'est bien compté" [busy]="!!busy()" (press)="counted()" />
          </div>
        }
        @if (left() && !asking()) {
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
    h3 { margin: 0; font-size: var(--hy-text); }
    .also, .who { display: grid; gap: var(--hy-2); justify-items: start; }
    .who { justify-items: stretch; }
    .wait { display: flex; gap: var(--hy-2); color: var(--hy-wait); font-size: var(--hy-text-s); font-weight: 600; }
    .hint { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); }
    .hint span { flex: 1 1 200px; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    p.bad { display: flex; gap: var(--hy-2); }
    .above { display: grid; gap: var(--hy-2); justify-items: start; }
    .save { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 640px) { .save { display: grid; } }
  `,
})
export class BlFormComponent {
  private readonly api = inject(ReceptionApi);
  private readonly purchase = inject(PurchaseService);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly photo = inject(AuthService).can(PERM.FIELD_CREATE);

  protected readonly projects = signal<{ id: string; name: string }[]>([]);
  protected readonly orders = signal<{ id: string; label: string }[]>([]);
  protected readonly site = signal('');
  protected readonly order = signal('');
  protected readonly place = signal('');
  protected readonly reference = signal('');
  protected readonly notes = signal('');
  protected readonly lines = signal<TypedLine[]>([]);
  protected readonly start = signal<DeliveryStart>({ places: [], holders: [] });
  protected readonly alsoIds = signal<string[]>([]);
  protected readonly sharing = signal(false);
  protected readonly signer = signal('US');
  protected readonly hisId = signal('');
  protected readonly day = signal<string>(todayInTunis());
  protected readonly paper = signal<File | null>(null);
  protected readonly signers: ChoiceOption[] = [{ value: 'US', label: 'Notre équipe', icon: 'team' }, { value: 'SUB', label: 'Le sous-traitant seul', icon: 'work' }];
  /** The same form pressed twice on a bad network is one delivery; a new id once it is saved. */
  private id = crypto.randomUUID();
  private sent = false;
  private touched = false;
  protected readonly failed = signal(false);
  protected readonly problem = signal('');
  protected readonly busy = signal<'' | 'post' | 'draft'>('');
  protected readonly known = computed(() => this.orders().some(o => o.id === this.order()));
  protected readonly left = computed(() => this.lines().some(l => l.left > 0 || l.more));
  /** T316: more than the order. asking: which press waits for « c'est bien compté ». */
  protected readonly asking = signal<'' | 'post' | 'draft'>('');
  private sure = false;
  protected readonly holders = computed(() => this.start().holders);
  /** The stores first, then « Chez » each subcontractor: `h:` marks a person, not a store. */
  protected readonly places = computed(() => [...this.start().places.map(p => ({ id: p.id ?? NEW, label: p.name + (p.central ? ' (central)' : '') })),
    ...this.holders().map(h => ({ id: 'h:' + h.id, label: 'Chez ' + h.name }))]);
  protected readonly also = computed(() => this.places().filter(p => this.alsoIds().includes(p.id) && p.id !== this.place()));
  protected readonly others = computed(() => this.places().filter(p => p.id !== this.place() && !this.alsoIds().includes(p.id)));

  constructor() {
    const asked = inject(ActivatedRoute).snapshot.queryParamMap.get('bcId');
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
    this.start.set({ places: [], holders: [] });
    this.alsoIds.set([]);
    this.signer.set('US');
    this.hisId.set('');
    if (id) this.api.start(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => {
        if (this.site() !== id) return;
        this.start.set(s);
        const mine = s.places.filter(p => !p.central);
        if (mine.length === 1) this.place.set(mine[0].id ?? NEW);             // one store: chosen, and can still be changed
        if (s.holders.length === 1) this.hisId.set(s.holders[0].id);
      },
      error: () => this.problem.set('Impossible de lire les dépôts. Choisissez de nouveau le chantier.'),
    });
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
    this.touched = false;
    this.sure = false;
    this.asking.set('');
    this.failed.set(false);
    this.problem.set('');
    if (id) this.api.left(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: list => { if (this.order() === id) this.lines.set(list.map(typedLine)); },
      error: () => this.failed.set(this.order() === id),
    });
  }

  /** T317: a delivery being counted is not lost by « back ». */
  dirty(): boolean { return !this.sent && (!!this.reference().trim() || !!this.notes().trim() || this.touched); }

  protected change(i: number, line: TypedLine): void { this.lines.update(all => all.map((l, x) => x === i ? line : l)); this.touched = true; this.problem.set(''); this.sure = false; this.asking.set(''); }

  protected counted(): void {
    const how = this.asking();
    this.sure = true;
    this.asking.set('');
    if (how) this.save(how);
  }

  /** Straight to him: he is the one who signed, most of the time. It can still be changed. */
  protected goesTo(id: string): void {
    this.place.set(id);
    if (id.startsWith('h:')) { this.signer.set('SUB'); this.hisId.set(id.slice(2)); }
  }

  protected share(id: string): void { if (id) this.alsoIds.update(all => [...all, id]); this.sharing.set(false); }
  protected unshare(id: string): void {
    this.alsoIds.update(all => all.filter(x => x !== id));
    this.lines.update(all => all.map(l => ({ ...l, shares: Object.fromEntries(Object.entries(l.shares).filter(([k]) => k !== id)) })));
  }

  private missing(): string {
    const bad = this.lines().map(lineProblem).find(Boolean);
    if (bad) return bad;
    if (!this.lines().some(arrived)) return 'Écrivez au moins une quantité reçue.';
    if (!this.place()) return 'Dites où le matériel est allé.';
    if (this.signer() === 'SUB' && !this.hisId()) return 'Dites quel sous-traitant a signé.';
    return this.day() ? '' : 'Écrivez le jour de la livraison.';
  }

  protected save(how: 'post' | 'draft'): void {
    const problem = this.missing();
    this.problem.set(problem);
    if (problem || this.busy()) return;
    const more = this.lines().filter(l => above(l) > 0);
    if (more.length && !this.sure) {
      this.problem.set(more.map(aboveQuestion).join(' '));
      this.asking.set(how);
      return;
    }
    this.busy.set(how);
    const his = this.signer() === 'SUB';
    this.api.receive({
      id: this.id, projectId: this.site(), bcId: this.order(), ...where(this.place()), day: this.day(), reference: this.reference().trim() || null, note: this.notes().trim() || null,
      signer: his ? 'SUB' : 'US', signerPartyId: his ? this.hisId() : null, signerName: null, draft: how === 'draft', ...(more.length ? { above: true } : {}),
      lines: this.lines().filter(arrived).map(l => ({ bcLineId: l.lineId, itemId: l.itemId, uom: l.uom, onPaper: num(l.paper) ?? 0, counted: num(l.counted), refused: num(l.refused) ?? 0,
        reason: l.reason.trim() || null, shares: this.also().filter(p => num(l.shares[p.id] ?? '')).map(p => ({ ...where(p.id), quantity: num(l.shares[p.id])! })) })),
    }, this.paper()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: bl => {
        this.id = crypto.randomUUID();
        this.busy.set('');
        const kept = how === 'draft', gap = this.lines().some(l => arrived(l) && (num(l.paper) ?? 0) > accepted(l));
        this.msgs.add({ severity: 'success', summary: kept ? 'Brouillon gardé' : 'Livraison reçue',
          detail: kept ? 'Le stock ne change pas encore.' : more.length ? 'Tout est dans le stock. L\'acheteur voit ce qui est en trop.' : gap ? 'Le matériel accepté est dans le stock. L\'acheteur voit ce qui manque.' : 'Le matériel est dans le stock.' });
        this.sent = true;
        void this.router.navigate(['/stock/receptions', bl.id]);
      },
      error: e => { this.busy.set(''); this.problem.set(serverMessage(e, 'Impossible d\'enregistrer. Vérifiez la connexion, puis recommencez : rien n\'est compté deux fois.')); },
    });
  }
}

/** The store this delivery will make (T200): the server receives no place. */
const NEW = 'new';

const where = (id: string): Pick<NewShare, 'locationId' | 'partyId'> => id === NEW ? { locationId: null, partyId: null } : id.startsWith('h:') ? { locationId: null, partyId: id.slice(2) } : { locationId: id, partyId: null };
