import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BookingWizard } from './booking-wizard';
import { ReservationsAdmin } from './reservations-admin';
import { Offer, RentCar, countDays, frPeriod } from './reservation.models';

describe('Réservation par étapes', () => {
  let http: HttpTestingController;
  const suv: RentCar = {
    id: 2,
    nom: 'Peugeot 3008',
    categorie: 'SUV',
    immatriculation: 'TU',
    annee: 2024,
    image: '',
    prix: 285,
    disponible: true,
  };
  const offer: Offer = {
    dateDebut: '2099-01-10',
    dateFin: '2099-01-12',
    disponible: true,
    montantLocation: 855,
    fraisAllerSimple: 0,
    montantTotal: 855,
    niveauDemande: 'FAIBLE',
    meilleureOffre: true,
  };
  const option = {
    libelle: '',
    plafond: null,
    quantiteMax: 1,
    stockLimite: false,
    conducteurRequis: false,
    actif: true,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function start(offers = [offer]) {
    const fixture = TestBed.createComponent(BookingWizard);
    fixture.componentRef.setInput('clientId', 1);
    fixture.componentRef.setInput('cars', [suv, { ...suv, id: 3, nom: 'Golf', disponible: false }]);
    fixture.componentRef.setInput('agencies', [{ id: 1, nom: 'Tunis' }]);
    fixture.componentRef.setInput('today', '2099-01-01');
    fixture.detectChanges();
    const wizard = fixture.componentInstance;
    expect(wizard.shown().map((c) => c.id)).toEqual([2]);
    fixture.nativeElement.querySelector('.car-card').click();
    http
      .expectOne((r) => r.url.endsWith('/calendrier-prix') && r.params.get('duree') === '3')
      .flush({
        nombreDatesDisponibles: 1,
        offres: offers,
        suggestionsDuree: [],
        remisesDuree: [
          { joursMinimum: 7, pourcent: 5 },
          { joursMinimum: 14, pourcent: 10 },
        ],
      });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('button.day').click();
    return { fixture, wizard };
  }
  function toRecap(wizard: BookingWizard) {
    wizard.go(2);
    http.expectOne('/api/reservations/options/catalogue').flush([
      { ...option, code: 'ASSURANCE_TOUS_RISQUES', prixJournalier: 15 },
      { ...option, code: 'GPS', prixJournalier: 5, plafond: 10, stockLimite: true },
    ]);
    http
      .expectOne((r) => r.url.endsWith('/options/disponibilite'))
      .flush([{ code: 'GPS', restant: 1 }]);
    wizard.change(wizard.extras()[1], 1);
    wizard.go(3);
  }

  it('compte le jour de départ et le jour de retour', () => {
    expect(countDays('2099-01-10', '2099-01-12')).toBe(3);
  });

  it('écrit la période sans répéter le mois ni l’année', () => {
    expect(frPeriod('2099-12-27', '2099-12-29')).toBe('du 27 au 29 déc. 2099');
    expect(frPeriod('2099-01-30', '2099-02-01')).toBe('du 30 janv. au 1er févr. 2099');
    expect(frPeriod('2098-12-26', '2099-01-01')).toBe('du 26 déc. 2098 au 1er janv. 2099');
    expect(frPeriod('2099-01-11', '2099-01-11')).toBe('le 11 janv. 2099');
  });

  it('affiche la remise du serveur selon la durée', () => {
    const { wizard } = start();
    expect([3, 7, 13, 14].map((d) => wizard.discountFor(d))).toEqual([0, 5, 5, 10]);
  });

  it('impose l’assurance, envoie les options puis affiche le contrat', () => {
    const { fixture, wizard } = start();
    toRecap(wizard);
    expect(wizard.step()).toBe(3);
    expect(wizard.total()).toBe(855 + 45 + 10);
    wizard.submit();
    const post = http.expectOne('/api/reservations');
    expect(post.request.body).toMatchObject({
      vehiculeId: 2,
      dateDebut: '2099-01-10',
      dateFin: '2099-01-12',
    });
    post.flush({ idReservation: 9, montantEstime: 855 });
    const put = http.expectOne('/api/reservations/9/options');
    expect(put.request.body.options).toEqual([
      { code: 'ASSURANCE_TOUS_RISQUES', quantite: 1 },
      { code: 'GPS', quantite: 1 },
    ]);
    put.flush({ montantEstime: 910 });
    expect(wizard.result()).toEqual({ id: 9, total: 910, warning: '' });

    // Le contrat est établi et affiché tout de suite.
    let saved = 0;
    wizard.saved.subscribe(() => saved++);
    fixture.detectChanges();
    const booking = {
      idReservation: 9,
      clientId: 1,
      vehiculeId: 2,
      agenceRetraitId: 1,
      agenceRetourId: 1,
      dateReservation: '2099-01-01T10:00:00',
      dateDebut: '2099-01-10',
      dateFin: '2099-01-12',
      prixJournalier: 285,
      montantEstime: 910,
      montantOptions: 55,
      statut: 'EN_ATTENTE',
    };
    http.expectOne('/api/reservations/9').flush(booking);
    http
      .expectOne((r) => r.method === 'GET' && r.url === '/api/reservations/9/contrat')
      .flush(null, { status: 404, statusText: 'Not Found' });
    http
      .expectOne((r) => r.method === 'POST' && r.url === '/api/reservations/9/contrat')
      .flush({
        idContrat: 3,
        numeroContrat: 'CTR-2099-000003',
        reservationId: 9,
        clientId: 1,
        dateCreation: '2099-01-01T10:00:05',
        montantTotal: 910,
        caution: 500,
        signe: false,
        statut: 'EN_COURS',
      });
    http.expectOne('/api/reservations/9').flush({ ...booking, statut: 'CONFIRMEE' });
    http
      .expectOne('/api/reservations/9/options')
      .flush({ lignes: [], montantOptions: 55, montantEstime: 910 });
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    // L'étape « Contrat » reste en cours tant que le client n'a pas signé.
    expect(fixture.nativeElement.querySelectorAll('.steps .past').length).toBe(4);
    for (const part of ['CTR-2099-000003', 'Peugeot 3008', 'Tunis', '910 DT', 'Signer le contrat'])
      expect(text.replace(/\s/g, ' ')).toContain(part);
    expect(saved).toBe(1);
  });

  it('ne renvoie jamais une réservation créée quand les options échouent', () => {
    const { wizard } = start();
    toRecap(wizard);
    wizard.submit();
    http.expectOne('/api/reservations').flush({ idReservation: 9, montantEstime: 855 });
    http
      .expectOne('/api/reservations/9/options')
      .flush({ message: 'Stock épuisé' }, { status: 409, statusText: 'Conflict' });
    expect(wizard.result()?.warning).toBe('Stock épuisé');
  });

  it('propose la liste d’attente quand la voiture est déjà réservée', () => {
    const { fixture, wizard } = start([{ ...offer, disponible: false }]);
    fixture.detectChanges();
    expect(wizard.reachable(2)).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Demander cette voiture (en attente)');
    wizard.joinWaitingList();
    http.expectOne('/api/reservations/attente').flush({});
  });
});

describe('Propositions de voitures semblables', () => {
  it('l’admin choisit des voitures libres et les envoie au client avec leur prix', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const wait = {
      idDemande: 4,
      clientId: 1,
      vehiculeId: 2,
      dateDebut: '2099-01-10',
      dateFin: '2099-01-12',
      prixJournalier: 285,
      statut: 'EN_ATTENTE',
      position: 1,
      offreExpireA: null,
      reservationId: null,
      propositions: [],
    };
    const fixture = TestBed.createComponent(ReservationsAdmin);
    const admin = fixture.componentInstance;
    http.expectOne('/api/vehicules').flush([]);
    http.expectOne('/api/agences').flush([]);
    http.expectOne('/api/users').flush([{ idUser: 1, prenom: 'Lina', nom: 'Test' }]);
    http.expectOne('/api/reservations/attente').flush([wait]);
    expect(admin.toHandle()).toBe(1);
    http.match(() => true); // tableau de bord, sans intérêt ici
    admin.busy.set(false);
    admin.show('attente');
    http.expectOne('/api/reservations/attente').flush([wait]);

    admin.propose(admin.waits()[0]);
    const car = { marque: 'A', modele: 'B', immatriculation: 'TU', categorie: 'SUV' };
    http.expectOne('/api/reservations/attente/4/voitures-semblables').flush([
      { ...car, vehiculeId: 7, memeCategorie: true },
      { ...car, vehiculeId: 6, memeCategorie: true },
      { ...car, vehiculeId: 8, memeCategorie: true },
    ]);
    http.expectOne('/api/factures/vehicules').flush([
      { id: 'vehicule-7', prix: 990 },
      { id: 'vehicule-6', prix: 300 },
    ]);
    fixture.detectChanges();
    expect(admin.candidates().map((c) => c.prix)).toEqual([300, 990, null]);
    const boxes = fixture.nativeElement.querySelectorAll('.candidate input');
    expect([...boxes].map((b) => b.disabled)).toEqual([false, false, true]);
    boxes[0].click();
    admin.sendProposals(admin.proposing()!);
    const post = http.expectOne('/api/reservations/attente/4/propositions');
    expect(post.request.body).toEqual({ voitures: [{ vehiculeId: 6, prixJournalier: 300 }] });
    post.flush({});
    http.expectOne('/api/reservations/attente').flush([wait]);
    expect(admin.success()).toContain('Lina Test');
  });
});
