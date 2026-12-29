import { Component, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Workspace } from '../workspace';
import {
  AssistantProposal,
  AssistantReply,
  RentCar,
  Reservation,
  base,
  frPeriod,
  money,
  needsInsurance,
} from './reservation.models';
import { ReservationIcon } from './reservation-icon';
import { ReservationPicture } from './reservation-picture';

interface Message {
  mine: boolean;
  text: string;
  /** Ce que l'assistant a consulté (véhicules, prix, disponibilités). */
  sources?: string[];
}

/** Le client écrit sa demande ; l'assistant prépare une réservation que le client confirme lui-même. */
@Component({
  selector: 'app-booking-assistant',
  imports: [FormsModule, ReservationIcon, ReservationPicture],
  templateUrl: './booking-assistant.html',
  styleUrls: ['./reservation-ui.css', './booking-assistant.css'],
})
export class BookingAssistant extends Workspace {
  readonly clientId = input.required<number>();
  readonly cars = input.required<RentCar[]>();
  readonly agencyName = input.required<(id: number) => string>();
  readonly booked = output<Reservation>();
  /** Le client préfère le parcours par étapes. */
  readonly classic = output<void>();

  readonly money = money;
  readonly frPeriod = frPeriod;
  readonly needsInsurance = needsInsurance;
  readonly ideas = [
    'Une petite voiture ce week-end à Tunis',
    'Un SUV pour 5 jours, le moins cher possible',
    'Quand est-ce le moins cher pour une Clio ?',
  ];
  readonly messages = signal<Message[]>([]);
  readonly proposal = signal<AssistantProposal | null>(null);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly thread = viewChild<ElementRef<HTMLElement>>('thread');
  private conversationId = '';
  text = '';

  car(id: number) {
    return this.cars().find((c) => c.id === id);
  }
  send(text = this.text) {
    const message = text.trim();
    if (!message || this.busy()) return;
    this.messages.update((all) => [...all, { mine: true, text: message }]);
    this.text = '';
    this.scroll();
    this.run(
      this.http.post<AssistantReply>(base + '/assistant/messages', {
        conversationId: this.conversationId || null,
        clientId: this.clientId(),
        message,
        // Les prix annoncés sont ceux du catalogue affiché dans « Réserver ».
        tarifs: Object.fromEntries(
          this.cars()
            .filter((c) => c.prix)
            .map((c) => [c.id, c.prix]),
        ),
      }),
      (reply) => {
        this.conversationId = reply.conversationId;
        this.proposal.set(reply.proposition);
        this.messages.update((all) => [
          ...all,
          { mine: false, text: reply.reponse, sources: reply.outilsUtilises },
        ]);
        this.scroll();
      },
    );
  }
  /** Le dernier message n'a pas eu de réponse : le renvoyer sans le retaper. */
  retry() {
    const last = this.messages().at(-1);
    if (!last?.mine) return;
    this.messages.update((all) => all.slice(0, -1));
    this.send(last.text);
  }
  confirm() {
    this.run(
      this.http.post<Reservation>(
        base + '/assistant/conversations/' + this.conversationId + '/confirmation',
        { clientId: this.clientId() },
      ),
      (r) => {
        this.proposal.set(null);
        this.booked.emit(r);
      },
    );
  }
  restart() {
    this.conversationId = '';
    this.messages.set([]);
    this.proposal.set(null);
    this.error.set('');
    this.element.nativeElement.querySelector('input')?.focus();
  }
  private scroll() {
    setTimeout(() => {
      const box = this.thread()?.nativeElement;
      if (box) box.scrollTop = box.scrollHeight;
    });
  }
}
