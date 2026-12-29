package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaProperties;
import com.driveaway.reservation.model.GraviteDommage;
import com.driveaway.reservation.model.TypeDommage;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Repérage des zones modifiées (vrai calcul) ; les réponses de l'IA sont simulées. */
class OllamaAnalyseurDommagesTest {

    final OllamaClient ia = mock(OllamaClient.class);
    final OllamaAnalyseurDommages analyseur =
            new OllamaAnalyseurDommages(new IaProperties(true, "x", 5000, false), ia);

    /** Fausse voiture : un fond dégradé et deux blocs, plus d'éventuels ajouts. */
    private static PhotoAAnalyser photo(Consumer<Graphics2D> ajouts) throws Exception {
        BufferedImage i = new BufferedImage(800, 450, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(200, 205, 210), 0, 450, new Color(120, 125, 130)));
        g.fillRect(0, 0, 800, 450);
        g.setColor(new Color(40, 50, 90));
        g.fillRect(150, 180, 500, 160);
        g.fillRect(260, 100, 260, 90);
        ajouts.accept(g);
        g.dispose();
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        ImageIO.write(i, "jpg", s);
        return new PhotoAAnalyser("a.jpg", "image/jpeg", s.toByteArray());
    }

    private static void rayure(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(5));
        g.drawLine(200, 210, 290, 230);
    }

    @Test
    void rayureEtBosse_remplies_avecPieceEtGravite() throws Exception {
        when(ia.demander(any(), eq(OllamaAnalyseurDommages.QUESTION_PIECE), any(), any(), anyInt()))
                .thenReturn("Door", "hood");
        when(ia.demander(any(), eq(OllamaAnalyseurDommages.QUESTION_DOMMAGE), any(), any(), anyInt()))
                .thenReturn("DENT", "SCRATCH.");
        AnalyseDommages a = analyseur.comparer(List.of(photo(g -> { })), List.of(photo(g -> {
            rayure(g);
            g.setColor(new Color(150, 160, 190));
            g.fillOval(480, 230, 70, 60);
        })));
        assertThat(a.photosComparables()).isTrue();
        assertThat(a.nouveauxDommages()).extracting(AnalyseDommages.DommageVu::type,
                        AnalyseDommages.DommageVu::gravite, AnalyseDommages.DommageVu::emplacement)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(TypeDommage.BOSSE, GraviteDommage.MOYENNE, "Portière"),
                        org.assertj.core.groups.Tuple.tuple(TypeDommage.RAYURE, GraviteDommage.LEGERE, "Capot"));
        assertThat(analyseur.aConfirmer()).isTrue();
    }

    /** Capture d'écran : cadrage décalé, autre taille et bandes noires en haut et à gauche. */
    private static PhotoAAnalyser capture(PhotoAAnalyser p) throws Exception {
        BufferedImage source = ImageIO.read(new java.io.ByteArrayInputStream(p.contenu()));
        BufferedImage i = new BufferedImage(700, 400, BufferedImage.TYPE_INT_RGB);
        i.createGraphics().drawImage(source.getSubimage(24, 14, 760, 430), 8, 10, 692, 390, null);
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        ImageIO.write(i, "jpg", s);
        return new PhotoAAnalyser("capture.jpg", "image/jpeg", s.toByteArray());
    }

    @Test
    void photosCadreesDifferemment_chaqueDommageGardeSaPlace() throws Exception {
        when(ia.demander(any(), any(), any(), any(), anyInt())).thenReturn("door");
        PhotoAAnalyser retour = capture(photo(g -> {
            rayure(g);
            g.setColor(new Color(150, 160, 190));
            g.fillOval(480, 230, 70, 60);
        }));
        assertThat(analyseur.comparer(List.of(photo(g -> { })), List.of(retour)).nouveauxDommages()).hasSize(2);
        assertThat(analyseur.comparer(List.of(photo(g -> { })), List.of(capture(photo(g -> { })))).nouveauxDommages())
                .isEmpty();
    }

    @Test
    void memeVoiture_aucunDommage_sansAppelerLIa() throws Exception {
        assertThat(analyseur.comparer(List.of(photo(g -> { })), List.of(photo(g -> { }))).nouveauxDommages()).isEmpty();
        verifyNoInteractions(ia);
    }

    @Test
    void traitSurUneVitre_fissureGrave() {
        TypeDommage type = OllamaAnalyseurDommages.type("SCRATCH", "Window");
        assertThat(type).isEqualTo(TypeDommage.VITRE);
        assertThat(OllamaAnalyseurDommages.gravite(type)).isEqualTo(GraviteDommage.GRAVE);
    }

    @Test
    void autreVue_nonComparable() throws Exception {
        PhotoAAnalyser autre = photo(g -> {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, 400, 450);
        });
        AnalyseDommages a = analyseur.comparer(List.of(photo(g -> { })), List.of(autre));
        assertThat(a.photosComparables()).isFalse();
        assertThat(a.nouveauxDommages()).isEmpty();
        verifyNoInteractions(ia);
    }

    @Test
    void iaArretee_ouPhotoIllisible_analyseImpossible() throws Exception {
        when(ia.demander(any(), any(), any(), any(), anyInt()))
                .thenThrow(new OllamaClient.IaLocaleIndisponibleException("arrêtée", null));
        assertThatThrownBy(() -> analyseur.comparer(List.of(photo(g -> { })),
                List.of(photo(OllamaAnalyseurDommagesTest::rayure)))).isInstanceOf(AnalyseImpossibleException.class);
        PhotoAAnalyser casse = new PhotoAAnalyser("x.jpg", "image/jpeg", new byte[]{1, 2});
        assertThatThrownBy(() -> analyseur.comparer(List.of(casse), List.of(casse)))
                .isInstanceOf(AnalyseImpossibleException.class);
    }
}
