import { Component, input } from '@angular/core';
import { Workspace } from './workspace';
@Component({
  selector: 'app-feedback',
  template: `
    @if (state().busy()) {
      <div class="skeleton" role="status">Traitement en cours…</div>
    }
    @if (state().error()) {
      <p role="alert" class="feedback">{{ state().error() }}</p>
    }
    @if (state().success()) {
      <p role="status" class="success">{{ state().success() }}</p>
    }
  `,
})
export class Feedback {
  state = input.required<Workspace>();
}
