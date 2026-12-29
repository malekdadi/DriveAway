package com.driveaway.reservation.ia;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * Mesure la netteté d'une photo de document. Sur une photo floue, le petit modèle local ne dit pas « illisible » :
 * il invente un document complet. Ce contrôle est donc fait par calcul, avant l'IA.
 */
public final class NettetePhoto {

    private static final int LARGEUR = 1000;
    /** Texte net : contraste supérieur à 100 entre deux pixels voisins. Photo floue : moins de 20. */
    static final int CONTRASTE_MINIMUM = 40;

    private NettetePhoto() {
    }

    /** Format que Java ne sait pas ouvrir (WEBP) : pas de contrôle, la photo est acceptée. */
    public static boolean estFloue(byte[] image) {
        try {
            BufferedImage photo = ImageIO.read(new ByteArrayInputStream(image));
            return photo != null && contraste(photo) < CONTRASTE_MINIMUM;
        } catch (IOException e) {
            return false;
        }
    }

    /** Écart de gris dépassé par 0,5 % des pixels voisins : les bords des lettres. */
    static int contraste(BufferedImage photo) {
        int l = Math.min(LARGEUR, photo.getWidth());
        int h = Math.max(1, photo.getHeight() * l / photo.getWidth());
        BufferedImage gris = new BufferedImage(l, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gris.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(photo, 0, 0, l, h, null);
        g.dispose();
        int[] histogramme = new int[256];
        var points = gris.getRaster();
        for (int y = 0; y < h; y++) {
            for (int x = 1; x < l; x++) {
                histogramme[Math.abs(points.getSample(x, y, 0) - points.getSample(x - 1, y, 0))]++;
            }
        }
        long reste = Math.max(1, (long) l * h / 200);
        for (int ecart = 255; ecart > 0; ecart--) {
            reste -= histogramme[ecart];
            if (reste <= 0) {
                return ecart;
            }
        }
        return 0;
    }
}
