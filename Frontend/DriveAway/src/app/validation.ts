import {
  Directive,
  ElementRef,
  EventEmitter,
  forwardRef,
  inject,
  Injector,
  Input,
  NgModule,
  OnChanges,
  OnInit,
  Output,
  Renderer2,
  DestroyRef,
} from '@angular/core';
import {
  AbstractControl,
  FormsModule,
  NG_VALIDATORS,
  NgForm,
  NgModel,
  Validator,
  Validators,
} from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

const person = /^\p{L}[\p{L}\p{M}]*(?:(?: +|['’ʼ\-‐‑])\p{L}[\p{L}\p{M}]*)*$/u;
const dateOnly = (s: string) =>
  /^[1-9]\d{3}-\d\d-\d\d$/.test(s) &&
  Number.isFinite(Date.parse(s)) &&
  new Date(s).toISOString().slice(0, 10) === s;
const today = () =>
  new Intl.DateTimeFormat('fr-CA', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
const time = /^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d+)?)?$/;
type Kind =
  | 'text'
  | 'search'
  | 'person'
  | 'place'
  | 'email'
  | 'login'
  | 'password'
  | 'signupPassword'
  | 'phone'
  | 'licence'
  | 'plate'
  | 'otp'
  | 'captcha'
  | 'date'
  | 'issue'
  | 'expiry'
  | 'invoiceReturn'
  | 'datetime'
  | 'time'
  | 'week'
  | 'integer'
  | 'decimal'
  | 'money'
  | 'choice';
interface Constraints {
  optional?: boolean;
  min?: number | string;
  max?: number | string;
  limit?: number;
  after?: string;
}

export function problem(field: Kind, value: unknown, rules: Constraints = {}): string | null {
  const s = String(value ?? '').trim();
  if (!s) return rules.optional ? null : 'Ce champ est obligatoire.';
  if (rules.limit && String(value).length > rules.limit)
    return 'Maximum ' + rules.limit + ' caractères.';
  switch (field) {
    case 'person':
    case 'place':
      return person.test(s)
        ? null
        : 'Utilisez des lettres, des espaces, des traits d’union ou des apostrophes.';
    case 'login':
      return s.includes('@') ? problem('email', s) : null;
    // The same login field accepts usernames and email addresses.
    case 'email':
      return !Validators.email({ value: s } as AbstractControl) && /@[^@]+\.[a-z]{2,}$/i.test(s)
        ? null
        : 'Saisissez une adresse e-mail valide.';
    case 'phone': {
      const digits = s.replace(/\D/g, '');
      const local = s.startsWith('+216') || s.startsWith('00216');
      if (
        !/^\+?[\d\s()-]{8,25}$/.test(s) ||
        digits.length < 8 ||
        digits.length > 15 ||
        (local && digits.length !== (s.startsWith('+') ? 11 : 13)) ||
        (!s.startsWith('+') && !s.startsWith('00') && digits.length !== 8)
      )
        return 'Saisissez 8 chiffres en Tunisie ou un numéro avec indicatif international.';
      return null;
    }
    case 'signupPassword':
      return String(value).length < 6 ? 'Utilisez au moins 6 caractères.' : null;
    case 'licence':
    case 'plate':
      return /^(?=.*\p{N})[\p{L}\p{M}\p{N} .\/-]+$/u.test(s)
        ? null
        : 'Saisissez un numéro valide avec au moins un chiffre.';
    case 'captcha':
      return /^\d+$/.test(s) ? null : 'Saisissez le résultat en chiffres.';
    case 'otp':
      return /^\d{6}$/.test(String(value)) ? null : 'Le code doit contenir 6 chiffres.';
    case 'date':
    case 'issue':
    case 'expiry':
    case 'invoiceReturn':
      if (!dateOnly(s)) return 'Date invalide.';
      if (field === 'expiry' && s < today())
        return 'Ce permis a expiré. Saisissez la date du permis renouvelé.';
      if (field === 'issue' && s > today()) return 'La date d’obtention ne peut pas être future.';
      if (rules.min && s < String(rules.min))
        return (
          'Choisissez une date à partir du ' +
          String(rules.min).split('-').reverse().join('/') +
          '.'
        );
      if (rules.after && s <= rules.after)
        return field === 'expiry'
          ? 'L’expiration doit suivre l’obtention.'
          : 'Le retour doit suivre le départ.';
      if (
        field === 'invoiceReturn' &&
        rules.after &&
        (Date.parse(s) - Date.parse(rules.after)) / 86400000 > 365
      )
        return 'La durée maximale est de 365 jours.';
      return null;
    case 'datetime':
      return dateOnly(s.slice(0, 10)) && s[10] === 'T' && time.test(s.slice(11))
        ? null
        : 'Vérifiez la date et l’heure.';
    case 'time':
      if (!time.test(s)) return 'Indiquez une heure valide.';
      return rules.after && s.slice(0, 5) <= rules.after.slice(0, 5)
        ? 'La fermeture doit suivre l’ouverture.'
        : null;
    case 'week':
      return /^(?:LUN|MAR|MER|JEU|VEN|SAM|DIM)(?:,\s*(?:LUN|MAR|MER|JEU|VEN|SAM|DIM))*$/i.test(s)
        ? null
        : 'Utilisez les jours abrégés, par exemple LUN,MAR,MER.';
    case 'integer':
    case 'decimal':
    case 'money': {
      const n = Number(value);
      if (!Number.isFinite(n)) return 'Saisissez un nombre valide.';
      if (field === 'integer' && !Number.isSafeInteger(n)) return 'Saisissez un nombre entier.';
      if (field === 'money' && Number(n.toFixed(2)) !== n) return 'Deux décimales maximum.';
      if (rules.min != null && n < Number(rules.min)) return 'Minimum ' + rules.min + '.';
      if (rules.max != null && n > Number(rules.max)) return 'Maximum ' + rules.max + '.';
      return null;
    }
    case 'text':
      return /[\p{L}\p{N}]/u.test(s) ? null : 'Saisissez un texte valide.';
    default:
      return null;
  }
}

let sequence = 0;
@Directive({
  selector: '[ngModel][daField]',
  providers: [{ provide: NG_VALIDATORS, useExisting: forwardRef(() => DriveField), multi: true }],
  host: { '[attr.aria-required]': '!optional' },
})
export class DriveField implements Validator, OnChanges, OnInit {
  @Input({ required: true }) daField!: Kind;
  @Input() optional = false;
  @Input() minValue?: number | string;
  @Input() maxValue?: number | string;
  @Input() afterDate?: string;
  @Input() limit?: number;
  private readonly injector = inject(Injector);
  private readonly renderer = inject(Renderer2);
  private readonly element = inject(ElementRef<HTMLInputElement>).nativeElement;
  private readonly destroy = inject(DestroyRef);
  private revalidate = () => {};
  registerOnValidatorChange(fn: () => void) {
    this.revalidate = fn;
  }
  ngOnChanges() {
    this.revalidate();
  }
  validate(control: AbstractControl) {
    const message = problem(this.daField, control.value, {
      optional: this.optional,
      min: this.minValue,
      max: this.maxValue,
      after: this.afterDate,
      limit: this.limit,
    });
    return message ? { drive: message } : null;
  }
  ngOnInit() {
    // Resolve NgModel once Angular has finished assembling its validators.
    const control = this.injector.get(NgModel).control;
    const r = this.renderer,
      el = this.element;
    const hint = r.createElement('small');
    const id = 'drive-hint-' + ++sequence;
    r.setAttribute(hint, 'id', id);
    r.setAttribute(hint, 'aria-live', 'polite');
    r.addClass(hint, 'field-error');
    r.insertBefore(r.parentNode(el), hint, r.nextSibling(el));
    r.setAttribute(el, 'aria-describedby', id);
    const render = () => {
      const message =
        (control.touched || control.dirty) && control.invalid
          ? control.errors?.['drive'] || 'Vérifiez ce champ.'
          : '';
      r.setProperty(hint, 'textContent', message);
      r.setAttribute(el, 'aria-invalid', String(!!message));
    };
    control.events.pipe(takeUntilDestroyed(this.destroy)).subscribe(render);
    this.destroy.onDestroy(() => r.removeChild(r.parentNode(hint), hint));
    render();
  }
}

@Directive({ selector: 'form[daForm]', exportAs: 'daForm' })
export class DriveForm {
  private readonly form = inject(NgForm);
  private readonly element: HTMLFormElement = inject(ElementRef).nativeElement;
  @Output() validSubmit = new EventEmitter<void>();
  constructor() {
    this.form.ngSubmit.pipe(takeUntilDestroyed()).subscribe(() => {
      if (this.accept()) this.validSubmit.emit();
    });
  }
  accept() {
    this.form.form.markAllAsTouched();
    if (this.form.valid) return true;
    this.element.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
    return false;
  }
}
@NgModule({
  imports: [FormsModule, DriveField, DriveForm],
  exports: [FormsModule, DriveField, DriveForm],
})
export class DriveForms {}
