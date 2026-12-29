package com.driveaway.reservation.service;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Règles fixes appliquées au récit d'un accident (fonctions pures, testées sans IA) : vraie date de « hier »
 * ou « lundi », blessés, voiture qui roule encore, et contrôle que l'IA n'a rien inventé.
 */
final class RecitAccident {

    private static final List<String> MOIS = List.of("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet",
            "aout", "septembre", "octobre", "novembre", "decembre");
    private static final List<String> JOURS = List.of("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi",
            "dimanche");
    private static final List<String> NOMBRES = List.of("zero", "un", "deux", "trois", "quatre", "cinq", "six", "sept",
            "huit", "neuf", "dix");

    private static final Pattern ANNEE_MOIS_JOUR = Pattern.compile("\\b(\\d{4})[/. ](\\d{1,2})[/. ](\\d{1,2})\\b");
    private static final Pattern JOUR_MOIS_ANNEE = Pattern.compile("\\b(\\d{1,2})[/. ](\\d{1,2})[/. ](\\d{4})\\b");
    private static final Pattern JOUR_MOIS = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})\\b");
    private static final Pattern JOUR_NOM_MOIS = Pattern.compile(
            "\\b(\\d{1,2})(?:er)? (" + String.join("|", MOIS) + ")\\b(?: (\\d{4})\\b)?");
    private static final Pattern IL_Y_A = Pattern.compile(
            "\\bil y a (\\d{1,3}|" + String.join("|", NOMBRES) + "|une) (jour|semaine)s?\\b");
    private static final Pattern AUJOURDHUI = Pattern.compile(
            "\\b(aujourd hui|ce matin|ce midi|cet apres midi|ce soir|cette nuit|tout a l heure|a l instant)\\b");
    private static final Pattern NOM_JOUR = Pattern.compile("\\b(" + String.join("|", JOURS) + ")\\b");

    private static final Pattern SANS_BLESSE = Pattern.compile(
            "\\b(?:pas|aucune?|sans|ni|zero|0|personne n)\\b[^.,;!?]{0,20}?\\bbless\\w*|\\bpas (?:de )?mal\\b"
                    + "|\\btout le monde va bien\\b|\\bplus de peur que de mal\\b");
    private static final Pattern BLESSE = Pattern.compile("\\bbless\\w*|\\bmal (?:au|aux|a la|a l|partout)\\b"
            + "|\\bhopital\\b|\\bambulance\\b|\\bsamu\\b|\\bfractur\\w*|\\bsaign\\w*|\\binconscient\\w*");
    private static final Pattern NE_ROULE_PLUS = Pattern.compile("\\b(?:demarre|roule|avance) (?:plus|pas)\\b"
            + "|\\bpeu[tx] (?:plus|pas) rouler\\b|\\bremorqu\\w*|\\bdepann\\w*|\\bimmobilis\\w*");
    private static final Pattern ROULE = Pattern.compile("\\b(?:roule|demarre) (?:encore|toujours|bien|normalement)\\b"
            + "|\\bpeu[tx] (?:encore |toujours )?rouler\\b");

    private RecitAccident() {
    }

    /** Date la plus précise trouvée dans le texte, ou null. Sans année : la dernière date déjà passée. */
    static LocalDate date(String texte, LocalDate aujourdhui) {
        String t = normaliser(texte);
        try {
            Matcher m = ANNEE_MOIS_JOUR.matcher(t);
            if (m.find()) {
                return LocalDate.of(entier(m, 1), entier(m, 2), entier(m, 3));
            }
            m = JOUR_MOIS_ANNEE.matcher(t);
            if (m.find()) {
                return LocalDate.of(entier(m, 3), entier(m, 2), entier(m, 1));
            }
            m = JOUR_NOM_MOIS.matcher(t);
            if (m.find()) {
                int mois = MOIS.indexOf(m.group(2)) + 1;
                return m.group(3) != null ? LocalDate.of(entier(m, 3), mois, entier(m, 1))
                        : dernierePassee(entier(m, 1), mois, aujourdhui);
            }
            m = JOUR_MOIS.matcher(t);
            if (m.find()) {
                return dernierePassee(entier(m, 1), entier(m, 2), aujourdhui);
            }
        } catch (DateTimeException e) {
            return null;   // « 31/02 » : le client précisera
        }
        Matcher m = IL_Y_A.matcher(t);
        if (m.find()) {
            String n = m.group(1);
            int nombre = n.equals("une") ? 1 : NOMBRES.contains(n) ? NOMBRES.indexOf(n) : Integer.parseInt(n);
            return aujourdhui.minusDays(m.group(2).equals("semaine") ? 7L * nombre : nombre);
        }
        if (t.matches(".*\\bavant hier\\b.*")) {
            return aujourdhui.minusDays(2);
        }
        if (t.matches(".*\\bhier\\b.*")) {
            return aujourdhui.minusDays(1);
        }
        if (AUJOURDHUI.matcher(t).find()) {
            return aujourdhui;
        }
        m = NOM_JOUR.matcher(t);
        return m.find() ? aujourdhui.with(TemporalAdjusters.previous(DayOfWeek.of(JOURS.indexOf(m.group(1)) + 1))) : null;
    }

    /** true : au moins un blessé ; false : le récit dit qu'il n'y en a pas ; null : pas dit, il faut demander. */
    static Boolean blesses(String recit) {
        String t = normaliser(recit);
        Matcher sans = SANS_BLESSE.matcher(t);
        if (BLESSE.matcher(sans.replaceAll(" ")).find()) {
            return true;
        }
        return sans.reset().find() ? false : null;
    }

    /** true : la voiture roule encore ; false : elle est immobilisée ; null : pas dit. */
    static Boolean roulable(String recit) {
        String t = normaliser(recit);
        if (NE_ROULE_PLUS.matcher(t).find()) {
            return false;
        }
        return ROULE.matcher(t).find() ? true : null;
    }

    /** L'extrait est vraiment écrit dans le récit, mot pour mot (sans tenir compte des accents). */
    static boolean contient(String recit, String extrait) {
        String e = mots(extrait);
        return !e.isEmpty() && (" " + mots(recit) + " ").contains(" " + e + " ");
    }

    /** Tous les mots importants du dégât sont dans le récit, même si l'IA a changé leur ordre. */
    static boolean contientMots(String recit, String degat) {
        List<String> ecrits = Arrays.asList(mots(recit).split(" "));
        List<String> importants = Arrays.stream(mots(degat).split(" ")).filter(m -> m.length() > 3).toList();
        return !importants.isEmpty() && ecrits.containsAll(importants);
    }

    private static LocalDate dernierePassee(int jour, int mois, LocalDate aujourdhui) {
        LocalDate d = LocalDate.of(aujourdhui.getYear(), mois, jour);
        return d.isAfter(aujourdhui) ? d.minusYears(1) : d;
    }

    private static int entier(Matcher m, int groupe) {
        return Integer.parseInt(m.group(groupe));
    }

    private static String mots(String s) {
        return normaliser(s).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Minuscules, sans accents, apostrophes et tirets remplacés par des espaces. */
    private static String normaliser(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("['’\\-\\s]+", " ").trim();
    }
}
