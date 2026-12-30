package com.driveaway.reservation.service;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.CouleurObjet;
import com.driveaway.reservation.model.ObjetPerdu;
import com.driveaway.reservation.model.ObjetTrouve;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Règles fixes des objets oubliés (fonctions pures, testées sans IA) : mots simples, couleur et comparaison. */
final class ComparaisonObjets {

    /** Mots sans ambiguïté, au singulier : la petite IA range par exemple « parapluie » dans les sacs. */
    private static final Map<String, CategorieObjet> OBJETS = new HashMap<>();
    private static final Map<String, CouleurObjet> COULEURS = new HashMap<>();
    /** Mots qui ne décrivent pas l'objet. */
    private static final Set<String> VIDES = Set.of("dans", "avec", "sous", "voiture", "siege", "coffre", "boite",
            "avant", "arriere", "banquette", "oublie", "oubliee", "laisse", "laissee", "perdu", "perdue", "trouve",
            "trouvee", "objet", "truc", "chose", "petit", "petite", "grand", "grande", "notre", "votre", "pour",
            "agence", "location", "couleur", "marque", "hier", "bonjour", "merci", "cote", "gauche", "droite");

    static {
        objets(CategorieObjet.LUNETTES, "lunette", "solaire");
        objets(CategorieObjet.TELEPHONE, "telephone", "smartphone", "iphone", "gsm", "samsung", "galaxy", "xiaomi");
        objets(CategorieObjet.CLES, "cle", "clef", "trousseau", "telecommande");
        objets(CategorieObjet.PORTEFEUILLE, "portefeuille", "portemonnaie", "portecarte");
        objets(CategorieObjet.SAC, "sac", "valise", "cartable", "sacoche", "pochette", "bagage");
        objets(CategorieObjet.VETEMENT, "veste", "manteau", "pull", "echarpe", "casquette", "chaussure", "blouson");
        objets(CategorieObjet.BIJOU, "montre", "bague", "collier", "bracelet", "rolex");
        objets(CategorieObjet.DOCUMENT, "passeport", "livre", "cahier", "dossier", "carte");
        objets(CategorieObjet.ELECTRONIQUE, "ordinateur", "tablette", "chargeur", "ecouteur", "airpod", "laptop", "ipad", "cable");
        objets(CategorieObjet.ENFANT, "doudou", "jouet", "biberon", "poussette");
        objets(CategorieObjet.AUTRE, "parapluie", "bouteille", "gourde", "thermos");
        couleurs(CouleurObjet.NOIR, "noir", "noire");
        couleurs(CouleurObjet.BLANC, "blanc", "blanche");
        couleurs(CouleurObjet.GRIS, "gris", "grise", "argente", "argentee");
        couleurs(CouleurObjet.ROUGE, "rouge", "bordeaux");
        couleurs(CouleurObjet.BLEU, "bleu", "bleue");
        couleurs(CouleurObjet.VERT, "vert", "verte");
        couleurs(CouleurObjet.JAUNE, "jaune", "dore", "doree");
        couleurs(CouleurObjet.MARRON, "marron", "brun", "brune", "beige");
        couleurs(CouleurObjet.ROSE, "rose", "violet", "violette", "mauve");
        couleurs(CouleurObjet.ORANGE, "orange");
    }

    private ComparaisonObjets() {
    }

    /** Premier objet nommé clairement (« sac avec mon ordinateur » : SAC), ou null : c'est à l'IA de classer. */
    static CategorieObjet categorie(String description) {
        return mots(description).stream().map(OBJETS::get).filter(c -> c != null).findFirst().orElse(null);
    }

    /** Couleur écrite, ou null s'il n'y en a pas ou s'il y en a plusieurs (« lunettes noires, étui rouge »). */
    static CouleurObjet couleur(String description) {
        EnumSet<CouleurObjet> vues = EnumSet.noneOf(CouleurObjet.class);
        for (String mot : mots(description)) {
            if (COULEURS.containsKey(mot)) {
                vues.add(COULEURS.get(mot));
            }
        }
        return vues.size() == 1 ? vues.iterator().next() : null;
    }

    /**
     * L'objet trouvé peut être celui du client : même voiture, trouvé après son départ, même type et pas de couleur
     * différente. Le type AUTRE ne dit rien : il faut en plus un mot commun (« parapluie »).
     */
    static boolean correspond(ObjetPerdu perdu, ObjetTrouve trouve) {
        LocalDate depart = perdu.getContrat().getDateDebutEffective();
        return perdu.getObjetRendu() == null && trouve.getDateRemise() == null
                && !perdu.getEcartes().contains(trouve.getIdObjetTrouve())
                && perdu.getVehiculeId().equals(trouve.getVehiculeId())
                && (depart == null || !trouve.getDateTrouve().isBefore(depart))
                && perdu.getCategorie() == trouve.getCategorie()
                && (perdu.getCouleur() == null || trouve.getCouleur() == null
                    || perdu.getCouleur() == trouve.getCouleur())
                && (perdu.getCategorie() != CategorieObjet.AUTRE
                    || motCommun(perdu.getDescription(), trouve.getDescription()));
    }

    private static boolean motCommun(String a, String b) {
        Set<String> communs = new HashSet<>(mots(a));
        communs.retainAll(mots(b));
        return communs.stream().anyMatch(m -> m.length() >= 4 && !VIDES.contains(m) && !COULEURS.containsKey(m));
    }

    /** Mots en minuscules, sans accents ni « s » final (sauf « gris »). */
    private static List<String> mots(String texte) {
        String t = Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("porte[- ]?monnaie", "portemonnaie").replaceAll("porte[- ]?cle(f?s?)\\b", "portecle$1");
        return Arrays.stream(t.split("[^\\p{L}\\p{N}]+")).filter(m -> !m.isEmpty())
                .map(m -> m.length() > 3 && m.endsWith("s") && !m.equals("gris") && !m.equals("thermos")
                        ? m.substring(0, m.length() - 1) : m).toList();
    }

    private static void objets(CategorieObjet categorie, String... mots) {
        Arrays.stream(mots).forEach(m -> OBJETS.put(m, categorie));
    }

    private static void couleurs(CouleurObjet couleur, String... mots) {
        Arrays.stream(mots).forEach(m -> COULEURS.put(m, couleur));
    }
}
