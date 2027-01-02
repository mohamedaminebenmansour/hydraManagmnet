import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { ControlSetsComponent } from './control-sets.component';

/** T433: a set is looked at before it is chosen. */
describe('three ready sets of checks', () => {
  const same = { code: 'PAY_SAME', label: 'Paiement qui ressemble à un autre', now: 'WARN', then: 'REASON', times: 3, bare: 2 };
  const look = (code: string, label: string, changes: unknown[], asked = 0, stopped = 0) => ({ code, label, who: 'Qui', changes, asked, stopped });

  it('says the effect, writes nothing before the press, then reads again', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(ControlSetsComponent), el: HTMLElement = f.nativeElement;
    http.expectOne('/api/controls/sets').flush([look('PETITE', 'Petite entreprise', [same], 2), look('GRANDE', 'Grande entreprise', [same, { ...same, code: 'PAY_CHEQUE', then: 'BLOCK' }], 2, 1)]);
    f.detectChanges();
    expect(el.querySelector('.look')).withContext('no set is in place: none is proposed as chosen').toBeNull();
    el.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click(); f.detectChanges();
    expect(el.textContent).toContain('HYDRA aurait demandé un motif 2 fois et refusé 1 fois.');
    expect(el.textContent).toContain('3 fois');
    http.expectNone(r => r.method === 'POST');
    el.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne('/api/controls/sets/GRANDE').flush(null);
    http.expectOne('/api/controls/sets').flush([look('GRANDE', 'Grande entreprise', [])]); f.detectChanges();
    expect(el.textContent).toContain('C\'est votre réglage.');
    expect(el.querySelector('button')).toBeNull();
    http.verify();
  });
});
