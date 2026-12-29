package com.driveaway.reservation.service;

import com.driveaway.reservation.config.EtatDesLieuxProperties;
import com.driveaway.reservation.dto.etatlieux.DommageRequest;
import com.driveaway.reservation.dto.etatlieux.PhotoEtatLieuxResponse;
import com.driveaway.reservation.dto.etatlieux.RapportEtatLieuxResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.ia.AnalyseDommages;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.AnalyseurDommages;
import com.driveaway.reservation.ia.PhotoAAnalyser;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.PhotoEtatLieuxRepository;
import com.driveaway.reservation.repository.RapportEtatLieuxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * État des lieux par photos.
 * <ol>
 *   <li>Au départ (avant d'enregistrer le départ), l'agent prend des photos du véhicule.</li>
 *   <li>Au retour, il reprend des photos.</li>
 *   <li>L'IA (Claude) compare les deux séries et <b>décrit</b> les nouveaux dommages (type, gravité, emplacement).</li>
 *   <li>Ce service <b>chiffre</b> : prix fixe par gravité (grille driveaway.etat-des-lieux), retenue sur la caution
 *       = min(total, caution), le reste est à payer par le client.</li>
 *   <li>L'agent garde la main : il peut écarter un dommage signalé à tort ; les montants sont recalculés.</li>
 * </ol>
 * IA indisponible ou photos impossibles à comparer : A_VERIFIER_MANUELLEMENT, aucune retenue automatique.
 */
@Service
@Transactional
public class EtatDesLieuxService {

    private static final Logger log = LoggerFactory.getLogger(EtatDesLieuxService.class);
    private static final Set<String> FORMATS_ACCEPTES = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif");

    /** Une photo reçue par l'API. */
    public record PhotoRecue(String nom, String mediaType, byte[] contenu) {
    }

    private final AnalyseurDommages analyseur;
    private final ContratRepository contratRepository;
    private final PhotoEtatLieuxRepository photoRepository;
    private final RapportEtatLieuxRepository rapportRepository;
    private final EtatDesLieuxProperties props;
    private final TransactionTemplate transaction;

    public EtatDesLieuxService(AnalyseurDommages analyseur, ContratRepository contratRepository,
                               PhotoEtatLieuxRepository photoRepository, RapportEtatLieuxRepository rapportRepository,
                               EtatDesLieuxProperties props, PlatformTransactionManager transactionManager) {
        this.analyseur = analyseur;
        this.contratRepository = contratRepository;
        this.photoRepository = photoRepository;
        this.rapportRepository = rapportRepository;
        this.props = props;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    // =====================================================================
    // Photos
    // =====================================================================

    public List<PhotoEtatLieuxResponse> ajouterPhotos(Long contratId, MomentEtatLieux moment, List<PhotoRecue> photos) {
        Contrat c = trouver(contratId);
        exigerMomentOuvert(c, moment);
        if (photos == null || photos.isEmpty()) {
            throw new BadRequestException("photos obligatoires (au moins une)");
        }
        long dejaPrises = photoRepository.countByContratIdAndMoment(contratId, moment);
        if (dejaPrises + photos.size() > props.photosMaxParMoment()) {
            throw new BadRequestException("Au maximum " + props.photosMaxParMoment() + " photos au " + libelle(moment)
                    + " (" + dejaPrises + " déjà enregistrée(s))");
        }
        photos.forEach(this::verifierPhoto);
        for (PhotoRecue p : photos) {
            PhotoEtatLieux photo = new PhotoEtatLieux();
            photo.setContratId(contratId);
            photo.setMoment(moment);
            photo.setNomFichier(nomFichier(p.nom()));
            photo.setMediaType(p.mediaType().toLowerCase());
            photo.setContenu(p.contenu());
            photo.setTailleOctets(p.contenu().length);
            photo.setDatePrise(LocalDateTime.now());
            photoRepository.save(photo);
        }
        return listerPhotos(contratId);
    }

    @Transactional(readOnly = true)
    public List<PhotoEtatLieuxResponse> listerPhotos(Long contratId) {
        trouver(contratId);
        return photoRepository.lister(contratId).stream().map(p -> PhotoEtatLieuxResponse.from(contratId, p)).toList();
    }

    @Transactional(readOnly = true)
    public PhotoEtatLieux photo(Long contratId, Long photoId) {
        return photoRepository.findByIdPhotoAndContratId(photoId, contratId)
                .orElseThrow(() -> new ResourceNotFoundException("Photo introuvable : " + photoId));
    }

    /** Photo ratée : on peut la retirer tant que son moment n'est pas passé (avant départ / avant l'analyse). */
    public void supprimerPhoto(Long contratId, Long photoId) {
        Contrat c = trouver(contratId);
        PhotoEtatLieux p = photoRepository.findByIdPhotoAndContratId(photoId, contratId)
                .orElseThrow(() -> new ResourceNotFoundException("Photo introuvable : " + photoId));
        exigerMomentOuvert(c, p.getMoment());
        if (p.getMoment() == MomentEtatLieux.RETOUR && rapportRepository.findByContratId(contratId).isPresent()) {
            throw new ConflictException("L'état des lieux est déjà analysé : la photo sert de preuve");
        }
        photoRepository.delete(p);
    }

    // =====================================================================
    // Analyse par l'IA
    // =====================================================================

    /**
     * Pas de transaction pendant l'appel à l'IA (plusieurs dizaines de secondes possibles) :
     * lecture des photos, puis appel, puis enregistrement du rapport dans une seconde transaction.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public RapportEtatLieuxResponse analyser(Long contratId) {
        List<List<PhotoAAnalyser>> photos = transaction.execute(statut -> {
            Contrat c = trouver(contratId);
            if (c.getStatut() == StatutContrat.RESILIE) {
                throw new ConflictException("Contrat résilié : pas d'état des lieux");
            }
            if (c.getKilometrageDepart() == null) {
                throw new ConflictException("Le véhicule n'est pas encore parti : rien à comparer");
            }
            List<PhotoAAnalyser> depart = aAnalyser(contratId, MomentEtatLieux.DEPART);
            List<PhotoAAnalyser> retour = aAnalyser(contratId, MomentEtatLieux.RETOUR);
            if (depart.isEmpty() || retour.isEmpty()) {
                throw new ConflictException("Il faut au moins une photo au départ et une au retour (départ : "
                        + depart.size() + ", retour : " + retour.size() + ")");
            }
            return List.of(depart, retour);
        });
        List<PhotoAAnalyser> depart = photos.get(0);
        List<PhotoAAnalyser> retour = photos.get(1);

        AnalyseDommages analyse;
        String erreur = null;
        try {
            analyse = analyseur.comparer(depart, retour);
        } catch (AnalyseImpossibleException e) {
            analyse = null;
            erreur = e.getMessage();
        }
        AnalyseDommages resultat = analyse;
        String messageErreur = erreur;

        return transaction.execute(statut -> {
            Contrat c = trouver(contratId);
            RapportEtatLieux r = rapportRepository.findByContratId(contratId).orElseGet(RapportEtatLieux::new);
            r.setContratId(contratId);
            r.setNombrePhotosDepart(depart.size());
            r.setNombrePhotosRetour(retour.size());
            r.setDateAnalyse(LocalDateTime.now());
            r.getDommages().clear();
            if (resultat == null) {
                r.setStatut(StatutEtatLieux.A_VERIFIER_MANUELLEMENT);
                r.setRemarque("Analyse automatique impossible (" + messageErreur + ") : l'agent fait l'état des lieux");
            } else {
                r.getDommages().addAll(chiffrer(resultat, retour.size(), props));
                r.setRemarque(tronquer(vide(resultat.remarque()), 1000));
                r.setStatut(resultat.photosComparables() ? null : StatutEtatLieux.A_VERIFIER_MANUELLEMENT);
                if (!resultat.photosComparables()) {
                    r.setRemarque(tronquer("Photos départ / retour impossibles à comparer (angles, netteté) : "
                            + "l'agent doit vérifier." + (r.getRemarque() == null ? "" : " " + r.getRemarque()), 1000));
                } else if (analyseur.aConfirmer()) {
                    r.setStatut(StatutEtatLieux.A_VERIFIER_MANUELLEMENT);
                    r.setRemarque(tronquer((r.getDommages().isEmpty()
                            ? "L'IA n'a vu aucun nouveau dommage : vérifiez les photos, puis validez."
                            : "Dommages remplis par l'IA : vérifiez-les, puis validez.")
                            + (r.getRemarque() == null ? "" : " " + r.getRemarque()), 1000));
                }
            }
            appliquer(r, c);
            rapportRepository.save(r);
            log.info("État des lieux du contrat {} : {} ({} dommage(s))", contratId, r.getStatut(), r.getDommages().size());
            return RapportEtatLieuxResponse.from(r, c.getCaution());
        });
    }

    @Transactional(readOnly = true)
    public RapportEtatLieuxResponse rapport(Long contratId) {
        Contrat c = trouver(contratId);
        return RapportEtatLieuxResponse.from(rapportExistant(contratId), c.getCaution());
    }

    /** Dommage constaté par l'agent lui-même, chiffré avec la même grille. */
    public RapportEtatLieuxResponse ajouterDommage(Long contratId, DommageRequest req) {
        Contrat c = trouver(contratId);
        RapportEtatLieux r = rapportOuNouveau(c);
        r.getDommages().add(new DommageConstate(req.type(), req.gravite(), vide(req.emplacement()),
                "Constaté par l'agent", null, props.tarif(req.gravite()).setScale(2, RoundingMode.HALF_UP), false));
        if (r.getStatut() != StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            r.setStatut(null); // recalculé par appliquer()
        }
        appliquer(r, c);
        rapportRepository.save(r);
        return RapportEtatLieuxResponse.from(r, c.getCaution());
    }

    /** L'agent termine un état des lieux « à vérifier » : les dommages non écartés sont retenus sur la caution. */
    public RapportEtatLieuxResponse valider(Long contratId) {
        Contrat c = trouver(contratId);
        RapportEtatLieux r = rapportOuNouveau(c);
        if (r.getStatut() == StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            r.setStatut(null);
            r.setRemarque("État des lieux validé par l'agent");
        }
        appliquer(r, c);
        rapportRepository.save(r);
        return RapportEtatLieuxResponse.from(r, c.getCaution());
    }

    private RapportEtatLieux rapportOuNouveau(Contrat c) {
        return rapportRepository.findByContratId(c.getIdContrat()).orElseGet(() -> {
            if (c.getStatut() == StatutContrat.RESILIE || c.getKilometrageDepart() == null) {
                throw new ConflictException("L'état des lieux se fait au retour du véhicule");
            }
            RapportEtatLieux r = new RapportEtatLieux();
            r.setContratId(c.getIdContrat());
            r.setNombrePhotosDepart((int) photoRepository.countByContratIdAndMoment(c.getIdContrat(), MomentEtatLieux.DEPART));
            r.setNombrePhotosRetour((int) photoRepository.countByContratIdAndMoment(c.getIdContrat(), MomentEtatLieux.RETOUR));
            r.setDateAnalyse(LocalDateTime.now());
            r.setStatut(StatutEtatLieux.A_VERIFIER_MANUELLEMENT);
            return r;
        });
    }

    /** L'agent corrige ce que l'IA a rempli : le prix suit la nouvelle gravité. */
    public RapportEtatLieuxResponse corrigerDommage(Long contratId, int numero, DommageRequest req) {
        Contrat c = trouver(contratId);
        RapportEtatLieux r = rapportExistant(contratId);
        if (r.getStatut() != StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            throw new ConflictException("L'état des lieux est déjà validé");
        }
        DommageConstate d = dommage(r, numero);
        d.setType(req.type());
        d.setGravite(req.gravite());
        d.setEmplacement(vide(req.emplacement()));
        d.setMontant(props.tarif(req.gravite()).setScale(2, RoundingMode.HALF_UP));
        return RapportEtatLieuxResponse.from(r, c.getCaution());
    }

    private static DommageConstate dommage(RapportEtatLieux r, int numero) {
        if (numero < 1 || numero > r.getDommages().size()) {
            throw new ResourceNotFoundException("Dommage n°" + numero + " introuvable (" + r.getDommages().size()
                    + " dommage(s) dans le rapport)");
        }
        return r.getDommages().get(numero - 1);
    }

    /** L'agent juge qu'un dommage signalé par l'IA n'en est pas un : il n'est plus facturé. */
    public RapportEtatLieuxResponse ecarterDommage(Long contratId, int numero) {
        Contrat c = trouver(contratId);
        RapportEtatLieux r = rapportExistant(contratId);
        dommage(r, numero).setEcarte(true);
        if (r.getStatut() != StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            r.setStatut(null); // recalculé par appliquer()
        }
        appliquer(r, c);
        return RapportEtatLieuxResponse.from(r, c.getCaution());
    }

    // =====================================================================
    // Calculs (static : testables sans base ni IA)
    // =====================================================================

    /** Dommages vus par l'IA → dommages chiffrés d'après la grille (prix fixe par gravité). */
    static List<DommageConstate> chiffrer(AnalyseDommages analyse, int nombrePhotosRetour, EtatDesLieuxProperties props) {
        List<DommageConstate> dommages = new ArrayList<>();
        if (analyse.nouveauxDommages() == null) {
            return dommages;
        }
        for (AnalyseDommages.DommageVu d : analyse.nouveauxDommages()) {
            if (d == null || d.type() == null || d.gravite() == null) {
                continue;
            }
            Integer photo = d.photoRetour() >= 1 && d.photoRetour() <= nombrePhotosRetour ? d.photoRetour() : null;
            dommages.add(new DommageConstate(d.type(), d.gravite(), tronquer(vide(d.emplacement()), 150),
                    tronquer(vide(d.description()), 500), photo, props.tarif(d.gravite()).setScale(2, RoundingMode.HALF_UP),
                    false));
        }
        return dommages;
    }

    /** Montants : total des dommages non écartés, partie payée par la caution, reste à payer. */
    record Montants(BigDecimal total, BigDecimal retenue, BigDecimal reste) {
    }

    static Montants calculer(List<DommageConstate> dommages, BigDecimal caution) {
        BigDecimal total = dommages.stream().filter(d -> !d.isEcarte()).map(DommageConstate::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal plafond = caution == null ? BigDecimal.ZERO : caution;
        BigDecimal retenue = total.min(plafond).setScale(2, RoundingMode.HALF_UP);
        return new Montants(total, retenue, total.subtract(retenue));
    }

    /**
     * Met à jour le rapport et le contrat. A_VERIFIER_MANUELLEMENT : aucune retenue automatique
     * (les dommages restent affichés avec leur prix, pour information).
     */
    private static void appliquer(RapportEtatLieux r, Contrat c) {
        Montants m = calculer(r.getDommages(), c.getCaution());
        if (r.getStatut() == StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            r.setMontantDommages(BigDecimal.ZERO.setScale(2));
            r.setRetenueCaution(BigDecimal.ZERO.setScale(2));
            r.setResteAPayer(BigDecimal.ZERO.setScale(2));
            c.setFraisDommages(null);
            c.setCautionRetenue(null);
            return;
        }
        r.setStatut(m.total().signum() > 0 ? StatutEtatLieux.DOMMAGES_DETECTES : StatutEtatLieux.AUCUN_DOMMAGE);
        r.setMontantDommages(m.total());
        r.setRetenueCaution(m.retenue());
        r.setResteAPayer(m.reste());
        c.setFraisDommages(m.total());
        c.setCautionRetenue(m.retenue());
    }

    // =====================================================================
    // Outils
    // =====================================================================

    private List<PhotoAAnalyser> aAnalyser(Long contratId, MomentEtatLieux moment) {
        return photoRepository.findByContratIdAndMomentOrderByIdPhotoAsc(contratId, moment).stream()
                .map(p -> new PhotoAAnalyser(p.getNomFichier(), p.getMediaType(), p.getContenu()))
                .toList();
    }

    /** Photos du départ : avant l'enregistrement du départ. Photos du retour : une fois le véhicule parti. */
    private static void exigerMomentOuvert(Contrat c, MomentEtatLieux moment) {
        if (c.getStatut() == StatutContrat.RESILIE) {
            throw new ConflictException("Contrat résilié : pas d'état des lieux");
        }
        if (moment == MomentEtatLieux.DEPART && c.getKilometrageDepart() != null) {
            throw new ConflictException("Le départ est déjà enregistré : les photos du départ ne peuvent plus changer");
        }
        if (moment == MomentEtatLieux.RETOUR && c.getKilometrageDepart() == null) {
            throw new ConflictException("Le véhicule n'est pas encore parti : prenez d'abord les photos du DEPART");
        }
    }

    private void verifierPhoto(PhotoRecue p) {
        if (p.contenu() == null || p.contenu().length == 0) {
            throw new BadRequestException("Photo vide : " + p.nom());
        }
        if (p.mediaType() == null || !FORMATS_ACCEPTES.contains(p.mediaType().toLowerCase())) {
            throw new BadRequestException("Format d'image non pris en charge : " + p.mediaType() + " ("
                    + p.nom() + ") — JPEG, PNG, WEBP ou GIF");
        }
        if (p.contenu().length > props.tailleMaxPhotoKo() * 1024L) {
            throw new BadRequestException("Photo trop lourde : " + p.nom() + " (" + p.contenu().length / 1024
                    + " Ko, maximum " + props.tailleMaxPhotoKo() + " Ko)");
        }
    }

    private RapportEtatLieux rapportExistant(Long contratId) {
        return rapportRepository.findByContratId(contratId).orElseThrow(() -> new ResourceNotFoundException(
                "Pas encore d'état des lieux pour le contrat " + contratId
                        + " (POST /api/reservations/contrats/" + contratId + "/etat-des-lieux/analyse)"));
    }

    private Contrat trouver(Long id) {
        return contratRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Contrat introuvable : " + id));
    }

    private static String nomFichier(String nom) {
        String n = vide(nom);
        return n == null ? "photo" : tronquer(n.replaceAll("[\\r\\n]", " "), 150);
    }

    private static String libelle(MomentEtatLieux moment) {
        return moment == MomentEtatLieux.DEPART ? "départ" : "retour";
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
