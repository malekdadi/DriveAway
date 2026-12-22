import { Component } from '@angular/core';
import { AgencesModule } from './agences-module';
@Component({
  selector: 'app-agences-admin',
  imports: [AgencesModule],
  template: '<app-agences-module [admin]="true"/>',
})
export class AgencesAdmin {}
