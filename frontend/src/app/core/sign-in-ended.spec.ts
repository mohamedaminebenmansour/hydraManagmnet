import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { SIGN_IN_ENDED, apiInterceptor } from './api.interceptor';
import { AuthService } from './auth.service';
import { serverMessage } from './services/bank.service';

/** T182: the sign-in ends while a person writes. Before, the page « Se connecter » took the place of what was typed. */
describe('The sign-in ended in the middle of a work', () => {
  const ME = { email: 'p-1@exemple.test', fullName: 'P-1', isOwner: false, permissions: [] };
  let http: HttpTestingController, auth: AuthService, go: jasmine.Spy;
  const ended = { status: 401, statusText: 'Unauthorized' };
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([apiInterceptor])), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    go = spyOn(TestBed.inject(Router), 'navigate');
  });
  const signedIn = () => { auth.check().subscribe(); http.expectOne('/api/auth/me').flush(ME); };

  it('the page stays, and what was refused is sent once more after the password', () => {
    signedIn();
    let answer: unknown;
    TestBed.inject(HttpClient).post('/api/x', { n: 1 }).subscribe(a => answer = a);
    http.expectOne('/api/x').flush(null, ended);
    expect(auth.ended()).toBeTrue();
    expect(go).not.toHaveBeenCalled();
    auth.goOn();
    http.expectOne('/api/auth/me').flush(ME);
    expect(auth.ended()).toBeFalse();
    const second = http.expectOne('/api/x');
    expect(second.request.body).toEqual({ n: 1 });
    second.flush({ ok: true });
    expect(answer).toEqual({ ok: true });
  });

  it('closed without a password: the page says that nothing was kept, and the next press asks again', () => {
    signedIn();
    let e: unknown;
    TestBed.inject(HttpClient).post('/api/x', {}).subscribe({ error: x => e = x });
    http.expectOne('/api/x').flush(null, ended);
    auth.later();
    expect(serverMessage(e, 'autre')).toBe(SIGN_IN_ENDED);
    expect(go).not.toHaveBeenCalled();
  });

  it('nobody was signed in: the page « Se connecter » as before', () => {
    TestBed.inject(HttpClient).get('/api/x').subscribe({ error: () => {} });
    http.expectOne('/api/x').flush(null, ended);
    expect(go).toHaveBeenCalledWith(['/login']);
    expect(auth.ended()).toBeFalse();
  });
});
