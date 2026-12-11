-- =====================================================================
-- Donnees initiales enrichies pour agence-service (Base H2 dediee)
-- Reseau national Tunisie : 12 agences & 18 points de retrait
-- =====================================================================

-- 1..5 : Agences principales
INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Tunis-Carthage', 'Aéroport International Tunis-Carthage, Zone Arrivées', 'Tunis', '+216 71 755 000', '00:00:00', '23:59:59', true, 'LUN,MAR,MER,JEU,VEN,SAM,DIM', 'ACTIVE', 36.8510, 10.2272);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('La Marsa', '14 Avenue Habib Bourguiba, La Marsa', 'Tunis', '+216 71 742 310', '08:00:00', '20:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'ACTIVE', 36.8784, 10.3247);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Sousse', 'Avenue de la Corniche, Boujaafar', 'Sousse', '+216 73 228 450', '08:00:00', '19:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'ACTIVE', 35.8256, 10.6369);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Sfax Centre', '22 Avenue Majida Boulila, Sfax', 'Sfax', '+216 74 401 920', '08:30:00', '18:30:00', false, 'LUN,MAR,MER,JEU,VEN', 'ACTIVE', 34.7406, 10.7603);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Hammamet Nord', 'Route Touristique Zone Mrezga, Hammamet', 'Hammamet', '+216 72 281 110', '09:00:00', '18:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'FERMEE_TEMPORAIREMENT', 36.4000, 10.6167);

-- 6..12 : Extension reseau national (Sahel, Sud, Cap Bon, Nord, Desert)
INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Monastir Habib-Bourguiba', 'Zone Aéroportuaire Skanes, Monastir', 'Monastir', '+216 73 520 400', '00:00:00', '23:59:59', true, 'LUN,MAR,MER,JEU,VEN,SAM,DIM', 'ACTIVE', 35.7580, 10.7547);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Djerba Houmt Souk', 'Avenue Abdelhamid El Kadhi, Houmt Souk', 'Djerba', '+216 75 650 310', '07:30:00', '21:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM,DIM', 'ACTIVE', 33.8750, 10.7500);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Bizerte Corniche', 'Quai Tarak Ibn Ziad, Bizerte', 'Bizerte', '+216 72 431 880', '08:00:00', '19:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'ACTIVE', 37.2746, 9.8739);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Nabeul Centre', 'Avenue Habib Bourguiba, Centre-ville Nabeul', 'Nabeul', '+216 72 224 650', '08:00:00', '19:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'ACTIVE', 36.4561, 10.7376);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Tozeur Oasis', 'Avenue Abou El Kacem Chebbi, Tozeur', 'Tozeur', '+216 76 452 700', '08:00:00', '18:00:00', false, 'LUN,MAR,MER,JEU,VEN,SAM,DIM', 'ACTIVE', 33.9197, 8.1335);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Gabès Maritime', 'Boulevard Farhat Hached, Gabès', 'Gabès', '+216 75 274 510', '08:00:00', '18:30:00', false, 'LUN,MAR,MER,JEU,VEN,SAM', 'ACTIVE', 33.8815, 10.0982);

INSERT INTO agence (nom, adresse, ville, telephone, heure_ouverture, heure_fermeture, ouvert_24h, jours_ouverture, statut, latitude, longitude)
VALUES ('Kairouan Médina', 'Place des Martyrs, Kairouan', 'Kairouan', '+216 77 230 140', '08:30:00', '17:30:00', false, 'LUN,MAR,MER,JEU,VEN', 'FERMEE_DEFINITIVEMENT', 35.6781, 10.0963);

