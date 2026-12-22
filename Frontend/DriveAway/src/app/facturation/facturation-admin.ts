import { Component } from '@angular/core';
import { FacturationModule } from './facturation-module';

@Component({
  selector: 'app-facturation-admin',
  imports: [FacturationModule],
  templateUrl: './facturation-admin.html',
})
export class FacturationAdmin {}
