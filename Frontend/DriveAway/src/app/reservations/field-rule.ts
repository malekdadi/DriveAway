import { Directive, Input, OnChanges, forwardRef } from '@angular/core';
import { AbstractControl, NG_VALIDATORS, Validator } from '@angular/forms';
import { frDate } from './reservation.models';

/** Complète daField : date maximale et format attendu, avec un message précis sous le champ. */
@Directive({
  selector: '[daField][maxDate], [daField][match]',
  providers: [{ provide: NG_VALIDATORS, useExisting: forwardRef(() => FieldRule), multi: true }],
})
export class FieldRule implements Validator, OnChanges {
  @Input() maxDate = '';
  @Input() match = '';
  @Input() matchMessage = 'Vérifiez ce champ.';
  private changed = () => {};

  registerOnValidatorChange(fn: () => void) {
    this.changed = fn;
  }
  ngOnChanges() {
    this.changed();
  }
  validate(control: AbstractControl) {
    const value = String(control.value ?? '').trim();
    if (!value) return null;
    if (this.maxDate && value > this.maxDate)
      return { drive: 'Choisissez une date jusqu’au ' + frDate(this.maxDate) + '.' };
    if (this.match && !new RegExp('^(?:' + this.match + ')$', 'u').test(value))
      return { drive: this.matchMessage };
    return null;
  }
}
