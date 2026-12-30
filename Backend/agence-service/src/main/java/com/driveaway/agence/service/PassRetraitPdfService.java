package com.driveaway.agence.service;

import com.driveaway.agence.exception.ResourceNotFoundException;
import com.driveaway.agence.model.Agence;
import com.driveaway.agence.model.PointRetrait;
import com.driveaway.agence.model.TypePointRetrait;
import com.driveaway.agence.repository.PointRetraitRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Génère un Pass de Retrait officiel DriveAway au format PDF (OpenPDF)
 * avec QR Code GPS (ZXing) pointant directement vers les coordonnées OpenStreetMap du point de retrait.
 */
@Service
public class PassRetraitPdfService {

    private static final Color BRAND_DARK = new Color(11, 18, 32);
    private static final Color BRAND_RED = new Color(227, 23, 56);
    private static final Color SURFACE_LIGHT = new Color(245, 248, 252);
    private static final Color BORDER_LINE = new Color(217, 227, 238);
    private static final Color TEXT_MUTED = new Color(72, 92, 115);
    private static final Color TEXT_INK = new Color(15, 23, 42);

    private final AgenceService agenceService;
    private final PointRetraitRepository pointRetraitRepository;

    public PassRetraitPdfService(AgenceService agenceService, PointRetraitRepository pointRetraitRepository) {
        this.agenceService = agenceService;
        this.pointRetraitRepository = pointRetraitRepository;
    }

