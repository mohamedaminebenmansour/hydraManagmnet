import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ArrivalProblem } from '@app/core/models/site-entry.model';
import { DeliverySettingComponent } from '../entreprise/delivery-setting.component';
import { ArrivalProblemComponent } from './arrival-problem.component';

/** T391: a truck with a problem has a named person, and an answer. */
describe('A delivery with a problem (T391)', () => {
  const open: ArrivalProblem = { id: 't1', open: true, has: 'Acheteur Exemple', told: 'Magasinier Exemple', answer: null };

  function problem(p: ArrivalProblem, mayRead = true): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), { provide: AuthService, useValue: { can: () => mayRead } }] });
    const f = TestBed.createComponent(ArrivalProblemComponent);
    f.componentRef.setInput('problem', p);
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  }

  it('says who has it, who knows too, and goes to the answer in one press', () => {
    const el = problem(open);
    expect(el.textContent).toContain("Acheteur Exemple s'en occupe.");
    expect(el.textContent).toContain('Magasinier Exemple est prévenu aussi.');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/tickets/t1');
  });

  it('shows the words given to the site; no link for who may not open it', () => {
    const el = problem({ ...open, open: false, answer: 'Livré demain matin' }, false);
    expect(el.textContent).toContain('« Livré demain matin »');
    expect(el.querySelector('a')).toBeNull();
  });

  it('the company chooses who answers first, and the other person follows the choice', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(DeliverySettingComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    http.expectOne('/api/delivery-settings').flush({ answers: 'ORDERER', tellOther: true });
    f.detectChanges();
    expect(el.textContent).toContain('Prévenir aussi le magasinier du chantier');
    el.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click();
    f.detectChanges();
    expect(el.textContent).toContain('Prévenir aussi la personne qui a commandé');
    el.querySelector<HTMLButtonElement>('button')!.click();
    const put = http.expectOne(r => r.method === 'PUT');
    expect(put.request.body).toEqual({ answers: 'STORE', tellOther: true });
    put.flush({ answers: 'STORE', tellOther: true });
    http.verify();
  });
});
