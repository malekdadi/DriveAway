import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { AccidentPanel } from './accident-panel';
import { BookingAssistant } from './booking-assistant';
import { BookingWizard } from './booking-wizard';
import { CarCondition } from './car-condition';
import { FinePanel } from './fine-panel';
import { ContractPanel } from './contract-panel';
import { LicenceCheck } from './licence-check';
import { LostPanel } from './lost-panel';
import { ReservationsAdmin } from './reservations-admin';
import {
  Offer,
  RentCar,
  Reservation,
  cancelTiming,
  countDays,
  frPeriod,
} from './reservation.models';

describe('Annulation avant ou après 48 h', () => {
  const at = (dateAnnulation: string | null, motifAnnulation = 'CLIENT') =>
    cancelTiming({ dateDebut: '2099-01-10', dateAnnulation, motifAnnulation } as Reservation);
  it('compare la date d’annulation au jour du départ à 00:00', () => {
    expect(at('2099-01-07T23:58:00')).toBe('48 h 02 avant le départ (plus de 48 h) : gratuit');
    expect(at('2099-01-08T00:00:00')).toBe(
      '48 h 00 avant le départ (48 h ou moins) : 20 % de frais',
    );
    expect(at('2099-01-09T12:00:00')).toContain('12 h 00 avant le départ');
    expect(at('2099-01-10T08:00:00')).toContain('Après le début');
    expect(at(null)).toBe('');
    expect(at('2099-01-01T00:00:00', 'RESILIATION')).toBe('');
  });
});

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

  const panel = (f: ComponentFixture<unknown>) =>
    f.debugElement.query(By.directive(ContractPanel)).componentInstance as ContractPanel;

  /** Réserve avec l'assurance imposée et un GPS, jusqu'à l'étape du permis. */
  function booked() {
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
    const url = '/api/reservations/9';
    const noContract = () =>
      http
        .expectOne((r) => r.method === 'GET' && r.url === url + '/contrat')
        .flush(null, { status: 404, statusText: 'Not Found' });
    const create = () => http.expectOne((r) => r.method === 'POST' && r.url === url + '/contrat');
    const details = (statut: string) => {
      http.expectOne(url).flush({ ...booking, statut });
      http
        .expectOne(url + '/options')
        .flush({ lignes: [], montantOptions: 55, montantEstime: 910 });
      fixture.detectChanges();
    };
    const page = fixture.nativeElement as HTMLElement;
    const text = () => page.textContent!.replace(/\s/g, ' ');

    // Sans permis validé, aucun contrat : l'étape « Permis » est en cours.
    http.expectOne(url).flush(booking);
    noContract();
    create().flush({ message: 'Permis à valider' }, { status: 409, statusText: 'Conflict' });
    details('EN_ATTENTE');
    http.expectOne(url + '/permis').flush([]);
    fixture.detectChanges();
    expect(page.querySelectorAll('.steps .past').length).toBe(4);
    expect(text()).toContain('Permis à valider');
    expect(text()).not.toContain('Signer le contrat');
    return { fixture, page, text, url, booking, noContract, create, details, saved: () => saved };
  }

  it('affiche le contrat à signer dès que le permis est validé', () => {
    const t = booked();
    panel(t.fixture).load();
    http.expectOne(t.url).flush(t.booking);
    t.noContract();
    t.create().flush({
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
    t.details('CONFIRMEE');
    http.expectOne(t.url + '/permis').flush([]);
    t.fixture.detectChanges();
    // L'étape « Contrat » reste en cours tant que le client n'a pas signé.
    expect(t.page.querySelectorAll('.steps .past').length).toBe(5);
    for (const part of ['CTR-2099-000003', 'Peugeot 3008', 'Tunis', '910 DT', 'Signer le contrat'])
      expect(t.text()).toContain(part);
    expect(t.saved()).toBe(1);
  });

  it('un permis refusé refuse la réservation, sans contrat à signer', () => {
    const t = booked();
    panel(t.fixture).load();
    http.expectOne(t.url).flush({ ...t.booking, statut: 'REFUSEE' });
    t.noContract();
    t.details('REFUSEE');
    expect(t.text()).toContain('Réservation refusée');
    expect(t.text()).not.toContain('Signer le contrat');
    expect(t.page.querySelectorAll('.steps .past').length).toBe(4);
    expect(t.saved()).toBe(1);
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

describe('Permis, état des lieux et assistant', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  const toCheck = {
    idVerification: 5,
    conducteur: null,
    statut: 'A_VERIFIER_MANUELLEMENT',
    motifs: ['Lecture automatique impossible'],
    nomLu: null,
    dateExpirationLue: null,
    dateVerification: '2099-01-01T10:00:00',
  };
  function licence(admin: boolean) {
    const fixture = TestBed.createComponent(LicenceCheck);
    fixture.componentRef.setInput('reservationId', 9);
    fixture.componentRef.setInput('client', 'Lina Test');
    fixture.componentRef.setInput('drivers', ['Ali Ben Salah']);
    fixture.componentRef.setInput('admin', admin);
    fixture.detectChanges();
    http.expectOne('/api/reservations/9/permis').flush([toCheck]);
    fixture.detectChanges();
    return fixture;
  }

  it('le client voit ses conducteurs et peut renvoyer une photo', () => {
    const page = licence(false).nativeElement;
    for (const part of ['Lina Test', 'Ali Ben Salah', 'À renvoyer'])
      expect(page.textContent).toContain(part);
    expect(page.textContent).not.toContain('Lecture automatique impossible');
    expect(page.querySelectorAll('input[type=file]').length).toBe(2);
  });

  it('l’agence consulte le résultat de l’IA sans pouvoir décider ni envoyer de photo', () => {
    const page = licence(true).nativeElement;
    expect(page.textContent).toContain('Lina Test');
    expect(page.querySelectorAll('button, input').length).toBe(0);
  });

  it('l’état des lieux suit quatre étapes et enregistre le kilométrage', () => {
    const fixture = TestBed.createComponent(CarCondition);
    const contract = { idContrat: 3, numeroContrat: 'CTR-3', kilometrageDepart: null };
    fixture.componentRef.setInput('contract', { ...contract, statut: 'EN_COURS' });
    fixture.componentRef.setInput('carName', 'Mercedes');
    fixture.componentRef.setInput('admin', true);
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);
    fixture.detectChanges();
    const url = '/api/reservations/contrats/3/etat-des-lieux';
    http.expectOne(url).flush(null, { status: 404, statusText: 'Not Found' });
    http.expectOne(url + '/photos').flush([]);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Mercedes · CTR-3');
    expect(page.querySelectorAll('.flow > li').length).toBe(4);
    expect(page.textContent).not.toContain('Kilométrage au retour');

    const panel = fixture.componentInstance;
    panel.km = 15000;
    panel.saveKm('DEPART');
    const left = http.expectOne('/api/reservations/contrats/3/depart');
    expect(left.request.body).toEqual({ kilometrageDepart: 15000 });
    left.flush({ ...contract, kilometrageDepart: 15000, statut: 'EN_COURS' });
    fixture.detectChanges();
    expect(changed).toBe(1);
    expect(page.textContent).toContain('Kilométrage au retour');
    expect(page.textContent).toContain('Enregistrer le retour');
  });

  it('la photo du retour lance la comparaison, sans effacer des dommages déjà notés', async () => {
    vi.stubGlobal('createImageBitmap', async () => ({ width: 10, height: 10 }));
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
      drawImage: () => {},
    } as never);
    vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((done) =>
      done(new Blob(['x'])),
    );
    URL.createObjectURL ??= () => 'blob:test';
    URL.revokeObjectURL ??= () => {};
    const fixture = TestBed.createComponent(CarCondition);
    fixture.componentRef.setInput('contract', {
      idContrat: 3,
      kilometrageDepart: 1,
      statut: 'TERMINE',
    });
    fixture.componentRef.setInput('admin', true);
    fixture.detectChanges();
    const url = '/api/reservations/contrats/3/etat-des-lieux';
    http.expectOne(url).flush(null, { status: 404, statusText: 'Not Found' });
    http.expectOne(url + '/photos').flush([]);
    const panel = fixture.componentInstance;
    const photo = (idPhoto: number, moment: string) => ({ idPhoto, moment, url: '/p' + idPhoto });
    const add = async () => {
      const event = { target: { files: [new File(['x'], 'a.jpg')], value: '' } };
      await panel.add(event as never, 'RETOUR');
      http.expectOne(url + '/photos').flush([photo(1, 'DEPART'), photo(2, 'RETOUR')]);
      for (const p of ['/p1', '/p2']) http.expectOne(p).flush(new Blob(['x']));
    };
    await add();
    expect(panel.comparing()).toBe(true);
    const dommages = [
      { numero: 1, type: 'BOSSE', gravite: 'MOYENNE', emplacement: 'portière', montant: 250 },
    ];
    http.expectOne(url + '/analyse').flush({ statut: 'DOMMAGES_DETECTES', dommages });
    fixture.detectChanges();
    expect(panel.comparing()).toBe(false);
    // Les champs sont remplis par l'IA.
    await fixture.whenStable();
    const row = fixture.nativeElement.querySelector('.flow > li .damage');
    const values = [...row.querySelectorAll('select, input')].map((e) => e.value);
    expect(values).toEqual(['BOSSE', 'MOYENNE', 'portière']);
    await add();
    http.expectNone(url + '/analyse');
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('le départ ouvre l’état des lieux sous la ligne du contrat, photo d’abord', () => {
    const fixture = TestBed.createComponent(ReservationsAdmin);
    const admin = fixture.componentInstance;
    http.match(() => true);
    admin.busy.set(false);
    admin.show('contrats');
    const contract = { reservationId: 1, clientId: 1, vehiculeId: 1, statut: 'EN_COURS' };
    http
      .expectOne((r) => r.url === '/api/reservations/contrats')
      .flush({
        content: [
          { ...contract, idContrat: 4, numeroContrat: 'CTR-4', signe: true },
          { ...contract, idContrat: 2, numeroContrat: 'CTR-2', signe: true, reservationId: 2 },
        ],
        totalElements: 2,
        totalPages: 1,
      });
    admin.follow(admin.contracts()!.content[1]);
    fixture.detectChanges();
    http.expectOne('/api/reservations/accidents').flush([]);
    const rows = [...fixture.nativeElement.querySelectorAll('tbody tr')] as HTMLElement[];
    expect(rows[1].textContent).toContain('CTR-2');
    const url = '/api/reservations/contrats/2/etat-des-lieux';
    http.expectOne(url).flush(null, { status: 404, statusText: 'Not Found' });
    http.expectOne(url + '/photos').flush([]);
    fixture.detectChanges();
    const save = rows[2].querySelector('.km-form button') as HTMLButtonElement;
    expect(save.textContent).toContain('Enregistrer le départ');
    expect(save.disabled).toBe(true);
  });

  it('l’agence ajoute un dommage puis valide la retenue', () => {
    const fixture = TestBed.createComponent(CarCondition);
    fixture.componentRef.setInput('contract', {
      idContrat: 3,
      kilometrageDepart: 100,
      statut: 'TERMINE',
    });
    fixture.componentRef.setInput('admin', true);
    fixture.detectChanges();
    const url = '/api/reservations/contrats/3/etat-des-lieux';
    http.expectOne(url).flush(null, { status: 404, statusText: 'Not Found' });
    http.expectOne(url + '/photos').flush([]);
    const panel = fixture.componentInstance;
    panel.draft.emplacement = 'aile droite';
    panel.addDamage();
    const post = http.expectOne(url + '/dommages');
    expect(post.request.body).toEqual({
      type: 'RAYURE',
      gravite: 'LEGERE',
      emplacement: 'aile droite',
    });
    const report = {
      statut: 'A_VERIFIER_MANUELLEMENT',
      remarque: null,
      dommages: [
        {
          numero: 1,
          type: 'RAYURE',
          gravite: 'LEGERE',
          emplacement: 'aile droite',
          montant: 80,
          ecarte: false,
        },
      ],
      retenueCaution: 0,
      cautionRestituee: 500,
      resteAPayer: 0,
    };
    post.flush(report);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Valider et retenir sur la caution');
    panel.validate();
    http.expectOne(url + '/validation').flush({
      ...report,
      statut: 'DOMMAGES_DETECTES',
      retenueCaution: 80,
      cautionRestituee: 420,
    });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent.replace(/\s/g, ' ')).toContain('420 DT');
  });

  it('l’assistant envoie les tarifs affichés et ne réserve qu’après confirmation', () => {
    const fixture = TestBed.createComponent(BookingAssistant);
    fixture.componentRef.setInput('clientId', 1);
    fixture.componentRef.setInput('cars', [
      { id: 1, nom: 'Clio', categorie: 'Citadine', prix: 145 },
    ]);
    fixture.componentRef.setInput('agencyName', () => 'Tunis');
    fixture.detectChanges();
    const chat = fixture.componentInstance;
    chat.send('Une Clio');
    http
      .expectOne('/api/reservations/assistant/messages')
      .flush({ message: 'Assistant indisponible' }, { status: 503, statusText: 'Indisponible' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Réserver par étapes');
    chat.retry();
    const post = http.expectOne('/api/reservations/assistant/messages');
    expect(post.request.body).toMatchObject({ message: 'Une Clio', tarifs: { 1: 145 } });
    post.flush({
      conversationId: 'abc',
      reponse: 'Voici la Clio.',
      outilsUtilises: [],
      proposition: {
        vehiculeId: 1,
        dateDebut: '2099-01-10',
        dateFin: '2099-01-12',
        dureeJours: 3,
        agenceRetraitId: 1,
        agenceRetourId: 1,
        prixJournalier: 145,
        montantTotal: 435,
      },
    });
    fixture.detectChanges();
    expect(chat.messages().length).toBe(2);
    let booked = 0;
    chat.booked.subscribe((r) => (booked = r.idReservation));
    fixture.nativeElement.querySelector('.proposal .button').click();
    http
      .expectOne('/api/reservations/assistant/conversations/abc/confirmation')
      .flush({ idReservation: 12 });
    expect(booked).toBe(12);
  });
});

describe('Déclaration d’accident', () => {
  let http: HttpTestingController;
  const url = '/api/reservations/9/accidents';
  const contract = { idContrat: 3, reservationId: 9, statut: 'EN_COURS', kilometrageDepart: 100 };
  const file = {
    idDossier: 5,
    numero: 'ACC-2026-000005',
    vehiculeId: 2,
    dateAccident: '2026-12-27',
    lieu: 'Sousse',
    degats: ['pare-choc cassé'],
    blesses: true,
    roulable: true,
    recit: 'hier',
    statut: 'OUVERT',
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('l’IA remplit la fiche, le client complète puis envoie', async () => {
    const fixture = TestBed.createComponent(AccidentPanel);
    fixture.componentRef.setInput('contract', contract);
    fixture.detectChanges();
    http.expectOne(url).flush([]);
    fixture.detectChanges();
    const page = fixture.nativeElement;
    page.querySelector('header button').click();
    const panel = fixture.componentInstance;
    panel.story = 'Accident hier à Sousse, pare-choc cassé';
    panel.analyse();
    http.expectOne(url + '/analyse').flush({
      iaDisponible: true,
      dateAccident: '2026-12-27',
      lieu: 'Sousse',
      degats: ['pare-choc cassé'],
      blesses: null,
      roulable: true,
      questions: ['Y a-t-il des blessés ?'],
      alerte: null,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.textContent).toContain('Y a-t-il des blessés ?');
    expect(page.querySelector('input[name=place]').value).toBe('Sousse');
    expect(page.querySelector('form .button').disabled).toBe(true);
    panel.form.blesses = true;
    panel.send();
    const post = http.expectOne(url);
    expect(post.request.body).toEqual({
      recit: 'Accident hier à Sousse, pare-choc cassé',
      dateAccident: '2026-12-27',
      lieu: 'Sousse',
      degats: ['pare-choc cassé'],
      blesses: true,
      roulable: true,
    });
    post.flush(file);
    fixture.detectChanges();
    expect(page.textContent).toContain('ACC-2026-000005');
    expect(page.querySelector('.row button')).toBeNull();
  });

  it('la voiture rendue, le client ne déclare plus', () => {
    const fixture = TestBed.createComponent(AccidentPanel);
    fixture.componentRef.setInput('contract', { ...contract, statut: 'TERMINE' });
    fixture.detectChanges();
    http.expectOne(url).flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('button').length).toBe(0);
  });

  it('l’agence voit les urgences et clôture', () => {
    const fixture = TestBed.createComponent(AccidentPanel);
    fixture.componentRef.setInput('admin', true);
    fixture.detectChanges();
    http.expectOne('/api/reservations/accidents').flush([file]);
    fixture.detectChanges();
    const page = fixture.nativeElement;
    expect(page.textContent).toContain('Urgent');
    page.querySelector('.row button').click();
    http.expectOne('/api/reservations/accidents/5/cloture').flush({ ...file, statut: 'CLOS' });
    http.expectOne('/api/reservations/accidents').flush([]);
    fixture.detectChanges();
    expect(page.textContent).toContain('peut être relouée');
  });
});

describe('Amendes', () => {
  let http: HttpTestingController;
  const url = '/api/reservations/amendes';
  const fine = {
    idAmende: 4,
    numeroPv: 'PV-1',
    vehiculeId: 1,
    immatriculation: 'TU-1234-AB',
    dateInfraction: '2026-12-20',
    motif: 'Excès de vitesse',
    montant: 60,
    fraisDossier: 20,
    total: 80,
    statut: 'A_PAYER',
    reservationId: 9,
    numeroContrat: 'CTR-3',
    clientId: 7,
  };
  const rental = {
    contratId: 3,
    numeroContrat: 'CTR-3',
    reservationId: 9,
    clientId: 7,
    depart: '2026-12-18',
    retour: '2026-12-20',
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  const open = async (locations: object[]) => {
    const fixture = TestBed.createComponent(FinePanel);
    fixture.detectChanges();
    http.expectOne(url).flush([]);
    const panel = fixture.componentInstance;
    panel.analyse(new File(['x'], 'pv.jpg', { type: 'image/jpeg' }));
    http.expectOne(url + '/lecture').flush({
      numeroPv: 'PV-1',
      immatriculation: 'TU-1234-AB',
      dateInfraction: '2026-12-20',
      montant: 60,
      motif: 'Excès de vitesse',
      message: null,
    });
    panel.save();
    const search = http.expectOne((r) => r.url === url + '/responsable');
    expect(search.request.params.get('date')).toBe('2026-12-20');
    search.flush({ vehiculeId: 1, voiture: 'Renault Clio', fraisDossier: 20, locations });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, panel, page: fixture.nativeElement as HTMLElement };
  };

  it('photo lue, client trouvé, amende enregistrée', async () => {
    const { fixture, panel, page } = await open([rental]);
    expect(page.querySelector<HTMLInputElement>('input[name=plate]')!.value).toBe('TU-1234-AB');
    expect(page.textContent).toContain('80');
    panel.save();
    const post = http.expectOne(url);
    expect(post.request.body.contratId).toBe(3);
    post.flush(fine);
    fixture.detectChanges();
    expect(page.querySelector('.row')!.textContent).toContain('À payer');
  });

  it('deux clients le même jour : l’agent doit choisir', async () => {
    const { fixture, panel, page } = await open([rental, { ...rental, contratId: 5, clientId: 8 }]);
    const button = () => page.querySelector<HTMLButtonElement>('form .button')!;
    expect(button().disabled).toBe(true);
    panel.form.contratId = 5;
    fixture.changeDetectorRef.markForCheck();
    fixture.detectChanges();
    expect(button().disabled).toBe(false);
    panel.reset();
    fixture.detectChanges();
    expect(button().textContent).toContain('Trouver le client');
  });

  it('le client voit son amende sans pouvoir la modifier', () => {
    const fixture = TestBed.createComponent(FinePanel);
    fixture.componentRef.setInput('reservationId', 9);
    fixture.detectChanges();
    http.expectOne('/api/reservations/9/amendes').flush([fine]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Excès de vitesse');
    expect(fixture.nativeElement.querySelectorAll('button, input').length).toBe(0);
  });
});

describe('Objets oubliés', () => {
  let http: HttpTestingController;
  const base = '/api/reservations';
  const lost = {
    idObjetPerdu: 3,
    reservationId: 9,
    clientId: 7,
    vehiculeId: 1,
    description: 'Lunettes noires oubliées dans la Clio',
    categorie: 'LUNETTES',
    couleur: 'NOIR',
    statut: 'RECHERCHE',
  };
  const found = {
    idObjetTrouve: 5,
    vehiculeId: 1,
    description: 'Ray-Ban sous le siège',
    categorie: 'LUNETTES',
    couleur: 'NOIR',
    dateTrouve: '2026-12-28',
    dateRemise: null,
    correspondances: [{ ...lost, statut: 'PROPOSE' }],
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('le client décrit, vérifie la fiche puis envoie', async () => {
    const fixture = TestBed.createComponent(LostPanel);
    fixture.componentRef.setInput('reservationId', 9);
    fixture.detectChanges();
    http.expectOne(base + '/9/objets-perdus').flush([]);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    page.querySelector<HTMLButtonElement>('header button')!.click();
    const panel = fixture.componentInstance;
    panel.form.description = lost.description;
    panel.analyse();
    http.expectOne(base + '/objets/analyse').flush({ categorie: 'LUNETTES', couleur: 'NOIR' });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(
      page.querySelector<HTMLSelectElement>('select[name=type]')!.selectedOptions[0].text,
    ).toContain('Lunettes');
    panel.save();
    const post = http.expectOne(base + '/9/objets-perdus');
    expect(post.request.body).toEqual({
      description: lost.description,
      categorie: 'LUNETTES',
      couleur: 'NOIR',
    });
    post.flush(lost);
    fixture.detectChanges();
    expect(page.querySelector('.row')!.textContent).toContain('Recherché');
  });

  it('l’agence voit la correspondance et rend l’objet', () => {
    const fixture = TestBed.createComponent(LostPanel);
    fixture.detectChanges();
    http.expectOne(base + '/objets-perdus').flush([lost]);
    http.expectOne(base + '/objets-trouves').flush([found]);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const match = page.querySelector('.row.note')!;
    expect(match.textContent).toContain('Lunettes noires');
    match.querySelector('button')!.click();
    const patch = http.expectOne((r) => r.url === base + '/objets-trouves/5/remise');
    expect(patch.request.params.get('objetPerduId')).toBe('3');
    patch.flush({ ...found, dateRemise: '2026-12-28T10:00:00', correspondances: [] });
    http.expectOne(base + '/objets-perdus').flush([]);
    http
      .expectOne(base + '/objets-trouves')
      .flush([{ ...found, dateRemise: '2026-12-28T10:00:00', correspondances: [] }]);
    fixture.detectChanges();
    expect(page.textContent).toContain('Rendu');
    expect(page.querySelectorAll('.row button').length).toBe(0);
  });
});

describe('Contrôle de saisie', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('conducteur : le message dit quoi corriger', () => {
    const fixture = TestBed.createComponent(BookingWizard);
    fixture.componentRef.setInput('today', '2026-12-28');
    const wizard = fixture.componentInstance;
    const ok = { nomComplet: 'Amélie Ben-Salah', dateNaissance: '1990-01-01', numeroPermis: '' };
    expect(wizard.driverProblem(ok)).toBe('');
    expect(wizard.driverProblem({ ...ok, nomComplet: 'علي بن صالح' })).toBe('');
    expect(wizard.driverProblem({ ...ok, nomComplet: '  ' })).toContain('nom');
    expect(wizard.driverProblem({ ...ok, nomComplet: 'Ali 123' })).toContain('lettres');
    expect(wizard.driverProblem({ ...ok, dateNaissance: '' })).toContain('naissance');
    expect(wizard.driverProblem({ ...ok, dateNaissance: '0190-01-01' })).toContain('année');
    expect(wizard.driverProblem({ ...ok, numeroPermis: '<b>' })).toContain('permis');
  });

  it('amende : champs vides, plaque sans chiffre et montant négatif refusés', async () => {
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(FinePanel);
    fixture.detectChanges();
    http.expectOne('/api/reservations/amendes').flush([]);
    fixture.componentInstance.start();
    fixture.detectChanges();
    await fixture.whenStable();
    const field = (name: string, value: string) => {
      const input = fixture.nativeElement.querySelector(`input[name=${name}]`) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      return input.getAttribute('aria-invalid') === 'false';
    };
    expect(field('number', '')).toBe(false);
    expect(field('number', 'PV-1')).toBe(true);
    expect(field('plate', 'abc')).toBe(false);
    expect(field('plate', 'TU-1234-AB')).toBe(true);
    expect(field('amount', '-5')).toBe(false);
    expect(field('amount', '60')).toBe(true);
    http.verify();
  });
});
