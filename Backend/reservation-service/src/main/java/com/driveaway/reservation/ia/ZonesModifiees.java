package com.driveaway.reservation.ia;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Repère, par calcul, les endroits qui ont changé entre deux photos prises du même point de vue.
 * La luminosité générale est compensée et les deux photos sont d'abord superposées ({@link Recalage}).
 */
final class ZonesModifiees {

    private static final int LARGEUR = 384;
    private static final int DECALAGE = 2;
    private static final double ECART_VISIBLE = 22;
    private static final int RAYON_REGROUPEMENT = 6;
    private static final int PIXELS_MINIMUM = 40;
    private static final int ZONES_MAXIMUM = 6;
    /** Bande ignorée au bord de la partie commune aux deux photos (part de l'image). */
    private static final double BORD = 0.015;

    /** Zone en proportion de l'image (0 à 1). */
    record Zone(double x0, double y0, double x1, double y1, int pixels) {
    }

    /** @param part part de l'image qui a changé (0 à 1) : très grande si l'angle ou la voiture est différent
     *  @param avant photo du départ dans le même cadre que celle du retour : les zones valent pour les deux */
    record Resultat(double part, List<Zone> zones, BufferedImage avant) {
    }

    private ZonesModifiees() {
    }

    static Resultat chercher(BufferedImage avant, BufferedImage apres) {
        double formeAvant = (double) avant.getHeight() / avant.getWidth();
        double formeApres = (double) apres.getHeight() / apres.getWidth();
        if (Math.abs(formeAvant - formeApres) > 0.2) {
            return new Resultat(1, List.of(), avant);
        }
        Recalage.Vue vue = Recalage.superposer(avant, apres);
        int l = LARGEUR;
        int h = Math.max(1, (int) Math.round(l * formeApres));
        double[] a = gris(vue.image(), l, h);
        double[] b = gris(apres, l, h);
        boolean[] commun = new boolean[l * h];
        int communs = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < l; x++) {
                double px = (x + 0.5) / l;
                double py = (y + 0.5) / h;
                if (px > vue.x0() + BORD && px < vue.x1() - BORD && py > vue.y0() + BORD && py < vue.y1() - BORD) {
                    commun[y * l + x] = true;
                    communs++;
                }
            }
        }
        aligner(b, a, commun);

        boolean[] change = new boolean[l * h];
        int total = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < l; x++) {
                if (!commun[y * l + x]) {
                    continue;
                }
                double ecart = Double.MAX_VALUE;
                for (int dy = -DECALAGE; dy <= DECALAGE; dy++) {
                    for (int dx = -DECALAGE; dx <= DECALAGE; dx++) {
                        int v = borne(y + dy, h) * l + borne(x + dx, l);
                        ecart = Math.min(ecart, Math.abs(a[v] - b[y * l + x]));
                    }
                }
                if (ecart > ECART_VISIBLE) {
                    change[y * l + x] = true;
                    total++;
                }
            }
        }
        return new Resultat((double) total / Math.max(1, communs), regrouper(change, l, h), vue.image());
    }

    /** Les pixels modifiés proches les uns des autres forment une seule zone ; les points isolés sont ignorés. */
    private static List<Zone> regrouper(boolean[] change, int l, int h) {
        List<Zone> zones = new ArrayList<>();
        boolean[] vu = new boolean[change.length];
        for (int depart = 0; depart < change.length; depart++) {
            if (!change[depart] || vu[depart]) {
                continue;
            }
            int x0 = l, y0 = h, x1 = 0, y1 = 0, n = 0;
            Deque<Integer> pile = new ArrayDeque<>(List.of(depart));
            vu[depart] = true;
            while (!pile.isEmpty()) {
                int p = pile.pop();
                int x = p % l;
                int y = p / l;
                n++;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                int r = 2 * RAYON_REGROUPEMENT;
                for (int vy = Math.max(0, y - r); vy <= Math.min(h - 1, y + r); vy++) {
                    for (int vx = Math.max(0, x - r); vx <= Math.min(l - 1, x + r); vx++) {
                        int v = vy * l + vx;
                        if (change[v] && !vu[v]) {
                            vu[v] = true;
                            pile.push(v);
                        }
                    }
                }
            }
            if (n >= PIXELS_MINIMUM) {
                zones.add(new Zone((double) x0 / l, (double) y0 / h, (x1 + 1.0) / l, (y1 + 1.0) / h, n));
            }
        }
        return zones.stream().sorted(Comparator.comparingInt(Zone::pixels).reversed()).limit(ZONES_MAXIMUM).toList();
    }

    /** Même luminosité moyenne et même contraste que la référence : une photo plus claire n'est pas un dommage. */
    private static void aligner(double[] image, double[] reference, boolean[] commun) {
        double[] i = moyenneEtEcart(image, commun);
        double[] r = moyenneEtEcart(reference, commun);
        for (int p = 0; p < image.length; p++) {
            image[p] = (image[p] - i[0]) / Math.max(i[1], 1) * r[1] + r[0];
        }
    }

    private static double[] moyenneEtEcart(double[] v, boolean[] commun) {
        double somme = 0;
        double carres = 0;
        int n = 0;
        for (int p = 0; p < v.length; p++) {
            if (commun[p]) {
                somme += v[p];
                carres += v[p] * v[p];
                n++;
            }
        }
        n = Math.max(1, n);
        double moyenne = somme / n;
        return new double[]{moyenne, Math.sqrt(Math.max(0, carres / n - moyenne * moyenne))};
    }

    /** Niveaux de gris, réduits puis légèrement floutés (bruit de l'appareil, compression). */
    static double[] gris(BufferedImage image, int l, int h) {
        BufferedImage petite = redimensionner(image, l, h);
        double[] g = new double[l * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < l; x++) {
                int c = petite.getRGB(x, y);
                g[y * l + x] = 0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255);
            }
        }
        double[] flou = new double[g.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < l; x++) {
                double s = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        s += g[borne(y + dy, h) * l + borne(x + dx, l)];
                    }
                }
                flou[y * l + x] = s / 9;
            }
        }
        return flou;
    }

    /** Réduction par moitiés successives : sans cela, une rayure fine peut disparaître entre deux pixels. */
    static BufferedImage redimensionner(BufferedImage image, int l, int h) {
        BufferedImage courante = image;
        while (courante.getWidth() > 2 * l && courante.getHeight() > 2 * h) {
            courante = dessiner(courante, courante.getWidth() / 2, courante.getHeight() / 2);
        }
        return dessiner(courante, l, h);
    }

    private static BufferedImage dessiner(BufferedImage image, int l, int h) {
        BufferedImage r = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, l, h, null);
        g.dispose();
        return r;
    }

    private static int borne(int v, int max) {
        return Math.max(0, Math.min(max - 1, v));
    }
}
