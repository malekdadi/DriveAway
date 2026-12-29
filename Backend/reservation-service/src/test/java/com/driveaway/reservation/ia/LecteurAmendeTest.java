package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaProperties;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Netteté de la photo et lecture du PV, IA simulée. */
public class LecteurAmendeTest {

    /** Document avec du texte, net ou flou. */
    public static byte[] document(boolean flou) throws Exception {
        BufferedImage im = new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 500);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30));
        for (int i = 1; i <= 8; i++) {
            g.drawString("PV-2026-004512 TU-1234-AB", 40, i * 55);
        }
        g.dispose();
        if (flou) {
            float[] moyenne = new float[25 * 25];
            Arrays.fill(moyenne, 1f / moyenne.length);
            im = new ConvolveOp(new Kernel(25, 25, moyenne)).filter(im, null).getSubimage(20, 20, 760, 460);
        }
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(im, "png", sortie);
        return sortie.toByteArray();
    }

    @Test
    void photoFloueReperee_sansIa() throws Exception {
        assertThat(NettetePhoto.estFloue(document(false))).isFalse();
        assertThat(NettetePhoto.estFloue(document(true))).isTrue();
        assertThat(NettetePhoto.estFloue(new byte[]{1, 2, 3})).isFalse();   // format inconnu : l'IA essaie
    }

    @Test
    void pvLu_dateConvertie() {
        OllamaClient ia = mock(OllamaClient.class);
        LecteurAmende lecteur = new OllamaLecteurAmende(new IaProperties(true, "x", 5000, false), ia);
        when(ia.demander(any(), any(), any(), any(), anyInt())).thenReturn("""
                {"typeDocument":"PV","numeroPv":" PV-1 ","immatriculation":"TU-1","dateInfraction":"12/01/2027",
                 "montant":"60,000 DT","motif":"Vitesse"}""");
        assertThat(lecteur.lire(new byte[]{1}))
                .isEqualTo(new AmendeLue(true, "PV-1", "TU-1", "2027-01-12", "60,000 DT", "Vitesse"));
        when(ia.demander(any(), any(), any(), any(), anyInt())).thenReturn("pas du json");
        assertThatThrownBy(() -> lecteur.lire(new byte[]{1})).isInstanceOf(AnalyseImpossibleException.class);
    }
}
