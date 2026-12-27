import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { StockItem } from '@app/core/models/stock.model';
import { InvoiceLinesComponent } from '@app/features/stock/invoice/invoice-lines.component';
import { freeLine } from '@app/features/stock/invoice/invoice-line';
import { emptyLine } from '@app/features/stock/order/order-line';
import { OrderLinesComponent } from '@app/features/stock/order/order-lines.component';
import { newLine } from '@app/features/stock/quote/quote-line';
import { QuoteLinesComponent } from '@app/features/stock/quote/quote-lines.component';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

/** Types like a person, key by key in the real browser, with the page drawn again after each key: setting `value` in one go hides the fault. */
function keys(root: HTMLElement, id: string, text: string, draw: () => void): HTMLInputElement {
  document.body.appendChild(root);
  const box = root.querySelector('#' + id) as HTMLInputElement;
  box.focus();
  for (const k of text) { document.execCommand('insertText', false, k); draw(); }
  return box;
}

describe('A quantity typed with a dot or a comma (T312)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] }));

  for (const [text, value] of [['2.5', 2.5], ['2,5', 2.5], ['12.50', 12.5], ['0.05', 0.05], ['1250,125', 1250.125]] as const) {
    it(`${text} on an order, an invoice and a quote`, () => {
      const order = TestBed.createComponent(OrderLinesComponent);
      order.componentRef.setInput('items', [] as StockItem[]);
      order.componentRef.setInput('lines', [emptyLine()]);
      order.detectChanges();
      keys(order.nativeElement, 'o-qty-0', text, () => order.detectChanges());
      expect(order.componentInstance.lines()[0].qty).withContext('order').toBe(value);
      order.nativeElement.remove();

      const invoice = TestBed.createComponent(InvoiceLinesComponent);
      invoice.componentRef.setInput('lines', [freeLine()]);
      invoice.detectChanges();
      keys(invoice.nativeElement, 'l-qty-0', text, () => invoice.detectChanges());
      expect(invoice.componentInstance.lines()[0].qty).withContext('invoice').toBe(value);
      invoice.nativeElement.remove();

      const quote = TestBed.createComponent(QuoteLinesComponent);
      quote.componentRef.setInput('items', [] as StockItem[]);
      quote.componentRef.setInput('lines', [newLine()]);
      quote.detectChanges();
      keys(quote.nativeElement, 'q-qty-0', text, () => quote.detectChanges());
      expect(quote.componentInstance.lines()[0].quantity).withContext('quote').toBe(value);
      quote.nativeElement.remove();
    });
  }
});
