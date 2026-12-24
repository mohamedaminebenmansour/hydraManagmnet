import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { ProcessService } from './process.service';

/** T106 step 1: the page of a circuit says how many running requests keep the circuit as it was. */
describe('ProcessService: a circuit and its running requests', () => {
  it('keeps the number of running requests', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    let running: number | undefined;
    TestBed.inject(ProcessService).getTemplate('t1').subscribe(t => running = t?.running);
    TestBed.inject(HttpTestingController).expectOne('/api/processes/templates/t1').flush({ id: 't1', key: 'VISA', name: 'Visas', active: true, steps: [], running: 2 });
    expect(running).toBe(2);
  });
});
