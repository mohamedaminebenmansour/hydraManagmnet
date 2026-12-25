import { TestBed } from '@angular/core/testing';
import { RouterOutlet, provideRouter } from '@angular/router';
import { By } from '@angular/platform-browser';
import { Messages } from '@app/shared/ui/messages.service';
import { MessageService } from 'primeng/api';
import { AppComponent } from './app.component';

describe('AppComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [provideRouter([]), MessageService],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(AppComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('shows the router and one place for messages', async () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    // The corner comes 3 seconds after the page, or with the first message (T187).
    TestBed.inject(Messages).asked.set(true);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.debugElement.query(By.directive(RouterOutlet))).not.toBeNull();
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('p-toast').length).toBe(1);
  });
});
