import { userMessage } from './user-message';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { DriveForms, problem } from './validation';

describe('DriveAway form rules', () => {
  it.each(['Ben Salah', 'O’Neil', 'Léa-Marie', 'أحمد بن علي', 'Zoë'])('accepts %s', (value) =>
    expect(problem('person', value)).toBeNull(),
  );
  it.each(['  ', 'Ali1', '2', '---', 'A!', 'Ahmed ٢', '<script>'])(
    'rejects invalid names %s',
    (value) => expect(problem('person', value)).toBeTruthy(),
  );
  it('allows optional empty fields but validates supplied data', () => {
    expect(problem('phone', '', { optional: true })).toBeNull();
    expect(problem('phone', '123', { optional: true })).toBeTruthy();
    expect(problem('phone', '+216 20 123 456')).toBeNull();
    expect(problem('phone', '99 111 111')).toBeNull();
    expect(problem('phone', '--------')).toBeTruthy();
    expect(problem('email', 'bad@address')).toBeTruthy();
    expect(problem('email', 'nom+location@exemple.tn')).toBeNull();
    expect(problem('otp', '012345')).toBeNull();
    expect(problem('otp', '12abcd')).toBeTruthy();
    expect(problem('signupPassword', '      ')).toBeTruthy();
    expect(problem('text', '3008')).toBeNull();
    expect(problem('text', 'Terminal 1')).toBeNull();
  });
  it('keeps useful messages and hides technical diagnostics', () => {
    expect(userMessage('HTTP 503 API Gateway', 'Réessayez')).toBe('Réessayez');
    expect(userMessage('Adresse déjà utilisée.', 'Réessayez')).toBe('Adresse déjà utilisée.');
  });
  it('checks monetary precision, limits and integer fields', () => {
    expect(problem('money', 20.001)).toBeTruthy();
    expect(problem('money', 20.01, { max: 20 })).toBeTruthy();
    expect(problem('integer', 1.1)).toBeTruthy();
    expect(problem('integer', 0, { min: 0 })).toBeNull();
    expect(problem('integer', 0, { min: 1 })).toBeTruthy();
    expect(problem('decimal', 91, { min: -90, max: 90 })).toBeTruthy();
  });
  it('respects distinct billing, licence and rental date rules', () => {
    expect(problem('time', '07:30', { after: '09:30' })).toBeTruthy();
    expect(problem('date', '2027-02-29')).toBeTruthy();
    expect(problem('date', '2028-02-29')).toBeNull();
    expect(problem('date', '2027-01-01', { min: '2027-01-01' })).toBeNull();
    expect(problem('invoiceReturn', '2027-01-01', { after: '2027-01-01' })).toBeTruthy();
    expect(problem('invoiceReturn', '2028-01-02', { after: '2027-01-01' })).toBeTruthy();
    expect(problem('expiry', '2027-01-01', { after: '2027-02-01' })).toBeTruthy();
    expect(problem('issue', '2999-01-01')).toBeTruthy();
  });
});

@Component({
  imports: [DriveForms],
  template: ` <form daForm (validSubmit)="sent = sent + 1">
    <input daField="person" name="nom" [(ngModel)]="name" />
    <input daField="phone" [optional]="true" name="phone" [(ngModel)]="phone" />
  </form>`,
})
class TestForm {
  sent = 0;
  name = '';
  phone = '';
}
it('prevents invalid submissions and clears inline errors after correction without browser validation', async () => {
  const f = TestBed.createComponent(TestForm);
  f.detectChanges();
  await f.whenStable();
  const form = f.nativeElement.querySelector('form') as HTMLFormElement;
  const name = form.querySelector('input')!;
  expect(form.noValidate).toBe(true);
  expect(name.required).toBe(false);
  const submit = () => form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
  submit();
  expect(f.componentInstance.sent).toBe(0);
  expect(name.getAttribute('aria-invalid')).toBe('true');
  expect(form.textContent).toContain('obligatoire');
  name.value = 'Amel9';
  name.dispatchEvent(new Event('input'));
  submit();
  expect(f.componentInstance.sent).toBe(0);
  name.value = 'Amel';
  name.dispatchEvent(new Event('input'));
  submit();
  expect(f.componentInstance.sent).toBe(1);
  expect(name.getAttribute('aria-invalid')).toBe('false');
});
