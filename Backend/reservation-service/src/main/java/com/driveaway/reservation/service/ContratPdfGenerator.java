package com.driveaway.reservation.service;

import com.driveaway.reservation.dto.options.LigneOptionResponse;
import com.driveaway.reservation.config.SignatureProperties;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.DommageConstate;
import com.driveaway.reservation.model.RapportEtatLieux;
import com.driveaway.reservation.model.StatutEtatLieux;
import com.driveaway.reservation.model.Reservation;
import com.lowagie.text.BadElementException;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Construit le document PDF d'un contrat de location (OpenPDF). */
@Component
public class ContratPdfGenerator {

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMAT_DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");
    private static final Color VERT = new Color(0, 120, 60);
    private static final Color ROUGE = new Color(180, 30, 30);
    /** Taille d'un module (petit carré) du QR code dans l'image, en pixels. */
    private static final int PIXELS_PAR_MODULE = 6;
    private static final Color GRIS_CLAIR = new Color(235, 235, 235);

    private final Font titre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private final Font sousTitre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
    private final Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private final Font gras = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
    private final Font mono = FontFactory.getFont(FontFactory.COURIER, 7);

    private final SignatureProperties signatureProperties;

    public ContratPdfGenerator(SignatureProperties signatureProperties) {
        this.signatureProperties = signatureProperties;
    }

    /** Le contrat et sa réservation doivent être chargés (appel dans une transaction). */
    public byte[] generer(Contrat c, List<LigneOptionResponse> options) {
        return generer(c, options, null);
    }

    /** Avec l'état des lieux par photos s'il a été fait (rapport null sinon). */
    public byte[] generer(Contrat c, List<LigneOptionResponse> options, RapportEtatLieux etatDesLieux) {
        Reservation r = c.getReservation();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 50, 50, 50, 50);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();

            Paragraph entete = new Paragraph("DriveAway — Contrat de location", titre);
            entete.setAlignment(Element.ALIGN_CENTER);
            doc.add(entete);
            Paragraph numero = new Paragraph("N° " + c.getNumeroContrat(), sousTitre);
            numero.setAlignment(Element.ALIGN_CENTER);
            numero.setSpacingAfter(20);
            doc.add(numero);

            doc.add(section("Informations générales"));
            PdfPTable infos = tableau();
            ligne(infos, "Statut du contrat", String.valueOf(c.getStatut()));
            if (c.getDateCreation() != null) {
                ligne(infos, "Établi le", c.getDateCreation().format(FORMAT_DATE_HEURE));
            }
            ligne(infos, "Date de signature", date(c.getDateSignature()));
            ligne(infos, "Réservation n°", String.valueOf(r.getIdReservation()));
            ligne(infos, "Client (id)", String.valueOf(r.getClientId()));
            ligne(infos, "Véhicule (id)", String.valueOf(r.getVehiculeId()));
            ligne(infos, "Agence de retrait (id)", String.valueOf(r.getAgenceRetraitId()));
            ligne(infos, "Agence de retour (id)", String.valueOf(r.getAgenceRetourId()));
            doc.add(infos);

            doc.add(section("Dates"));
            PdfPTable dates = tableau();
            ligne(dates, "Début prévu", date(r.getDateDebut()));
            ligne(dates, "Début effectif", date(c.getDateDebutEffective()));
            ligne(dates, "Fin prévue", date(c.getDateFinPrevue()));
            ligne(dates, "Retour effectif", date(c.getDateRetourEffective()));
            if (c.getKilometrageDepart() != null) {
                ligne(dates, "Kilométrage départ", c.getKilometrageDepart() + " km");
            }
            if (c.getKilometrageRetour() != null) {
                ligne(dates, "Kilométrage retour", c.getKilometrageRetour() + " km");
            }
            doc.add(dates);

            doc.add(section("Montants"));
            PdfPTable montants = tableau();
            ligne(montants, "Prix journalier", montant(r.getPrixJournalier()));
            for (LigneOptionResponse o : options) {
                ligne(montants, "Option : " + o.libelle() + (o.quantite() > 1 ? " × " + o.quantite() : ""),
                        montant(o.montant()));
            }
            ligne(montants, "Montant total", montant(c.getMontantTotal()));
            ligne(montants, "Caution", montant(c.getCaution()));
            ligne(montants, "Frais de retard", montant(c.getFraisRetard()));
            if (c.getMontantFinal() != null) {
                ligne(montants, "Montant final", montant(c.getMontantFinal()));
            }
            doc.add(montants);

