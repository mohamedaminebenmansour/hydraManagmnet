import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { NO_NETWORK, apiInterceptor } from './api.interceptor';
import { serverMessage } from './services/bank.service';

/** T127: « Failed to fetch » was shown as it is on the phone of the site. */
describe('Without network', () => {
  it('the sentence is in French, and the page still knows that nobody answered', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([apiInterceptor])), provideHttpClientTesting(), provideRouter([]), MessageService] });
    let seen: any;
    TestBed.inject(HttpClient).post('/api/x', {}).subscribe({ error: e => seen = e });
    TestBed.inject(HttpTestingController).expectOne('/api/x').error(new ProgressEvent('error'));
    expect(serverMessage(seen, 'autre')).toBe(NO_NETWORK);
    expect(seen.status).toBe(0);
  });
});
