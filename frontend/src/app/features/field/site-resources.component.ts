import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PhonePictureComponent, TRADE_PICTURES } from '@app/shared/phone-picture.component';
import { SupplierPickComponent } from '@app/shared/party/supplier-pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PictureComponent } from '@app/shared/ui/picture.component';
import { ConditionFamily, DayKind, FAMILIES, SiteCondition, SiteDayApi, SiteResource } from './site-day.api';
import { todayInTunis } from './site-day-words';

/** T59 (FJ8), T116 (FJ12, FJ15) « Métiers et engins »: what one hour costs, whose machine it is, and the words for the conditions of a day. Only for who sees the costs; the sheet itself never shows an amount. */
@Component({
  selector: 'app-site-resources',
  imports: [ButtonComponent, DateInputComponent, ErrorComponent, FieldComponent, IconComponent, MoneyInputComponent, PanelComponent, PhonePictureComponent, PictureComponent, SupplierPickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Métiers et engins" [(open)]="open">
      <div class="stack">
        <p class="hint">Coût d'une heure pour l'entreprise, en TND. Laissez vide si vous ne le savez pas : les heures sont comptées, aucun montant n'est inventé.
          Ce montant sert de repère sur la page d'un article. Il ne s'ajoute pas aux dépenses, car les salaires et les locations passent déjà par les paiements.</p>
        <hydra-field label="Ces coûts comptent à partir du" for="res-from" help="Les heures d'avant gardent leur coût. Le tout premier coût compte aussi pour les jours d'avant.">
          <hydra-date-input inputId="res-from" [value]="from()" (valueChange)="from.set($event)" /></hydra-field>
        @if (failed()) { <hydra-error text="Impossible de lire la liste." (retry)="load()" /> }
        @for (r of list(); track r.id) {
          <div class="row">
            <span class="what"><strong>{{ r.name }}</strong><small>{{ r.kind === 'PEOPLE' ? 'Personnes' : 'Engin' }} · {{ r.sheets }} {{ r.sheets > 1 ? 'fiches' : 'fiche' }}</small></span>
            <hydra-money-input [inputId]="'res-' + r.id" [value]="r.hourCost" (valueChange)="cost(r, $event)" [attr.aria-label]="'Coût d\\'une heure, ' + r.name" />
            <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="archive(r)" />
            @if (r.kind === 'MACHINE') {
              <div class="whose">
                <select class="hy-input" [attr.aria-label]="'À qui est ' + r.name" (change)="origin(r, $any($event.target).value)">
                  <option value="" [selected]="!now(r).origin">À nous ou en location ?</option>
                  <option value="OWN" [selected]="now(r).origin === 'OWN'">À nous</option>
                  <option value="HIRED" [selected]="now(r).origin === 'HIRED'">En location</option>
                </select>
                @if (now(r).origin === 'HIRED') { <app-supplier-pick [inputId]="'res-by-' + r.id" [value]="now(r).supplierId" [fallback]="r.supplier ?? ''" (picked)="change(r, { supplierId: $event?.id ?? null })" /> }
              </div>
            }
            @if (r.byRule; as rule) {
              <details class="phone">
                <summary><hydra-picture [name]="now(r).picture ?? rule.picture" /> Sur le téléphone</summary>
                <app-phone-picture [label]="'Image de ' + r.name" [words]="pictures" [byRule]="rule.picture" [chosen]="now(r).picture ?? null" (picked)="change(r, { picture: $event })" />
                <hydra-field label="Nom en arabe" [for]="'res-ar-' + r.id">
                  <input [id]="'res-ar-' + r.id" class="hy-input" dir="rtl" lang="ar" maxlength="60" [placeholder]="rule.ar ?? ''" [value]="now(r).nameAr ?? ''" (change)="change(r, { nameAr: $any($event.target).value.trim() || null })" /></hydra-field>
                <hydra-field label="Nom en anglais" [for]="'res-en-' + r.id">
                  <input [id]="'res-en-' + r.id" class="hy-input" lang="en" maxlength="60" [placeholder]="rule.en ?? ''" [value]="now(r).nameEn ?? ''" (change)="change(r, { nameEn: $any($event.target).value.trim() || null })" /></hydra-field>
                @if (!rule.ar && !now(r).nameAr) { <p class="hint">HYDRA ne connaît pas ce métier : sans nom en arabe, le téléphone montre l'image et le nom français.</p> }
              </details>
            }
          </div>
        } @empty { @if (!failed()) { <p>Aucun métier ni engin. Ils arrivent ici quand on les écrit dans une fiche du jour.</p> } }
        <div class="add">
          <select class="hy-input" aria-label="Engin ou métier" (change)="kind.set($any($event.target).value)"><option value="MACHINE">Engin</option><option value="PEOPLE">Métier</option></select>
          <input #n class="hy-input" maxlength="60" aria-label="Nom de l'engin ou du métier" [placeholder]="kind() === 'MACHINE' ? 'Pelle 20 t' : 'Soudeur PEHD'" (keydown.enter)="add(n)" />
          <hydra-button icon="add" label="Ajouter" (press)="add(n)" />
        </div>
        <details>
          <summary>Conditions du chantier proposées dans la fiche</summary>
          @for (f of families; track f.value) {
            <section>
              <h3>{{ f.label }}</h3>
              @for (c of of(f.value); track c.id) { <span class="word">{{ c.label }} <button type="button" [attr.aria-label]="'Retirer ' + c.label" (click)="drop(c)"><hydra-icon name="remove" /></button></span> }
              <span class="add"><input #w class="hy-input" maxlength="40" [attr.aria-label]="'Nouveau mot, ' + f.label" (keydown.enter)="word(f.value, w)" /><hydra-button icon="add" label="Ajouter" (press)="word(f.value, w)" /></span>
            </section>
          }
          <p class="hint">Un mot retiré reste sur les fiches qui le portent.</p>
        </details>
        @if (error()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ error() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed().size" why="Rien n'a changé." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; gap: var(--hy-3); }
    p { margin: 0; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) 150px auto; gap: var(--hy-2); align-items: center; }
    .phone { grid-column: 1 / -1; --picture: 32px; }
    .phone[open] { padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    .phone > * + * { display: flex; margin-top: var(--hy-3); }
    .phone > hydra-field { display: block; }
    .phone summary { display: flex; align-items: center; gap: var(--hy-2); font-weight: 400; }
    .whose { grid-column: 1 / -1; display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: var(--hy-2); }
    .add { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .add select { width: 110px; }
    .add input { flex: 1 1 140px; min-width: 0; }
    summary { min-height: var(--hy-touch); align-content: center; font-weight: 600; cursor: pointer; }
    section { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    h3 { flex: 1 1 100%; margin: 0; font-size: var(--hy-text-s); }
    .word { display: inline-flex; align-items: center; padding-inline-start: var(--hy-2); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .word button { min-width: var(--hy-touch); min-height: var(--hy-touch); border: 0; background: none; color: var(--hy-ink-2); cursor: pointer; }
    .word button:focus-visible { outline: 3px solid var(--hy-focus); }
    .what { display: grid; overflow-wrap: anywhere; }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .row { grid-template-columns: minmax(0, 1fr) auto; } .what { grid-column: 1 / -1; } }
  `,
})
export class SiteResourcesComponent {
  private readonly api = inject(SiteDayApi);
  private readonly gone = inject(DestroyRef);
  protected readonly open = signal(false);
  protected readonly list = signal<SiteResource[]>([]);
  protected readonly changed = signal<ReadonlyMap<string, SiteResource>>(new Map());
  protected readonly words = signal<SiteCondition[]>([]);
  protected readonly pictures = TRADE_PICTURES;
  protected readonly families = FAMILIES;
  protected readonly kind = signal<DayKind>('MACHINE');
  protected readonly failed = signal(false);
  protected readonly from = signal(todayInTunis());
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  show(): void { this.changed.set(new Map()); this.error.set(''); this.from.set(todayInTunis()); this.open.set(true); this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.resources().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: l => this.list.set(l), error: () => this.failed.set(true) });
    this.api.conditions().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: l => this.words.set(l), error: () => this.failed.set(true) });
  }

  /** The row with what was changed and not saved yet. */
  protected now(r: SiteResource): SiteResource { return this.changed().get(r.id) ?? r; }
  protected change(r: SiteResource, o: Partial<SiteResource>): void { this.changed.update(m => new Map(m).set(r.id, { ...(m.get(r.id) ?? r), ...o })); }
  protected cost(r: SiteResource, v: number | null): void { if (v !== this.now(r).hourCost) this.change(r, { hourCost: v }); }
  protected origin(r: SiteResource, v: '' | 'OWN' | 'HIRED'): void { this.change(r, { origin: v || null, supplierId: null }); }

  protected add(field: HTMLInputElement): void {
    if (field.value.trim()) this.run(this.api.addResource(this.kind(), field.value.trim()), field);
  }

  protected of(family: ConditionFamily): SiteCondition[] { return this.words().filter(c => c.family === family); }
  protected word(family: ConditionFamily, field: HTMLInputElement): void { if (field.value.trim()) this.run(this.api.addCondition(family, field.value.trim()), field); }
  protected drop(c: SiteCondition): void { this.run(this.api.archiveCondition(c.id)); }

  private run(call: Observable<unknown>, field?: HTMLInputElement): void {
    this.error.set('');
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { if (field) field.value = ''; this.load(); },
      error: e => this.error.set(serverMessage(e, 'Rien n\'est changé. Réessayez.')),
    });
  }

  protected save(): void {
    const next = [...this.changed().values()][0];
    if (!next) { this.busy.set(false); this.open.set(false); return; }
    this.busy.set(true);
    this.send(next, false, () => { this.changed.update(m => { const left = new Map(m); left.delete(next.id); return left; }); this.save(); });
  }

  protected archive(r: SiteResource): void { this.send(r, true, () => this.list.update(l => l.filter(x => x.id !== r.id))); }

  private send(r: SiteResource, archived: boolean, then: () => void): void {
    this.error.set('');
    this.api.changeResource(r.id, { name: r.name, hourCost: r.hourCost, from: this.from(), archived, origin: r.origin, supplierId: r.supplierId,
      picture: r.picture ?? null, nameAr: r.nameAr ?? null, nameEn: r.nameEn ?? null }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: then,
      error: e => { this.busy.set(false); this.error.set(serverMessage(e, 'Rien n\'est changé. Réessayez.')); },
    });
  }
}