-- Points de retrait rattaches aux agences (18 points)
INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Terminal 1 — Hall Arrivées', 'Aéroport Tunis-Carthage, Terminal 1, Guichet n°4', 'AEROPORT', true, true, true, true, 40, 'À droite après la sortie douane, parking dédié niveau P1.', 36.8512, 10.2275, 1);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Parking Express P2', 'Aéroport Tunis-Carthage, Parking P2 Allée B', 'AEROPORT', true, true, true, true, 25, 'Accès direct zone loueurs, boîte à clés 24h/24.', 36.8501, 10.2289, 1);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Agence Corniche La Marsa', '14 Avenue Habib Bourguiba, La Marsa Plage', 'CENTRE_VILLE', true, true, true, true, 18, 'Stationnement réservé devant l''agence.', 36.8784, 10.3247, 2);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Relais Les Berges du Lac 2', 'Rue de la Feuille d''Érable, Lac 2, Tunis', 'HOTEL', true, false, false, true, 12, 'Retrait uniquement sur réservation confirmée, accueil conciergerie.', 36.8435, 10.2681, 2);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Corniche Boujaafar', 'Avenue de la Corniche, face hôtel Riadh Palms', 'CENTRE_VILLE', true, true, true, true, 22, 'Guichet principal au rez-de-chaussée.', 35.8256, 10.6369, 3);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Marina Port El Kantaoui', 'Zone Portuaire El Kantaoui, Hammam Sousse', 'PORT', true, true, false, true, 15, 'Parking capitainerie, retour même ville uniquement.', 35.8925, 10.5944, 3);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Gare SNCFT Sfax', 'Place de la Gare, Centre-ville Sfax', 'GARE', true, true, true, true, 14, 'Comptoir DriveAway à la sortie principale de la gare.', 34.7378, 10.7618, 4);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Relais Hôtel Mrezga', 'Zone Touristique Hammamet Nord, Résidence Jasmine', 'HOTEL', true, false, false, false, 10, 'Point temporairement suspendu pendant la réouverture saisonnière.', 36.4045, 10.6215, 5);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Aéroport Monastir Terminal', 'Aéroport International Habib-Bourguiba, Hall Loueurs', 'AEROPORT', true, true, true, true, 35, 'Comptoir n°2 en face de la porte des arrivées internationales.', 35.7582, 10.7549, 6);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Marina Cap Monastir', 'Port de Plaisance Cap Monastir, Quai Nord', 'PORT', true, true, false, true, 16, 'Accès visiteurs à gauche de la capitainerie.', 35.7765, 10.8364, 6);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Aéroport Djerba-Zarzis', 'Aéroport International Djerba-Zarzis, Zone Mellita', 'AEROPORT', true, true, true, true, 40, 'Parking loueurs porte B, accueil 7j/7.', 33.8755, 10.7755, 7);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Relais Zone Midoun', 'Avenue des Hôtels, Midoun Djerba', 'HOTEL', true, true, true, true, 20, 'Livraison directe à la réception partenaire.', 33.8085, 10.9923, 7);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Vieux Port Bizerte', 'Quai des Pêcheurs, Bizerte Marina', 'PORT', true, true, true, true, 18, 'Devant l''esplanade du Vieux Port.', 37.2742, 9.8768, 8);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Gare SNCFT Bizerte', 'Place de la Gare, Bizerte Ville', 'GARE', true, true, false, true, 12, 'À 50 m de l''entrée principale de la gare.', 37.2711, 9.8698, 8);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Station Centre Nabeul', 'Avenue Taieb Mhiri, près des Jarres', 'CENTRE_VILLE', true, true, true, true, 20, 'Parking privé DriveAway à l''arrière du bâtiment.', 36.4539, 10.7361, 9);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Aéroport Tozeur-Nefta', 'Route de Nefta Km 4, Tozeur', 'AEROPORT', true, true, true, true, 22, 'Guichet désert & 4x4 face aux arrivées.', 33.9397, 8.1106, 10);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Relais Palmeraie Tozeur', 'Zone Touristique Palmeraie, Tozeur', 'HOTEL', true, false, false, true, 10, 'Mise à disposition sur rendez-vous.', 33.9132, 8.1225, 10);

INSERT INTO point_retrait (nom, adresse, type_point, retrait_autorise, retour_autorise, autre_ville_autorise, actif, capacite_max, instructions_acces, latitude, longitude, agence_id)
VALUES ('Gare SNCFT Gabès', 'Avenue Mohamed Ali, Gabès Centre', 'GARE', true, true, true, true, 16, 'Entrée principale côté parking taxis.', 33.8842, 10.1021, 11);
