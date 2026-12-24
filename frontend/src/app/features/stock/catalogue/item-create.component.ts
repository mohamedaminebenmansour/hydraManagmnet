import { ChangeDetectionStrategy, Component, computed, inject, output, signal, viewChild } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { StockItem } from '@app/core/models/stock.model';
import { PERM } from '@app/core/permissions';
import { StockService } from '@app/core/services/stock.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ItemFormComponent } from './item-form.component';

/** « Créer cet article » without leaving a quote or a need: the form in a side panel, then the article is chosen where the person was. Put it outside a <form>. */
@Component({
  selector: 'app-item-create',
  imports: [ItemFormComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Nouvel article" [dirty]="dirty()" [(open)]="open">
      @if (open()) { <app-item-form takes="Prendre celui-ci" (saved)="take($event.id)" (existing)="take($event.id)" (cancelled)="open.set(false)" /> }
    </hydra-panel>
  `,
})
export class ItemCreateComponent {
  readonly chosen = output<StockItem>();
  private readonly stock = inject(StockService);
  private readonly form = viewChild(ItemFormComponent);
  protected readonly open = signal(false);
  protected readonly dirty = computed(() => this.form()?.touched() ?? false);
  /** The words at the end of a list of articles; empty for who may not create one. */
  readonly word = inject(AuthService).can(PERM.ITEM_WRITE) ? 'Créer cet article' : '';

  start(): void { this.open.set(true); }

  protected take(id: string): void {
    this.stock.loadItems(true).subscribe(all => {
      this.open.set(false);
      const item = all.find(i => i.id === id);
      if (item) this.chosen.emit(item);
    });
  }
}
