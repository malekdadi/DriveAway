import { NgbToast } from '@ng-bootstrap/ng-bootstrap';
import { Component, input } from '@angular/core';
import { Workspace } from './workspace';
@Component({
  selector: 'app-feedback',
  imports: [NgbToast],
  template: `
    @if (state().busy()) {
      <div class="skeleton" role="status">Traitement en cours…</div>
    }
    @if (state().error()) {
      <p role="alert" class="feedback">{{ state().error() }}</p>
    }
    @if (state().success()) {
      <ngb-toast role="status" class="success" [delay]="5000" (hidden)="state().success.set('')">{{
        state().success()
      }}</ngb-toast>
    }
  `,
})
export class Feedback {
  state = input.required<Workspace>();
}
