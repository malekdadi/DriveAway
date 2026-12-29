package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaProperties;
import com.driveaway.reservation.ia.AnalyseDommages.DommageVu;
import com.driveaway.reservation.ia.ZonesModifiees.Zone;
import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * État des lieux avec l'IA gratuite installée sur le serveur.
 * <ol>
 *   <li>{@link ZonesModifiees} repère par calcul les endroits qui ont changé entre le départ et le retour.</li>
 *   <li>L'IA regarde chaque zone de près : quel dommage, sur quelle pièce ? (questions courtes en anglais :
 *       ce petit modèle y répond nettement mieux)</li>
 *   <li>La gravité découle du type de dommage, avec une règle fixe.</li>
 * </ol>
 * Demande des photos prises du même point de vue. Le résultat est une proposition : l'agent la confirme.
 */
@Component
@ConditionalOnProperty(name = "driveaway.ia.comparaison-photos", havingValue = "locale", matchIfMissing = true)
public class OllamaAnalyseurDommages implements AnalyseurDommages {

    /** Au-delà, ce n'est plus un dommage : angle différent ou autre voiture. */
    private static final double PART_MAXIMUM = 0.12;

    static final String QUESTION_DOMMAGE = "Close-up of a damaged car body. Is the damage a SCRATCH (thin lines), "
            + "a DENT (rounded dark hollow) or BROKEN GLASS? One word.";
    static final String QUESTION_PIECE = "Which car part is at the exact center of this image? One word: hood, door, "
            + "fender, bumper, roof, window, headlight, wheel.";

    private final IaProperties props;
    private final OllamaClient ia;

    public OllamaAnalyseurDommages(IaProperties props, OllamaClient ia) {
        this.props = props;
        this.ia = ia;
    }

    @Override
    public boolean aConfirmer() {
        return true;
    }

    @Override
    public AnalyseDommages comparer(List<PhotoAAnalyser> depart, List<PhotoAAnalyser> retour) {
        if (!props.active()) {
            throw new AnalyseImpossibleException("Analyse par IA désactivée (driveaway.ia.active=false)");
        }
        List<BufferedImage> avant = depart.stream().map(OllamaAnalyseurDommages::image).toList();
        List<DommageVu> dommages = new ArrayList<>();
        List<Integer> sansVue = new ArrayList<>();
        try {
            for (int i = 0; i < retour.size(); i++) {
                BufferedImage apres = image(retour.get(i));
                // La photo du départ la plus ressemblante est la même vue de la voiture
                BufferedImage reference = null;
                ZonesModifiees.Resultat resultat = null;
                for (BufferedImage a : avant) {
                    ZonesModifiees.Resultat r = ZonesModifiees.chercher(a, apres);
                    if (resultat == null || r.part() < resultat.part()) {
                        resultat = r;
                        reference = a;
                    }
                }
                if (resultat == null || resultat.part() > PART_MAXIMUM) {
                    sansVue.add(i + 1);
                    continue;
                }
                for (Zone z : resultat.zones()) {
                    dommages.add(decrire(z, reference, apres, i + 1));
                }
            }
        } catch (OllamaClient.IaLocaleIndisponibleException e) {
            throw new AnalyseImpossibleException(e.getMessage(), e);
        }
        String remarque = sansVue.isEmpty() ? "" : "Photo(s) de retour " + sansVue
                + " : pas de photo de départ prise du même endroit.";
        return new AnalyseDommages(sansVue.size() < retour.size(), dommages, remarque);
    }

    private DommageVu decrire(Zone z, BufferedImage avant, BufferedImage apres, int photo) {
        String piece = ia.demander(null, QUESTION_PIECE, List.of(gros(avant, z, 3.2)), null, 20);
        String dommage = ia.demander(null, QUESTION_DOMMAGE, List.of(gros(apres, z, 1.6)), null, 20);
        TypeDommage type = type(dommage, piece);
        return new DommageVu(type, gravite(type), piece(piece), "Changement repéré entre les deux photos", photo);
    }

    static TypeDommage type(String dommage, String piece) {
        String d = dommage.toLowerCase(Locale.ROOT);
        String p = piece.toLowerCase(Locale.ROOT);
        if (p.contains("wheel")) {
            return TypeDommage.JANTE;
        }
        if (p.contains("headlight")) {
            return TypeDommage.PHARE;
        }
        if (p.contains("window") || p.contains("windshield")) {
            return TypeDommage.VITRE;   // un trait sur une vitre est une fissure, pas une rayure de peinture
        }
        if (d.contains("scratch")) {
            return TypeDommage.RAYURE;
        }
        if (d.contains("dent")) {
            return TypeDommage.BOSSE;
        }
        return d.contains("glass") ? TypeDommage.VITRE : TypeDommage.AUTRE;
    }

    /** Même grille que celle donnée aux agents : rayure légère, tôle ou pièce simple moyenne, vitre grave. */
    static GraviteDommage gravite(TypeDommage type) {
        return switch (type) {
            case BOSSE, JANTE, PHARE, RETROVISEUR -> GraviteDommage.MOYENNE;
            case VITRE, PNEU -> GraviteDommage.GRAVE;
            default -> GraviteDommage.LEGERE;
        };
    }

    static String piece(String reponse) {
        String r = reponse.toLowerCase(Locale.ROOT);
        String[][] noms = {{"hood", "Capot"}, {"door", "Portière"}, {"fender", "Aile"}, {"bumper", "Pare-chocs"},
                {"roof", "Toit"}, {"window", "Vitre"}, {"windshield", "Pare-brise"}, {"headlight", "Phare"},
                {"wheel", "Roue"}};
        for (String[] n : noms) {
            if (r.contains(n[0])) {
                return n[1];
            }
        }
        return "Emplacement à préciser";
    }

    /** Carré autour de la zone, agrandi : l'IA voit mieux un détail en gros plan. */
    private static byte[] gros(BufferedImage image, Zone z, double marge) {
        int l = image.getWidth();
        int h = image.getHeight();
        double rayon = Math.max(Math.max((z.x1() - z.x0()) * l, (z.y1() - z.y0()) * h), l * 0.08) * marge / 2;
        double cx = (z.x0() + z.x1()) / 2 * l;
        double cy = (z.y0() + z.y1()) / 2 * h;
        int x0 = (int) Math.max(0, cx - rayon);
        int y0 = (int) Math.max(0, cy - rayon);
        int x1 = (int) Math.min(l, cx + rayon);
        int y1 = (int) Math.min(h, cy + rayon);
        BufferedImage coupe = image.getSubimage(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
        double k = 448.0 / Math.max(coupe.getWidth(), coupe.getHeight());
        BufferedImage grande = ZonesModifiees.redimensionner(coupe, Math.max(1, (int) Math.round(coupe.getWidth() * k)),
                Math.max(1, (int) Math.round(coupe.getHeight() * k)));
        try (ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            ImageIO.write(grande, "png", sortie);
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new AnalyseImpossibleException("Photo impossible à préparer", e);
        }
    }

    private static BufferedImage image(PhotoAAnalyser p) {
        try {
            BufferedImage i = ImageIO.read(new ByteArrayInputStream(p.contenu()));
            if (i != null) {
                return i;
            }
        } catch (IOException e) {
            throw new AnalyseImpossibleException("Photo illisible : " + p.nom(), e);
        }
        throw new AnalyseImpossibleException("Format non pris en charge par l'IA locale : " + p.nom());
    }
}
