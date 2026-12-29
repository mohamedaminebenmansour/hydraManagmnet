import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { ControlsComponent } from './controls.component';

/** T394: a list of steps for each big work, and the picture of a step chosen by the company. */
describe('the steps of each big work', () => {
  it('shows the picture of HYDRA, and sends another one', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(ControlsComponent), el: HTMLElement = f.nativeElement;
    http.expectOne(r => r.url.endsWith('/passes')).flush({ items: [], total: 0 });
    http.expectOne('/api/controls').flush({
      controls: [], tests: [], clauses: [], orderNumber: { pattern: '', example: '', choices: [] },
      lineSteps: [{ id: 'l1', label: 'Tranchée', words: null, stopped: false, nature: 'WORK', picture: null, byRule: 'dig' }],
      stationSteps: [{ id: 's1', label: 'Pompes et équipement', words: null, stopped: false, picture: null, byRule: 'pump' }],
    });
    f.detectChanges();
    const station = el.querySelector('[aria-label="Étapes d\'une station"]')!;
    expect(station.querySelector('img')!.getAttribute('src')).toBe('/pictures/pump.svg');
    expect(station.querySelector('.nature')).withContext('only a line has tests and covers').toBeNull();
    const select = station.querySelector<HTMLSelectElement>('app-phone-picture select')!;
    select.value = 'valve';
    select.dispatchEvent(new Event('change'));
    const call = http.expectOne('/api/controls/lists/STATION_STEP/s1');
    expect(call.request.body.picture).toBe('valve');
    call.flush(null);
    http.expectOne('/api/controls');
  });
});
