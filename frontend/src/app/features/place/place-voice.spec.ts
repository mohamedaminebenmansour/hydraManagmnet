import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PlaceMapComponent } from './place-map.component';
import { PlacePage } from './place.api';

const page = (heard: string[], erased = false): PlacePage => ({
  projectId: 'p', position: { lat: 36.8, lng: 10.18 }, proposed: null, photos: [], unplaced: 0, lines: [], specials: [], plans: [], readers: [], words: { problems: [], specials: [], parties: [], jumps: [] }, mayMessage: true, mayPlan: false, setting: { background: false, canSwitch: false },
  spots: [{ ticketId: 't', lat: 36.8, lng: 10.18, title: 'Message vocal', type: 'QUESTION', status: 'OUVERT', open: true, forWhom: 'MO-A', at: '2026-12-26T10:00:00Z', voice: { erased, heard } }],
}) as unknown as PlacePage;

describe('a voice left on the map', () => {
  const show = (p: PlacePage) => {
    TestBed.configureTestingModule({ imports: [PlaceMapComponent], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(PlaceMapComponent), el: HTMLElement = f.nativeElement;
    f.componentRef.setInput('page', p);
    f.detectChanges();
    Array.from(el.querySelectorAll<HTMLButtonElement>('li button')).find(b => b.textContent!.includes('Message vocal'))!.click();
    f.detectChanges();
    return el;
  };

  it('says who listened, in words and never in code', () => {
    const el = show(page([]));
    expect(el.querySelector('.shown')!.textContent).toContain('Personne ne l\'a encore écouté');
    expect(el.textContent).not.toContain('{{');
    TestBed.resetTestingModule();
    expect(show(page(['MO-A', 'MO-B'])).querySelector('.shown')!.textContent).toContain('Écouté par MO-A, MO-B');
  });

  it('tells that it was listened when the sound is played, once', () => {
    const audio = show(page([])).querySelector('audio')!, http = TestBed.inject(HttpTestingController);
    http.expectNone('/api/tickets/t/heard');
    audio.dispatchEvent(new Event('play'));
    const said = http.expectOne('/api/tickets/t/heard');
    expect(said.request.method).toBe('POST');
    said.flush(null);
    audio.dispatchEvent(new Event('play'));
    http.expectNone('/api/tickets/t/heard');
  });

  it('keeps the message when the sound is gone', () => {
    const el = show(page(['MO-A'], true));
    expect(el.querySelector('audio')).toBeNull();
    expect(el.textContent).toContain('Le son a été supprimé');
  });
});
