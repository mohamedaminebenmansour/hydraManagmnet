import { DestroyRef, Injectable, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { dayOfNow } from './day-of-now';

@Injectable()
class Form { readonly day = dayOfNow(); readonly gone = inject(DestroyRef); }

describe('dayOfNow', () => {
  let form: Form;
  const touch = () => document.dispatchEvent(new Event('pointerdown'));
  beforeEach(() => {
    jasmine.clock().install().mockDate(new Date(2027, 0, 31, 22));
    TestBed.configureTestingModule({ providers: [Form] });
    form = TestBed.inject(Form);
  });
  afterEach(() => jasmine.clock().uninstall());

  it('follows the day when a page stayed open all night', () => {
    expect(form.day()).toBe('2027-01-31');
    jasmine.clock().mockDate(new Date(2027, 1, 1, 8));
    touch();
    expect(form.day()).toBe('2027-02-01');
  });

  it('never changes the day that the person chose', () => {
    form.day.set('2027-01-20');
    jasmine.clock().mockDate(new Date(2027, 1, 1, 8));
    touch();
    expect(form.day()).toBe('2027-01-20');
  });

  it('listens no more once the page is closed', () => {
    TestBed.resetTestingModule();
    jasmine.clock().mockDate(new Date(2027, 1, 1, 8));
    touch();
    expect(form.day()).toBe('2027-01-31');
  });
});
