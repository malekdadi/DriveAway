package com.driveaway.reservation.ia;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * Superpose la photo du départ sur celle du retour, même si le cadrage ou la taille diffère un peu
 * (photo prise un pas plus loin, capture d'écran…). Sans cela, toute l'image semblerait avoir changé.
 */
final class Recalage {

    private static final int LARGEUR_GROSSIERE = 96;
    private static final int LARGEUR_FINE = 384;
    private static final double RECOUVREMENT_MINIMUM = 0.7;

    /**
     * Photo du départ redessinée dans le cadre de la photo du retour.
     * x0..y1 : partie de ce cadre réellement couverte par la photo du départ (0 à 1).
     */
    record Vue(BufferedImage image, double x0, double y0, double x1, double y1) {
    }

    /** Point (x, y) du retour → point (echelle * x + dx, echelle * y + dy) du départ ; unité : largeur de l'image. */
    private record Position(double echelle, double dx, double dy) {
    }

    private Recalage() {
    }

    static Vue superposer(BufferedImage avant, BufferedImage apres) {
        Position p = affiner(avant, apres, chercher(avant, apres));
        int l = apres.getWidth();
        int h = apres.getHeight();
        BufferedImage image = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        double k = (double) l / avant.getWidth() / p.echelle();
        AffineTransform t = new AffineTransform(k, 0, 0, k, -p.dx() * l / p.echelle(), -p.dy() * l / p.echelle());
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(avant, t, null);
        g.dispose();
        double hautAvant = (double) avant.getHeight() / avant.getWidth();
        double hautApres = (double) h / l;
        return new Vue(image, Math.max(0, -p.dx() / p.echelle()), Math.max(0, -p.dy() / p.echelle() / hautApres),
                Math.min(1, (1 - p.dx()) / p.echelle()), Math.min(1, (hautAvant - p.dy()) / p.echelle() / hautApres));
    }

    /** Bandes noires autour de l'image (capture d'écran) : elles ne font pas partie de la photo. */
    static BufferedImage sansBordNoir(BufferedImage image) {
        int l = image.getWidth();
        int h = image.getHeight();
        int x0 = 0, y0 = 0, x1 = l, y1 = h;
        while (y0 < h / 5 && noire(image, 0, y0, l, 1)) {
            y0++;
        }
        while (y1 > h - h / 5 && noire(image, 0, y1 - 1, l, 1)) {
            y1--;
        }
        while (x0 < l / 5 && noire(image, x0, 0, 1, h)) {
            x0++;
        }
        while (x1 > l - l / 5 && noire(image, x1 - 1, 0, 1, h)) {
            x1--;
        }
        return image.getSubimage(x0, y0, x1 - x0, y1 - y0);
    }

    private static boolean noire(BufferedImage image, int x, int y, int l, int h) {
        int sombres = 0;
        for (int j = y; j < y + h; j++) {
            for (int i = x; i < x + l; i++) {
                int c = image.getRGB(i, j);
                if ((c >> 16 & 255) < 45 && (c >> 8 & 255) < 45 && (c & 255) < 45) {
                    sombres++;
                }
            }
        }
        return sombres >= 0.95 * l * h;
    }

    /** Essai de toutes les positions plausibles sur de petites images. */
    private static Position chercher(BufferedImage avant, BufferedImage apres) {
        Gris a = Gris.de(avant, LARGEUR_GROSSIERE);
        Gris b = Gris.de(apres, LARGEUR_GROSSIERE);
        Position meilleure = new Position(1, 0, 0);
        double score = ressemblance(a, b, meilleure, 2);
        for (double e = 0.8; e <= 1.25; e += 0.025) {
            for (int dy = -16; dy <= 16; dy++) {
                for (int dx = -16; dx <= 16; dx++) {
                    Position p = new Position(e, (double) dx / LARGEUR_GROSSIERE, (double) dy / LARGEUR_GROSSIERE);
                    double s = ressemblance(a, b, p, 2);
                    if (s > score) {
                        score = s;
                        meilleure = p;
                    }
                }
            }
        }
        return meilleure;
    }

    /** Petits pas de plus en plus fins autour de la position trouvée. */
    private static Position affiner(BufferedImage avant, BufferedImage apres, Position depart) {
        Gris a = Gris.de(avant, LARGEUR_FINE);
        Gris b = Gris.de(apres, LARGEUR_FINE);
        Position p = depart;
        double score = ressemblance(a, b, p, 2);
        double pas = 4.0 / LARGEUR_FINE;
        while (pas > 0.1 / LARGEUR_FINE) {
            Position mieux = null;
            for (int e = -1; e <= 1; e++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        // L'échelle change autour du centre de l'image
                        Position q = new Position(p.echelle() + e * pas, p.dx() + dx * pas - e * pas / 2,
                                p.dy() + dy * pas - e * pas / 2 * b.h / b.l);
                        double s = ressemblance(a, b, q, 2);
                        if (s > score + 1e-9) {
                            score = s;
                            mieux = q;
                        }
                    }
                }
            }
            if (mieux == null) {
                pas /= 2;
            } else {
                p = mieux;
            }
        }
        return p;
    }

    /** Corrélation (-1 à 1) entre les deux images : insensible à la luminosité et au contraste. */
    private static double ressemblance(Gris a, Gris b, Position p, int saut) {
        double sa = 0, sb = 0, saa = 0, sbb = 0, sab = 0;
        int n = 0;
        int points = 0;
        for (int y = 0; y < b.h; y += saut) {
            double ya = p.echelle() * y + p.dy() * a.l;
            for (int x = 0; x < b.l; x += saut) {
                points++;
                double xa = p.echelle() * x + p.dx() * a.l;
                if (xa < 0 || ya < 0 || xa >= a.l - 1 || ya >= a.h - 1) {
                    continue;
                }
                int ix = (int) xa;
                int iy = (int) ya;
                double fx = xa - ix;
                double fy = ya - iy;
                int o = iy * a.l + ix;
                double va = (a.v[o] * (1 - fx) + a.v[o + 1] * fx) * (1 - fy)
                        + (a.v[o + a.l] * (1 - fx) + a.v[o + a.l + 1] * fx) * fy;
                double vb = b.v[y * b.l + x];
                sa += va;
                sb += vb;
                saa += va * va;
                sbb += vb * vb;
                sab += va * vb;
                n++;
            }
        }
        if (n < RECOUVREMENT_MINIMUM * points) {
            return -1;
        }
        double variances = (saa - sa * sa / n) * (sbb - sb * sb / n);
        return variances <= 1e-6 ? -1 : (sab - sa * sb / n) / Math.sqrt(variances);
    }

    private record Gris(double[] v, int l, int h) {
        static Gris de(BufferedImage image, int largeur) {
            int h = Math.max(2, (int) Math.round((double) largeur * image.getHeight() / image.getWidth()));
            return new Gris(ZonesModifiees.gris(image, largeur, h), largeur, h);
        }
    }
}
