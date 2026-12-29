import { Component, input } from '@angular/core';

export type PictureName =
  | 'car'
  | 'dates'
  | 'options'
  | 'summary'
  | 'contract'
  | 'key'
  | 'booked'
  | 'waiting'
  | 'pin'
  | 'flag'
  | 'timer'
  | 'licence'
  | 'compass'
  | 'baby'
  | 'robot'
  | 'camera';

/** Icônes en relief des étapes, des onglets et du formulaire (Fluent Emoji de Microsoft, licence MIT dans icons/). */
@Component({
  selector: 'app-reservation-picture',
  host: { 'aria-hidden': 'true', '[class]': '"picture-" + name()' },
  template: '',
  styleUrl: './reservation-picture.css',
})
export class ReservationPicture {
  readonly name = input.required<PictureName>();
}