    @Transactional(readOnly = true)
    public byte[] genererPassPdf(Long agenceId, Long pointId) {
        Agence agence = agenceService.getAgenceOrThrow(agenceId);
        PointRetrait point = pointRetraitRepository.findByIdAndAgenceId(pointId, agenceId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Point de retrait introuvable avec l'identifiant " + pointId + " pour l'agence " + agenceId));

        LocalDateTime now = LocalDateTime.now(AgenceService.TUNIS_ZONE);
        String reference = String.format(
                "DA-PASS-%02d-%02d-%s",
                agence.getId(),
                point.getId(),
                now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        );

        Double lat = point.getLatitude() != null ? point.getLatitude() : agence.getLatitude();
        Double lon = point.getLongitude() != null ? point.getLongitude() : agence.getLongitude();
        String mapUrl = (lat != null && lon != null)
                ? String.format(Locale.ROOT, "https://www.openstreetmap.org/?mlat=%.5f&mlon=%.5f#map=16/%.5f/%.5f", lat, lon, lat, lon)
                : "https://www.openstreetmap.org/#map=7/35.80/10.10";

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            // 1. Header Banner
            PdfPTable header = new PdfPTable(new float[]{3.2f, 1.8f});
            header.setWidthPercentage(100);
            header.setSpacingAfter(6f);

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, Color.WHITE);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(210, 218, 232));
            Font refFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);

            PdfPCell leftHeader = new PdfPCell();
            leftHeader.setBackgroundColor(BRAND_DARK);
            leftHeader.setBorder(Rectangle.NO_BORDER);
            leftHeader.setPadding(16f);
            Paragraph title = new Paragraph("DRIVEAWAY", brandFont);
            Paragraph subtitle = new Paragraph("PASS OFFICIEL DE RETRAIT & RESTITUTION", subFont);
            subtitle.setSpacingBefore(3f);
            leftHeader.addElement(title);
            leftHeader.addElement(subtitle);

            PdfPCell rightHeader = new PdfPCell();
            rightHeader.setBackgroundColor(BRAND_DARK);
            rightHeader.setBorder(Rectangle.NO_BORDER);
            rightHeader.setPadding(16f);
            rightHeader.setHorizontalAlignment(Element.ALIGN_RIGHT);
            rightHeader.setVerticalAlignment(Element.ALIGN_MIDDLE);
            Paragraph refP = new Paragraph(reference, refFont);
            refP.setAlignment(Element.ALIGN_RIGHT);
            Paragraph dateP = new Paragraph("Émis le " + now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), subFont);
            dateP.setAlignment(Element.ALIGN_RIGHT);
            dateP.setSpacingBefore(3f);
            rightHeader.addElement(refP);
            rightHeader.addElement(dateP);

            header.addCell(leftHeader);
            header.addCell(rightHeader);
            doc.add(header);

            // Red accent rule
            PdfPTable accent = new PdfPTable(1);
            accent.setWidthPercentage(100);
            accent.setSpacingAfter(16f);
            PdfPCell accentCell = new PdfPCell(new Phrase(" "));
            accentCell.setFixedHeight(4f);
            accentCell.setBackgroundColor(BRAND_RED);
            accentCell.setBorder(Rectangle.NO_BORDER);
            accent.addCell(accentCell);
            doc.add(accent);

            // 2. Pickup Point Headline
            Font sectionEyebrow = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, BRAND_RED);
            Font heroTitle = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 17, TEXT_INK);
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 10, TEXT_INK);
            Font mutedFont = FontFactory.getFont(FontFactory.HELVETICA, 9, TEXT_MUTED);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, TEXT_MUTED);

            doc.add(new Paragraph(formatType(point.getTypePoint()).toUpperCase(Locale.ROOT) + "  ·  " + agence.getVille().toUpperCase(Locale.ROOT), sectionEyebrow));
            Paragraph pointTitle = new Paragraph(point.getNom(), heroTitle);
            pointTitle.setSpacingBefore(3f);
            pointTitle.setSpacingAfter(14f);
            doc.add(pointTitle);

            // 3. Details + QR Code two-column block
            PdfPTable mainTable = new PdfPTable(new float[]{3.1f, 1.9f});
            mainTable.setWidthPercentage(100);
            mainTable.setSpacingAfter(16f);

            PdfPTable infoGrid = new PdfPTable(new float[]{1.35f, 2.65f});
            infoGrid.setWidthPercentage(100);
            addInfoRow(infoGrid, "Agence", agence.getNom() + " (" + agence.getVille() + ")", labelFont, bodyFont);
            addInfoRow(infoGrid, "Adresse point", point.getAdresse(), labelFont, bodyFont);
            addInfoRow(infoGrid, "Téléphone", agence.getTelephone(), labelFont, bodyFont);
            addInfoRow(infoGrid, "Horaires", formatHours(agence) + " (" + agence.getJoursOuverture() + ")", labelFont, bodyFont);
            addInfoRow(infoGrid, "Capacité", point.getCapaciteMax() + " places dédiées", labelFont, bodyFont);
            addInfoRow(infoGrid, "Autorisations", buildAutorisations(point), labelFont, bodyFont);
            addInfoRow(infoGrid, "Coordonnées GPS",
                    (lat != null && lon != null) ? String.format(Locale.ROOT, "%.5f, %.5f", lat, lon) : "Non renseignées",
                    labelFont, bodyFont);

            PdfPCell leftCell = new PdfPCell(infoGrid);
            leftCell.setBorder(Rectangle.NO_BORDER);
            leftCell.setPaddingRight(12f);

            PdfPCell qrCell = new PdfPCell();
            qrCell.setBackgroundColor(SURFACE_LIGHT);
            qrCell.setBorderColor(BORDER_LINE);
            qrCell.setPadding(12f);
            qrCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            qrCell.setVerticalAlignment(Element.ALIGN_MIDDLE);

            byte[] qrBytes = buildQrPng(mapUrl, 165);
            Image qrImage = Image.getInstance(qrBytes);
            qrImage.scaleToFit(148f, 148f);
            qrImage.setAlignment(Element.ALIGN_CENTER);
            qrCell.addElement(qrImage);

            Paragraph qrCaption = new Paragraph("Scannez pour l'itinéraire GPS", labelFont);
            qrCaption.setAlignment(Element.ALIGN_CENTER);
            qrCaption.setSpacingBefore(6f);
            qrCell.addElement(qrCaption);

            Paragraph qrHint = new Paragraph("OpenStreetMap · Accès direct guichet", mutedFont);
            qrHint.setAlignment(Element.ALIGN_CENTER);
            qrCell.addElement(qrHint);

            mainTable.addCell(leftCell);
            mainTable.addCell(qrCell);
            doc.add(mainTable);

            // 4. Access instructions box
            PdfPTable instructionsBox = new PdfPTable(1);
            instructionsBox.setWidthPercentage(100);
            instructionsBox.setSpacingAfter(16f);
            PdfPCell instrCell = new PdfPCell();
            instrCell.setBackgroundColor(SURFACE_LIGHT);
            instrCell.setBorderColor(BORDER_LINE);
            instrCell.setPadding(12f);
            Paragraph instrHead = new Paragraph("INSTRUCTIONS D'ACCÈS & REMISE DES CLÉS", sectionEyebrow);
            String instrText = (point.getInstructionsAcces() != null && !point.getInstructionsAcces().isBlank())
                    ? point.getInstructionsAcces()
                    : "Présentez ce pass ainsi que votre permis de conduire et votre pièce d'identité au guichet DriveAway.";
            Paragraph instrBody = new Paragraph(instrText, bodyFont);
            instrBody.setSpacingBefore(4f);
            instrCell.addElement(instrHead);
            instrCell.addElement(instrBody);
            instructionsBox.addCell(instrCell);
            doc.add(instructionsBox);

            // 5. Checklist + Footer
            Paragraph checklist = new Paragraph();
            checklist.add(new Chunk("Documents requis au guichet : ", labelFont));
            checklist.add(new Chunk("Permis de conduire valide, CIN / Passeport et numéro de réservation confirmée.", bodyFont));
            checklist.setSpacingAfter(18f);
            doc.add(checklist);

            Paragraph footer = new Paragraph(
                    "DriveAway Tunisie · Réseau National d'Agences (agence-service) · Lien GPS : " + mapUrl,
                    mutedFont
            );
            footer.setAlignment(Element.ALIGN_CENTER);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Erreur lors de la génération du Pass Retrait PDF : " + ex.getMessage(), ex);
        }
    }

    private void addInfoRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell c1 = new PdfPCell(new Phrase(label, labelFont));
        c1.setBorder(Rectangle.BOTTOM);
        c1.setBorderColor(BORDER_LINE);
        c1.setPaddingTop(7f);
        c1.setPaddingBottom(7f);

        PdfPCell c2 = new PdfPCell(new Phrase(value != null ? value : "—", valueFont));
        c2.setBorder(Rectangle.BOTTOM);
        c2.setBorderColor(BORDER_LINE);
        c2.setPaddingTop(7f);
        c2.setPaddingBottom(7f);

        table.addCell(c1);
        table.addCell(c2);
    }

    private byte[] buildQrPng(String content, int size) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 1);
        BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints);
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                img.setRGB(x, y, matrix.get(x, y) ? 0x0B1220 : 0xFFFFFF);
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        return png.toByteArray();
    }

    private String formatHours(Agence agence) {
        if (Boolean.TRUE.equals(agence.getOuvert24h())) {
            return "Ouverte 24h/24";
        }
        return agence.getHeureOuverture().toString().substring(0, 5) + " – "
                + agence.getHeureFermeture().toString().substring(0, 5);
    }

    private String buildAutorisations(PointRetrait point) {
        StringBuilder sb = new StringBuilder();
        if (Boolean.TRUE.equals(point.getRetraitAutorise())) sb.append("Retrait");
        if (Boolean.TRUE.equals(point.getRetourAutorise())) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("Retour");
        }
        if (Boolean.TRUE.equals(point.getAutreVilleAutorise())) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("Aller-simple inter-villes");
        }
        return sb.isEmpty() ? "Sur demande" : sb.toString();
    }

    private String formatType(TypePointRetrait type) {
        return switch (type) {
            case AEROPORT -> "Aéroport";
            case CENTRE_VILLE -> "Centre-ville";
            case PORT -> "Port & Marina";
            case GARE -> "Gare SNCFT";
            case HOTEL -> "Relais Hôtel";
        };
    }
}
