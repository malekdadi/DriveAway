-- Rejouable sans risque a chaque demarrage.
-- Hibernate cree "statut" en ENUM et ne l'agrandit jamais : le statut REFUSEE y serait impossible.
ALTER TABLE reservation MODIFY statut VARCHAR(20) NOT NULL;

-- Refus enregistres avant la colonne date_annulation : la date est celle du controle du permis.
UPDATE reservation SET date_annulation = (
    SELECT MAX(v.date_verification) FROM verification_permis v
    WHERE v.reservation_id = reservation.id_reservation AND v.conducteur IS NULL)
WHERE statut = 'REFUSEE' AND date_annulation IS NULL;