            if (etatDesLieux != null) {
                etatDesLieux(doc, etatDesLieux, c);
            }

            signature(doc, c);

            Paragraph pied = new Paragraph("Document généré le " + LocalDate.now().format(FORMAT_DATE), normal);
            pied.setSpacingBefore(30);
            pied.setAlignment(Element.ALIGN_RIGHT);
            doc.add(pied);
        } catch (DocumentException e) {
            throw new IllegalStateException("Erreur lors de la génération du PDF du contrat " + c.getIdContrat(), e);
        } finally {
            doc.close();
        }
        return out.toByteArray();
    }

    /** Bloc "État des lieux" : dommages trouvés par l'IA, montants et caution. */
    private void etatDesLieux(Document doc, RapportEtatLieux r, Contrat c) throws DocumentException {
        doc.add(section("État des lieux par photos"));
        PdfPTable resume = tableau();
        ligne(resume, "Date de l'analyse", r.getDateAnalyse().format(FORMAT_DATE_HEURE));
        ligne(resume, "Photos comparées", r.getNombrePhotosDepart() + " au départ, " + r.getNombrePhotosRetour()
                + " au retour");
        ligne(resume, "Conclusion", switch (r.getStatut()) {
            case AUCUN_DOMMAGE -> "Aucun nouveau dommage";
            case DOMMAGES_DETECTES -> "Nouveaux dommages constatés";
            case A_VERIFIER_MANUELLEMENT -> "À vérifier par l'agence";
        });
        doc.add(resume);

        List<DommageConstate> factures = r.getDommages().stream().filter(d -> !d.isEcarte()).toList();
        if (!factures.isEmpty()) {
            PdfPTable t = new PdfPTable(new float[]{0.6f, 1.4f, 1.2f, 2.4f, 1.4f});
            t.setWidthPercentage(100);
            t.setSpacingBefore(6);
            for (String entete : List.of("N°", "Type", "Gravité", "Emplacement", "Montant")) {
                PdfPCell cell = new PdfPCell(new Phrase(entete, gras));
                cell.setBackgroundColor(GRIS_CLAIR);
                cell.setPadding(4);
                t.addCell(cell);
            }
            int numero = 1;
            for (DommageConstate d : factures) {
                for (String valeur : List.of(String.valueOf(numero++), d.getType().name(), d.getGravite().name(),
                        d.getEmplacement() == null ? "—" : d.getEmplacement(), montant(d.getMontant()))) {
                    PdfPCell cell = new PdfPCell(new Phrase(valeur, normal));
                    cell.setPadding(4);
                    t.addCell(cell);
                }
            }
            doc.add(t);
        }

        if (r.getStatut() != StatutEtatLieux.A_VERIFIER_MANUELLEMENT) {
            PdfPTable montants = tableau();
            montants.setSpacingBefore(6);
            ligne(montants, "Frais de dommages", montant(r.getMontantDommages()));
            ligne(montants, "Retenue sur la caution", montant(r.getRetenueCaution()));
            ligne(montants, "Caution restituée", montant(c.getCaution().subtract(r.getRetenueCaution())));
            if (r.getResteAPayer().signum() > 0) {
                ligne(montants, "Reste à payer (au-delà de la caution)", montant(r.getResteAPayer()));
            }
            doc.add(montants);
        }
        if (r.getRemarque() != null) {
            Paragraph remarque = new Paragraph("Remarque : " + r.getRemarque(), normal);
            remarque.setSpacingBefore(4);
            doc.add(remarque);
        }
    }

    /** Bloc "Signature électronique" : sceau SHA-256 + QR code de vérification (ou mention "non signé"). */
    private void signature(Document doc, Contrat c) throws DocumentException {
        doc.add(section("Signature électronique"));
        if (!c.estSigne()) {
            doc.add(new Paragraph("Contrat NON SIGNÉ : en attente de la signature électronique du client.",
                    FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, ROUGE)));
            return;
        }

        PdfPTable infos = tableau();
        ligne(infos, "Signé électroniquement le", c.getSignatureDateHeure().format(FORMAT_DATE_HEURE));
        ligne(infos, "Version", c.getVersionContrat() == 1
                ? "1 (contrat original)" : c.getVersionContrat() + " (avenant)");
        ligne(infos, "Code de vérification", groupes(c.getCodeVerification()));
        PdfPCell libelle = new PdfPCell(new Phrase("Sceau (HMAC-SHA256)", gras));
        libelle.setBackgroundColor(GRIS_CLAIR);
        libelle.setPadding(5);
        PdfPCell valeur = new PdfPCell(new Phrase(c.getEmpreinteSignature(), mono));
        valeur.setPadding(5);
        infos.addCell(libelle);
        infos.addCell(valeur);
        doc.add(infos);

        String url = signatureProperties.urlVerification() + c.getCodeVerification();
        PdfPTable qr = new PdfPTable(new float[]{1, 3});
        qr.setWidthPercentage(100);
        qr.setSpacingBefore(10);
        PdfPCell cImage = new PdfPCell(qrCode(url), false);
        cImage.setBorder(PdfPCell.NO_BORDER);
        cImage.setPadding(4);
        PdfPCell cTexte = new PdfPCell();
        cTexte.setBorder(PdfPCell.NO_BORDER);
        cTexte.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cTexte.addElement(new Paragraph("Vérifier l'authenticité de ce contrat",
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, VERT)));
        cTexte.addElement(new Paragraph("Scannez ce QR code avec un téléphone : DriveAway confirme si le contrat "
                + "est authentique et affiche les conditions signées, à comparer avec ce document.", normal));
        cTexte.addElement(new Paragraph(url, mono));
        qr.addCell(cImage);
        qr.addCell(cTexte);
        doc.add(qr);
    }

    /** QR code de l'URL, en image prête à insérer dans le PDF (environ 3,5 cm de côté). */
    static Image qrCode(String contenu) {
        try {
            Image image = Image.getInstance(qrImage(contenu), null);
            image.scaleAbsolute(100, 100);
            return image;
        } catch (IOException | BadElementException e) {
            throw new IllegalStateException("Impossible d'insérer le QR code dans le PDF", e);
        }
    }

    /** Image noir et blanc du QR code (marge d'un module, correction d'erreur moyenne). */
    static BufferedImage qrImage(String contenu) {
        try {
            BitMatrix matrice = new QRCodeWriter().encode(contenu, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 1, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
            int taille = matrice.getWidth() * PIXELS_PAR_MODULE;
            BufferedImage img = new BufferedImage(taille, taille, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < taille; x++) {
                for (int y = 0; y < taille; y++) {
                    boolean noir = matrice.get(x / PIXELS_PAR_MODULE, y / PIXELS_PAR_MODULE);
                    img.setRGB(x, y, noir ? 0x000000 : 0xFFFFFF);
                }
            }
            return img;
        } catch (WriterException e) {
            throw new IllegalStateException("Impossible de générer le QR code", e);
        }
    }

    /** ABCDEFGHJKMNPQRS -> ABCD-EFGH-JKMN-PQRS (plus facile à lire et à recopier). */
    private static String groupes(String code) {
        return String.join("-", code.split("(?<=\\G.{4})"));
    }

    private Paragraph section(String texte) {
        Paragraph p = new Paragraph(texte, sousTitre);
        p.setSpacingBefore(12);
        p.setSpacingAfter(6);
        return p;
    }

    private PdfPTable tableau() {
        PdfPTable t = new PdfPTable(new float[]{2, 3});
        t.setWidthPercentage(100);
        return t;
    }

    private void ligne(PdfPTable t, String libelle, String valeur) {
        PdfPCell cLibelle = new PdfPCell(new Phrase(libelle, gras));
        cLibelle.setBackgroundColor(GRIS_CLAIR);
        cLibelle.setPadding(5);
        PdfPCell cValeur = new PdfPCell(new Phrase(valeur, normal));
        cValeur.setPadding(5);
        t.addCell(cLibelle);
        t.addCell(cValeur);
    }

    private static String date(LocalDate d) {
        return d != null ? d.format(FORMAT_DATE) : "—";
    }

    private static String montant(BigDecimal m) {
        return m != null ? m.setScale(2, java.math.RoundingMode.HALF_UP) + " TND" : "—";
    }
}
