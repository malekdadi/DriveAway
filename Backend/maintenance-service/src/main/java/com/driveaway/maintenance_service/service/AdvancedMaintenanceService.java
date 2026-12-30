package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.dto.VehiculeDTO;
import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@Transactional
public class AdvancedMaintenanceService {
    private final MaintenancePlanRepository planRepository;
    private final MaintenanceAlertRepository alertRepository;
    private final QuoteRepository quoteRepository;
    private final InterventionRepository interventionRepository;
    private final ImmobilisationRepository immobilisationRepository;
    private final VehiculeClient vehiculeClient;
    private final MaintenanceProducer producer;

    public AdvancedMaintenanceService(MaintenancePlanRepository planRepository,
                                      MaintenanceAlertRepository alertRepository,
                                      QuoteRepository quoteRepository,
                                      InterventionRepository interventionRepository,
                                      ImmobilisationRepository immobilisationRepository,
                                      VehiculeClient vehiculeClient,
                                      MaintenanceProducer producer) {
        this.planRepository = planRepository;
        this.alertRepository = alertRepository;
        this.quoteRepository = quoteRepository;
        this.interventionRepository = interventionRepository;
        this.immobilisationRepository = immobilisationRepository;
        this.vehiculeClient = vehiculeClient;
        this.producer = producer;
    }

    public List<MaintenancePlan> plans() { return planRepository.findAll(); }
    public List<MaintenancePlan> plans(Long vehicleId) { return planRepository.findByVehiculeId(vehicleId); }
    public MaintenancePlan savePlan(MaintenancePlan plan) {
        if (plan.getNextKm() == null && plan.getDernierKm() != null && plan.getFrequenceKm() != null)
            plan.setNextKm(plan.getDernierKm() + plan.getFrequenceKm());
        if (plan.getNextDate() == null && plan.getDerniereDate() != null && plan.getFrequenceMois() != null)
            plan.setNextDate(plan.getDerniereDate().plusMonths(plan.getFrequenceMois()));
        MaintenancePlan saved = planRepository.save(plan);
        scanAlerts();
        return saved;
    }
    public void deletePlan(Long id) { planRepository.deleteById(id); }

    public List<MaintenanceAlert> alerts() { return alertRepository.findByResolvedFalse(); }
    public List<MaintenanceAlert> alerts(Long vehicleId) { return alertRepository.findByVehiculeIdAndResolvedFalse(vehicleId); }
    public MaintenanceAlert resolve(Long id) {
        MaintenanceAlert alert = alertRepository.findById(id).orElseThrow();
        alert.setResolved(true);
        return alertRepository.save(alert);
    }

    @Scheduled(cron = "0 0 8 * * *")
    public void scanAlerts() {
        for (MaintenancePlan plan : planRepository.findByActiveTrue()) {
            Integer currentKm = null;
            try {
                VehiculeDTO vehicle = vehiculeClient.getVehiculeById(plan.getVehiculeId());
                currentKm = vehicle != null ? vehicle.kilometrage() : null;
            } catch (Exception ignored) {
                currentKm = null;
            }
            if (currentKm == null) {
                currentKm = interventionRepository.findByVehiculeId(plan.getVehiculeId()).stream()
                        .filter(i -> i.getKilometrage() != null)
                        .max(Comparator.comparing(Intervention::getKilometrage))
                        .map(Intervention::getKilometrage)
                        .orElse(null);
            }
            if (currentKm != null && plan.getNextKm() != null) {
                int diff = plan.getNextKm() - currentKm;
                if (diff <= 0) createAlert(plan, "MAINTENANCE_EN_RETARD", "CRITIQUE",
                        "Maintenance en retard : " + plan.getOperation(), currentKm, plan.getNextKm(), -diff);
                else if (diff <= 500) createAlert(plan, "MAINTENANCE_BIENTOT", "MOYENNE",
                        "Maintenance bientôt nécessaire : " + plan.getOperation(), currentKm, plan.getNextKm(), 0);
            }
            if (plan.getNextDate() != null && !plan.getNextDate().isAfter(LocalDate.now()))
                createAlert(plan, "ECHEANCE_DATE_DEPASSE", "CRITIQUE",
                        "Échéance date dépassée : " + plan.getOperation(), currentKm, plan.getNextKm(), 0);
        }
    }

    private void createAlert(MaintenancePlan plan, String type, String priority, String message,
                             Integer currentKm, Integer nextKm, int retard) {
        if (alertRepository.findFirstByVehiculeIdAndOperationAndTypeAlerteAndResolvedFalse(
                plan.getVehiculeId(), plan.getOperation(), type).isPresent()) return;
        MaintenanceAlert alert = new MaintenanceAlert();
        alert.setVehiculeId(plan.getVehiculeId());
        alert.setOperation(plan.getOperation());
        alert.setTypeAlerte(type);
        alert.setPriorite(priority);
        alert.setMessage(message);
        alert.setCurrentKm(currentKm);
        alert.setNextKm(nextKm);
        alert.setRetardKm(retard);
        alertRepository.save(alert);
        producer.notifierUtilisateur(message + " | Véhicule=" + plan.getVehiculeId());
    }

    private static final Color NAVY = new Color(7, 30, 58);
    private static final Color RED = new Color(206, 0, 35);
    private static final Color RED_TINT = new Color(255, 240, 242);
    private static final Color PAPER = new Color(245, 248, 252);
    private static final Color BLUE_TINT = new Color(237, 243, 250);
    private static final Color LINE = new Color(217, 227, 238);
    private static final Color MUTED = new Color(72, 92, 115);
    private static final Color GREEN_BG = new Color(231, 246, 236);
    private static final Color GREEN_TXT = new Color(21, 92, 50);
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public byte[] repairOrderPdf(Long interventionId) throws Exception {
        Intervention i = interventionRepository.findById(interventionId).orElseThrow();
        ReportContext ctx = buildReportContext(i);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 34, 34, 32, 32);
        PdfWriter.getInstance(doc, out);
        doc.open();

        Font fBrand = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.WHITE);
        Font fSubBrand = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(205, 222, 242));
        Font fRefBadge = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.WHITE);
        Font fSection = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, NAVY);
        Font fLabel = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, MUTED);
        Font fVal = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, NAVY);
        Font fValBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, NAVY);
        Font fTh = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, Color.WHITE);
        Font fTotalLbl = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10.5f, NAVY);
        Font fTotalVal = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, RED);
        Font fSmallMuted = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);

        // 1. En-tête DriveAway (bleu nuit + filet rouge)
        PdfPTable header = new PdfPTable(new float[]{68f, 32f});
        header.setWidthPercentage(100);
        PdfPCell leftHead = new PdfPCell();
        leftHead.setBackgroundColor(NAVY);
        leftHead.setBorder(Rectangle.BOTTOM);
        leftHead.setBorderColorBottom(RED);
        leftHead.setBorderWidthBottom(3f);
        leftHead.setPadding(14);
        leftHead.addElement(new Paragraph("DRIVEAWAY — RAPPORT D'INTERVENTION", fBrand));
        leftHead.addElement(new Paragraph("Ordre de réparation officiel · Service Maintenance & Entretien de Flotte", fSubBrand));
        header.addCell(leftHead);

        PdfPCell rightHead = new PdfPCell();
        rightHead.setBackgroundColor(NAVY);
        rightHead.setBorder(Rectangle.BOTTOM);
        rightHead.setBorderColorBottom(RED);
        rightHead.setBorderWidthBottom(3f);
        rightHead.setPadding(14);
        rightHead.setHorizontalAlignment(Element.ALIGN_RIGHT);
        Paragraph pOr = new Paragraph("N° OR-" + String.format("%04d", i.getId()), fRefBadge);
        pOr.setAlignment(Element.ALIGN_RIGHT);
        rightHead.addElement(pOr);
        Paragraph pStat = new Paragraph("Statut : " + statutLabel(i.getStatut()), fSubBrand);
        pStat.setAlignment(Element.ALIGN_RIGHT);
        rightHead.addElement(pStat);
        Paragraph pGen = new Paragraph("Édité le " + LocalDateTime.now().format(DT_FMT), fSubBrand);
        pGen.setAlignment(Element.ALIGN_RIGHT);
        rightHead.addElement(pGen);
        header.addCell(rightHead);
        doc.add(header);

        doc.add(spacer(10));

        // 2. Double bloc : Fiche Véhicule | Détails de l'intervention
        PdfPTable cards = new PdfPTable(new float[]{50f, 50f});
        cards.setWidthPercentage(100);

        PdfPCell vehCard = styledCardCell();
        vehCard.addElement(new Paragraph("IDENTIFICATION DU VÉHICULE", fSection));
        vehCard.addElement(spacer(4));
        vehCard.addElement(kvLine("Véhicule :", ctx.vehiculeLibelle, fLabel, fValBold));
        vehCard.addElement(kvLine("Immatriculation :", ctx.immatriculation, fLabel, fVal));
        vehCard.addElement(kvLine("Kilométrage relevé :", i.getKilometrage() != null ? i.getKilometrage() + " km" : "Non renseigné", fLabel, fVal));
        vehCard.addElement(kvLine("Disponibilité flotte :", ctx.immoActive ? "IMMOBILISÉ (indisponible)" : "Disponible / Remis en service", fLabel, fValBold));
        cards.addCell(vehCard);

        PdfPCell intCard = styledCardCell();
        intCard.addElement(new Paragraph("DÉTAILS DE L'INTERVENTION", fSection));
        intCard.addElement(spacer(4));
        intCard.addElement(kvLine("Type d'opération :", typeLabel(i.getType()), fLabel, fValBold));
        intCard.addElement(kvLine("Date prévue / réalisée :", i.getDateIntervention() != null ? i.getDateIntervention().format(DT_FMT) : "Non planifiée", fLabel, fVal));
        intCard.addElement(kvLine("Garage prestataire :", i.getGarageNom() != null && !i.getGarageNom().isBlank() ? i.getGarageNom() : "Atelier interne DriveAway", fLabel, fVal));
        intCard.addElement(kvLine("Référence dossier :", "DA-MAINT-" + i.getVehiculeId() + "-" + i.getId(), fLabel, fVal));
        cards.addCell(intCard);
        doc.add(cards);

        doc.add(spacer(10));

        // 3. Diagnostic technique & travaux
        PdfPTable diagBox = new PdfPTable(1);
        diagBox.setWidthPercentage(100);
        PdfPCell diagCell = new PdfPCell();
        diagCell.setBackgroundColor(BLUE_TINT);
        diagCell.setBorderColor(LINE);
        diagCell.setPadding(10);
        diagCell.addElement(new Paragraph("DIAGNOSTIC TECHNIQUE & TRAVAUX", fSection));
        diagCell.addElement(spacer(3));
        diagCell.addElement(new Paragraph(describeInterventionWork(i), fVal));
        if (ctx.immoMotif != null) {
            diagCell.addElement(spacer(3));
            diagCell.addElement(new Paragraph("Immobilisation liée : " + ctx.immoMotif, fSmallMuted));
        }
        diagBox.addCell(diagCell);
        doc.add(diagBox);

        doc.add(spacer(10));

        // 4. Tableau détaillé des pièces de rechange
        doc.add(new Paragraph("PIÈCES DE RECHANGE & FOURNITURES", fSection));
        doc.add(spacer(4));
        PdfPTable table = new PdfPTable(new float[]{8f, 20f, 36f, 10f, 13f, 13f});
        table.setWidthPercentage(100);
        for (String h : List.of("#", "Référence", "Désignation", "Qté", "PU (DT)", "Total (DT)")) {
            PdfPCell cell = new PdfPCell(new Phrase(h, fTh));
            cell.setBackgroundColor(NAVY);
            cell.setBorderColor(NAVY);
            cell.setPadding(7);
            cell.setHorizontalAlignment(h.equals("Qté") || h.contains("DT") ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
            table.addCell(cell);
        }

        List<PieceRechange> pieces = i.getPieces() != null ? i.getPieces() : List.of();
        if (pieces.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("Intervention forfaitaire / main-d'œuvre sans pièce détachée facturée.", fSmallMuted));
            empty.setColspan(6);
            empty.setPadding(9);
            empty.setBackgroundColor(PAPER);
            empty.setBorderColor(LINE);
            table.addCell(empty);
        } else {
            int idx = 1;
            for (PieceRechange p : pieces) {
                Color rowBg = (idx % 2 == 0) ? PAPER : Color.WHITE;
                int qty = p.getQuantite() != null ? p.getQuantite() : 0;
                double pu = p.getPrixUnitaire() != null ? p.getPrixUnitaire() : 0.0;
                double sub = qty * pu;
                table.addCell(dataCell(String.valueOf(idx++), fVal, rowBg, Element.ALIGN_LEFT));
                table.addCell(dataCell(display(p.getReference()), fValBold, rowBg, Element.ALIGN_LEFT));
                table.addCell(dataCell(display(p.getDesignation()), fVal, rowBg, Element.ALIGN_LEFT));
                table.addCell(dataCell(String.valueOf(qty), fVal, rowBg, Element.ALIGN_RIGHT));
                table.addCell(dataCell(money(pu), fVal, rowBg, Element.ALIGN_RIGHT));
                table.addCell(dataCell(money(sub), fValBold, rowBg, Element.ALIGN_RIGHT));
            }
        }
        doc.add(table);

        doc.add(spacer(10));

        // 5. Récapitulatif financier & Indicateur TCO véhicule
        PdfPTable summaryRow = new PdfPTable(new float[]{54f, 46f});
        summaryRow.setWidthPercentage(100);

        PdfPCell tcoCell = new PdfPCell();
        tcoCell.setBackgroundColor(ctx.tco >= 3000.0 ? RED_TINT : GREEN_BG);
        tcoCell.setBorderColor(ctx.tco >= 3000.0 ? RED : LINE);
        tcoCell.setPadding(10);
        tcoCell.addElement(new Paragraph("ANALYSE TCO & SANTÉ VÉHICULE", fSection));
        tcoCell.addElement(spacer(3));
        tcoCell.addElement(new Paragraph("Interventions cumulées (véhicule #" + i.getVehiculeId() + ") : " + ctx.nbInterventions, fVal));
        tcoCell.addElement(new Paragraph("Coût TCO cumulé : " + money(ctx.tco) + " DT / seuil 3 000,00 DT", fValBold));
        String tcoAvis = ctx.tco >= 3000.0
                ? "ALERTE RÉFORME : le seuil de 3 000 DT est atteint."
                : "Rentabilité conforme : véhicule en bon état économique.";
        tcoCell.addElement(new Paragraph(tcoAvis, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, ctx.tco >= 3000.0 ? RED : GREEN_TXT)));
        if (ctx.activeAlerts > 0) {
            tcoCell.addElement(new Paragraph("Alertes actives sur ce véhicule : " + ctx.activeAlerts, fSmallMuted));
        }
        summaryRow.addCell(tcoCell);

        PdfPTable finTable = new PdfPTable(new float[]{60f, 40f});
        finTable.setWidthPercentage(100);
        finTable.addCell(finCell("Sous-total pièces", fLabel, Color.WHITE, Element.ALIGN_LEFT));
        finTable.addCell(finCell(money(ctx.piecesTotal) + " DT", fVal, Color.WHITE, Element.ALIGN_RIGHT));
        finTable.addCell(finCell("Main-d'œuvre / Forfait", fLabel, Color.WHITE, Element.ALIGN_LEFT));
        finTable.addCell(finCell(money(ctx.laborTotal) + " DT", fVal, Color.WHITE, Element.ALIGN_RIGHT));
        finTable.addCell(finCell("COÛT TOTAL TTC", fTotalLbl, RED_TINT, Element.ALIGN_LEFT));
        finTable.addCell(finCell(money(ctx.grandTotal) + " DT", fTotalVal, RED_TINT, Element.ALIGN_RIGHT));

        PdfPCell finWrapper = new PdfPCell(finTable);
        finWrapper.setBorderColor(LINE);
        finWrapper.setPadding(0);
        summaryRow.addCell(finWrapper);
        doc.add(summaryRow);

        doc.add(spacer(10));

        // 6. Contrôle qualité avant remise en circulation
        boolean done = i.getStatut() == StatutIntervention.TERMINEE;
        String mark = done ? "[OK] " : "[  ] ";
        PdfPTable checkBox = new PdfPTable(1);
        checkBox.setWidthPercentage(100);
        PdfPCell checkCell = new PdfPCell();
        checkCell.setBackgroundColor(PAPER);
        checkCell.setBorderColor(LINE);
        checkCell.setPadding(10);
        checkCell.addElement(new Paragraph("CONTRÔLE QUALITÉ & REMISE EN SERVICE", fSection));
        checkCell.addElement(spacer(3));
        checkCell.addElement(new Paragraph(mark + "Vérification des niveaux, organes de sécurité (freins, pneus, éclairage) et essai routier", fVal));
        checkCell.addElement(new Paragraph(mark + "Contrôle de conformité des pièces montées et validation du coût facturé", fVal));
        checkCell.addElement(new Paragraph(mark + "Mise à jour du carnet d'entretien numérique et levée de l'immobilisation", fVal));
        checkBox.addCell(checkCell);
        doc.add(checkBox);

        doc.add(spacer(14));

        // 7. Zone de signatures
        PdfPTable signs = new PdfPTable(new float[]{50f, 50f});
        signs.setWidthPercentage(100);
        signs.addCell(signatureCell("Visa Responsable Maintenance — DriveAway", "Nom, date et signature :", fSection, fSmallMuted));
        signs.addCell(signatureCell("Cachet & Signature du Garage Prestataire", i.getGarageNom() != null ? i.getGarageNom() : "Atelier :", fSection, fSmallMuted));
        doc.add(signs);

        doc.add(spacer(10));
        Paragraph footer = new Paragraph(
                "DriveAway Fleet Management · Document généré automatiquement par maintenance-service · Réf. OR-"
                        + String.format("%04d", i.getId()),
                fSmallMuted);
        footer.setAlignment(Element.ALIGN_CENTER);
        doc.add(footer);

        doc.close();
        return out.toByteArray();
    }

    public byte[] repairOrderText(Long interventionId) {
        Intervention i = interventionRepository.findById(interventionId).orElseThrow();
        ReportContext ctx = buildReportContext(i);
        StringBuilder builder = new StringBuilder();
        builder.append("====================================================================\n");
        builder.append("               DRIVEAWAY — ORDRE DE RÉPARATION N° OR-")
                .append(String.format("%04d", i.getId())).append("\n");
        builder.append("====================================================================\n");
        builder.append("Édité le          : ").append(LocalDateTime.now().format(DT_FMT)).append("\n");
        builder.append("Statut            : ").append(statutLabel(i.getStatut())).append("\n");
        builder.append("Type d'opération  : ").append(typeLabel(i.getType())).append("\n");
        builder.append("Date intervention : ").append(i.getDateIntervention() != null ? i.getDateIntervention().format(DT_FMT) : "—").append("\n\n");
        builder.append("--- VÉHICULE -------------------------------------------------------\n");
        builder.append("Identification    : ").append(ctx.vehiculeLibelle).append("\n");
        builder.append("Immatriculation   : ").append(ctx.immatriculation).append("\n");
        builder.append("Kilométrage       : ").append(i.getKilometrage() != null ? i.getKilometrage() + " km" : "—").append("\n");
        builder.append("Garage            : ").append(display(i.getGarageNom())).append("\n\n");
        builder.append("--- DIAGNOSTIC & TRAVAUX -------------------------------------------\n");
        builder.append(describeInterventionWork(i)).append("\n\n");
        builder.append("--- PIÈCES DE RECHANGE ---------------------------------------------\n");
        if (i.getPieces() == null || i.getPieces().isEmpty()) {
            builder.append("Aucune pièce enregistrée (forfait main-d'œuvre).\n");
        } else {
            for (PieceRechange p : i.getPieces()) {
                int q = p.getQuantite() != null ? p.getQuantite() : 0;
                double pu = p.getPrixUnitaire() != null ? p.getPrixUnitaire() : 0.0;
                builder.append(String.format("- %-14s | %-28s | %2d x %7.2f DT = %7.2f DT%n",
                        display(p.getReference()), display(p.getDesignation()), q, pu, q * pu));
            }
        }
        builder.append("\n--- SYNTHÈSE FINANCIÈRE & TCO --------------------------------------\n");
        builder.append(String.format("Sous-total pièces : %.2f DT%n", ctx.piecesTotal));
        builder.append(String.format("Main-d'œuvre      : %.2f DT%n", ctx.laborTotal));
        builder.append(String.format("COÛT TOTAL TTC    : %.2f DT%n", ctx.grandTotal));
        builder.append(String.format("TCO cumulé (#%d)  : %.2f DT (%d interventions)%n",
                i.getVehiculeId(), ctx.tco, ctx.nbInterventions));
        builder.append("\nSignature responsable DriveAway : ____________________\n");
        builder.append("Cachet & signature garage       : ____________________\n");
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] repairOrderWord(Long interventionId) {
        Intervention i = interventionRepository.findById(interventionId).orElseThrow();
        ReportContext ctx = buildReportContext(i);
        StringBuilder rows = new StringBuilder();
        if (i.getPieces() == null || i.getPieces().isEmpty()) {
            rows.append("<tr><td colspan='5' style='color:#485c73;font-style:italic'>Intervention forfaitaire sans pièce détachée facturée.</td></tr>");
        } else {
            for (PieceRechange p : i.getPieces()) {
                int q = p.getQuantite() != null ? p.getQuantite() : 0;
                double pu = p.getPrixUnitaire() != null ? p.getPrixUnitaire() : 0.0;
                rows.append("<tr><td><strong>").append(esc(p.getReference())).append("</strong></td><td>")
                        .append(esc(p.getDesignation())).append("</td><td align='right'>").append(q)
                        .append("</td><td align='right'>").append(money(pu)).append(" DT</td><td align='right'><strong>")
                        .append(money(q * pu)).append(" DT</strong></td></tr>");
            }
        }
        String html = "<!DOCTYPE html><html><head><meta charset='utf-8'>"
                + "<style>body{font-family:Segoe UI,Arial,sans-serif;color:#071e3a;margin:28px;}"
                + ".banner{background:#071e3a;color:#fff;padding:18px 22px;border-bottom:4px solid #ce0023;}"
                + ".banner h1{margin:0;font-size:20px;} .sub{color:#cddff3;font-size:12px;margin-top:4px;}"
                + ".box{background:#f5f8fc;border:1px solid #d9e3ee;padding:12px 16px;margin-top:14px;}"
                + "table{width:100%;border-collapse:collapse;margin-top:10px;}"
                + "th{background:#071e3a;color:#fff;padding:8px;text-align:left;font-size:12px;}"
                + "td{border:1px solid #d9e3ee;padding:8px;font-size:13px;}"
                + ".total{background:#fff0f2;border:1px solid #ce0023;padding:12px 16px;margin-top:14px;font-size:16px;font-weight:bold;color:#a9001d;}"
                + "</style></head><body>"
                + "<div class='banner'><h1>DRIVEAWAY — RAPPORT D'INTERVENTION N° OR-" + String.format("%04d", i.getId()) + "</h1>"
                + "<div class='sub'>Service Maintenance & Entretien · Statut : " + esc(statutLabel(i.getStatut()))
                + " · Édité le " + LocalDateTime.now().format(DT_FMT) + "</div></div>"
                + "<div class='box'><strong>Véhicule :</strong> " + esc(ctx.vehiculeLibelle) + " (" + esc(ctx.immatriculation) + ")<br>"
                + "<strong>Type :</strong> " + esc(typeLabel(i.getType())) + " · <strong>Date :</strong> "
                + (i.getDateIntervention() != null ? i.getDateIntervention().format(DT_FMT) : "—") + "<br>"
                + "<strong>Kilométrage :</strong> " + (i.getKilometrage() != null ? i.getKilometrage() + " km" : "—")
                + " · <strong>Garage :</strong> " + esc(display(i.getGarageNom())) + "</div>"
                + "<div class='box'><strong>Diagnostic & Travaux :</strong><br>" + esc(describeInterventionWork(i)) + "</div>"
                + "<h3>Pièces de rechange & fournitures</h3>"
                + "<table><tr><th>Référence</th><th>Désignation</th><th>Qté</th><th>PU</th><th>Sous-total</th></tr>"
                + rows + "</table>"
                + "<div class='total'>Sous-total pièces : " + money(ctx.piecesTotal) + " DT · Main-d'œuvre : "
                + money(ctx.laborTotal) + " DT · COÛT TOTAL TTC : " + money(ctx.grandTotal) + " DT</div>"
                + "<div class='box'><strong>Indicateur TCO :</strong> " + ctx.nbInterventions + " intervention(s) · Cumul : "
                + money(ctx.tco) + " DT / seuil 3 000,00 DT</div>"
                + "<table style='margin-top:28px'><tr><td width='50%' height='70' valign='top'><strong>Visa Responsable DriveAway</strong></td>"
                + "<td width='50%' height='70' valign='top'><strong>Cachet & Signature Garage</strong></td></tr></table>"
                + "</body></html>";
        return html.getBytes(StandardCharsets.UTF_8);
    }

    private ReportContext buildReportContext(Intervention i) {
        String vehLib = "Véhicule #" + i.getVehiculeId();
        String immat = "N/A";
        try {
            if (vehiculeClient != null && i.getVehiculeId() != null) {
                VehiculeDTO v = vehiculeClient.getVehiculeById(i.getVehiculeId());
                if (v != null && v.marque() != null && !"Inconnu".equalsIgnoreCase(v.marque())) {
                    vehLib = v.marque() + " " + display(v.modele()) + " (#" + i.getVehiculeId() + ")";
                }
                if (v != null && v.immatriculation() != null && !"N/A".equalsIgnoreCase(v.immatriculation())) {
                    immat = v.immatriculation();
                }
            }
        } catch (Exception ignored) {
            // Mode dégradé si vehicule-service indisponible
        }

        List<Intervention> history = interventionRepository.findByVehiculeId(i.getVehiculeId());
        double tco = history.stream().mapToDouble(x -> x.getCoutTotal() != null ? x.getCoutTotal() : 0.0).sum();
        List<Immobilisation> immos = immobilisationRepository.findByVehiculeId(i.getVehiculeId());
        Immobilisation activeImmo = immos.stream().filter(im -> im.getStatut() == StatutImmobilisation.ACTIVE).findFirst().orElse(null);
        int activeAlerts = alertRepository.findByVehiculeIdAndResolvedFalse(i.getVehiculeId()).size();

        double piecesTotal = (i.getPieces() != null ? i.getPieces() : List.<PieceRechange>of()).stream()
                .mapToDouble(p -> (p.getQuantite() != null ? p.getQuantite() : 0) * (p.getPrixUnitaire() != null ? p.getPrixUnitaire() : 0.0))
                .sum();
        double grandTotal = i.getCoutTotal() != null ? i.getCoutTotal() : piecesTotal;
        double laborTotal = Math.max(0.0, grandTotal - piecesTotal);

        return new ReportContext(vehLib, immat, activeImmo != null,
                activeImmo != null ? activeImmo.getMotif() : null,
                history.size(), tco, activeAlerts, piecesTotal, laborTotal, grandTotal);
    }

    private String describeInterventionWork(Intervention i) {
        if (i.getType() == null) return "Opération générale de maintenance et contrôle de sécurité.";
        return switch (i.getType()) {
            case VIDANGE -> "Vidange complète de l'huile moteur, remplacement du filtre à huile, contrôle des niveaux et réinitialisation de l'indicateur d'entretien.";
            case FREINS -> "Contrôle et remplacement des éléments de freinage (plaquettes/disques), vérification du liquide de frein et test d'efficacité.";
            case PNEUS -> "Inspection, montage/équilibrage des pneumatiques, contrôle de la géométrie et réglage de la pression constructeur.";
            case MOTEUR -> "Diagnostic moteur approfondi, remplacement des organes défectueux et test de fonctionnement en charge.";
            case PREVENTIVE -> "Entretien préventif périodique multi-points conforme au carnet constructeur avant remise en location.";
            case CURATIVE -> "Intervention curative suite à panne signalée afin de rétablir la fiabilité mécanique du véhicule.";
            case CORRECTIVE -> "Maintenance corrective ciblée avec contrôle qualité complet avant remise à la flotte.";
        };
    }

    private String typeLabel(TypeIntervention type) {
        if (type == null) return "Maintenance";
        return switch (type) {
            case VIDANGE -> "Vidange & Filtration";
            case FREINS -> "Système de Freinage";
            case PNEUS -> "Pneumatiques & Géométrie";
            case MOTEUR -> "Mécanique Moteur";
            case PREVENTIVE -> "Maintenance Préventive";
            case CURATIVE -> "Réparation Curative";
            case CORRECTIVE -> "Maintenance Corrective";
        };
    }

    private String statutLabel(StatutIntervention statut) {
        if (statut == null) return "Planifiée";
        return switch (statut) {
            case PLANIFIEE -> "Planifiée";
            case EN_COURS -> "En cours";
            case TERMINEE -> "Terminée & Validée";
            case ANNULEE -> "Annulée";
        };
    }

    private PdfPCell styledCardCell() {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(PAPER);
        cell.setBorderColor(LINE);
        cell.setPadding(10);
        return cell;
    }

    private PdfPCell dataCell(String text, Font font, Color bg, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(bg);
        c.setBorderColor(LINE);
        c.setPadding(6.5f);
        c.setHorizontalAlignment(align);
        return c;
    }

    private PdfPCell finCell(String text, Font font, Color bg, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(bg);
        c.setBorderColor(LINE);
        c.setPadding(7.5f);
        c.setHorizontalAlignment(align);
        return c;
    }

    private PdfPCell signatureCell(String title, String hint, Font fTitle, Font fHint) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(LINE);
        c.setBackgroundColor(Color.WHITE);
        c.setPadding(10);
        c.setMinimumHeight(68);
        c.addElement(new Paragraph(title, fTitle));
        c.addElement(spacer(4));
        c.addElement(new Paragraph(hint, fHint));
        return c;
    }

    private Paragraph kvLine(String label, String val, Font fLabel, Font fVal) {
        Paragraph p = new Paragraph();
        p.add(new Phrase(label + " ", fLabel));
        p.add(new Phrase(val, fVal));
        p.setSpacingAfter(2);
        return p;
    }

    private Paragraph spacer(float h) {
        Paragraph p = new Paragraph(" ");
        p.setLeading(h);
        p.setSpacingBefore(0);
        p.setSpacingAfter(0);
        return p;
    }

    private String money(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private String esc(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private record ReportContext(
            String vehiculeLibelle,
            String immatriculation,
            boolean immoActive,
            String immoMotif,
            int nbInterventions,
            double tco,
            int activeAlerts,
            double piecesTotal,
            double laborTotal,
            double grandTotal
    ) {}

    public byte[] repairOrderCsv(Long interventionId) {
        Intervention i = interventionRepository.findById(interventionId).orElseThrow();
        StringBuilder csv = new StringBuilder("intervention_id,vehicule_id,type,statut,date,kilometrage,garage,cout_total,reference,designation,quantite,prix_unitaire\n");
        if (i.getPieces().isEmpty())
            csv.append(i.getId()).append(",").append(i.getVehiculeId()).append(",").append(i.getType()).append(",")
                    .append(i.getStatut()).append(",").append(i.getDateIntervention()).append(",").append(i.getKilometrage())
                    .append(",").append(i.getGarageNom()).append(",").append(i.getCoutTotal()).append(",,,,,\n");
        else for (PieceRechange p : i.getPieces())
            csv.append(i.getId()).append(",").append(i.getVehiculeId()).append(",").append(i.getType()).append(",")
                    .append(i.getStatut()).append(",").append(i.getDateIntervention()).append(",").append(i.getKilometrage())
                    .append(",").append(i.getGarageNom()).append(",").append(i.getCoutTotal()).append(",")
                    .append(p.getReference()).append(",").append(p.getDesignation()).append(",").append(p.getQuantite())
                    .append(",").append(p.getPrixUnitaire()).append("\n");
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] qrCode(Long vehicleId) throws Exception {
        Map<String, Object> history = healthHistory(vehicleId);
        StringBuilder text = new StringBuilder("DRIVEAWAY - CARNET DE SANTE\n");
        appendQrLine(text, "Vehicule", vehicleId);
        appendQrLine(text, "Score sante", history.get("score") + "/100");
        appendQrLine(text, "Etat", history.get("status"));
        appendQrLine(text, "TCO", history.get("tco") + " DT");
        appendQrLine(text, "Estimation", history.get("estimated"));

        Object interventions = history.get("interventions");
        if (interventions instanceof List<?> list) {
            text.append("\nINTERVENTIONS (").append(list.size()).append(")\n");
            for (Object item : list) {
                if (item instanceof Intervention intervention) {
                    text.append("\n#").append(display(intervention.getId())).append('\n');
                    appendQrLine(text, "Type", intervention.getType());
                    appendQrLine(text, "Statut", intervention.getStatut());
                    appendQrLine(text, "Date", intervention.getDateIntervention());
                    appendQrLine(text, "Kilometrage", intervention.getKilometrage());
                    appendQrLine(text, "Garage", intervention.getGarageNom());
                    appendQrLine(text, "Cout", intervention.getCoutTotal() + " DT");
                    text.append("Pieces:\n");
                    for (PieceRechange piece : intervention.getPieces()) {
                        text.append("- ").append(display(piece.getReference())).append(" | ")
                                .append(display(piece.getDesignation())).append(" | qte ")
                                .append(display(piece.getQuantite())).append(" | ")
                                .append(display(piece.getPrixUnitaire())).append(" DT\n");
                    }
                }
            }
        }

        Object immobilisations = history.get("immobilisations");
        if (immobilisations instanceof List<?> list) {
            text.append("\nIMMOBILISATIONS (").append(list.size()).append(")\n");
            for (Object item : list) {
                if (item instanceof Immobilisation immobilisation) {
                    text.append("\n#").append(display(immobilisation.getId())).append('\n');
                    appendQrLine(text, "Intervention", immobilisation.getInterventionId());
                    appendQrLine(text, "Statut", immobilisation.getStatut());
                    appendQrLine(text, "Motif", immobilisation.getMotif());
                    appendQrLine(text, "Debut", immobilisation.getDateDebut());
                    appendQrLine(text, "Fin prevue", immobilisation.getDateFinPrevue());
                }
            }
        }

        Object alerts = history.get("alerts");
        if (alerts instanceof List<?> list) {
            text.append("\nALERTES ACTIVES (").append(list.size()).append(")\n");
            for (Object item : list) {
                if (item instanceof MaintenanceAlert alert) {
                    text.append("\n#").append(display(alert.getId())).append('\n');
                    appendQrLine(text, "Operation", alert.getOperation());
                    appendQrLine(text, "Type", alert.getTypeAlerte());
                    appendQrLine(text, "Priorite", alert.getPriorite());
                    appendQrLine(text, "Message", alert.getMessage());
                    appendQrLine(text, "Kilometrage actuel", alert.getCurrentKm());
                    appendQrLine(text, "Prochaine echeance", alert.getNextKm());
                    appendQrLine(text, "Retard km", alert.getRetardKm());
                    appendQrLine(text, "Creee le", alert.getCreatedAt());
                }
            }
        }

        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L);
        BitMatrix matrix = new QRCodeWriter().encode(text.toString(), BarcodeFormat.QR_CODE, 900, 900, hints);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(matrix, "PNG", out);
        return out.toByteArray();
    }

    private void appendQrLine(StringBuilder text, String label, Object value) {
        text.append(label).append(" : ").append(display(value)).append('\n');
    }

    private String display(Object value) {
        return value != null ? value.toString() : "-";
    }

    @Transactional(readOnly = true)
    public Map<String,Object> healthHistory(Long vehicleId) {
        List<Intervention> interventions = interventionRepository.findByVehiculeId(vehicleId);
        List<Immobilisation> immobilisations = immobilisationRepository.findByVehiculeId(vehicleId);
        List<MaintenanceAlert> alerts = alertRepository.findByVehiculeIdAndResolvedFalse(vehicleId);
        double tco = interventions.stream().mapToDouble(i -> i.getCoutTotal() != null ? i.getCoutTotal() : 0).sum();
        Intervention last = interventions.stream().max(Comparator.comparing(Intervention::getDateIntervention,
                Comparator.nullsLast(Comparator.naturalOrder()))).orElse(null);
        int score = 100;
        score -= (int) immobilisations.stream().filter(i -> i.getStatut() == StatutImmobilisation.ACTIVE).count() * 10;
        score -= (int) interventions.stream().filter(i -> i.getStatut() == StatutIntervention.EN_COURS).count() * 8;
        score -= alerts.size() * 4;
        if (tco > 1000) score -= (int) Math.min(20, (tco - 1000) / 500);
        score = Math.max(0, Math.min(100, score));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("vehiculeId", vehicleId);
        result.put("score", score);
        result.put("status", score >= 80 ? "BON_ETAT" : score >= 60 ? "A_SURVEILLER" : "URGENT");
        result.put("estimated", true);
        result.put("tco", tco);
        result.put("lastIntervention", last);
        result.put("interventions", interventions);
        result.put("immobilisations", immobilisations);
        result.put("alerts", alerts);
        return result;
    }

    public List<Quote> quotes(Long interventionId) { return quoteRepository.findByInterventionId(interventionId); }
    public Quote saveQuote(Quote quote) {
        if (quote.getPrixTotal() == null)
            quote.setPrixTotal((quote.getPrixPieces() != null ? quote.getPrixPieces() : 0)
                    + (quote.getMainOeuvre() != null ? quote.getMainOeuvre() : 0));
        return quoteRepository.save(quote);
    }
    public Quote recommend(Long interventionId) {
        List<Quote> quotes = quoteRepository.findByInterventionId(interventionId);
        if (quotes.isEmpty())
            throw new ResourceNotFoundException("Aucun devis pour l'intervention " + interventionId);
        return quotes.stream().max(Comparator.comparingDouble(q ->
                (q.getPrixTotal() != null ? -q.getPrixTotal() * .4 : 0)
                        + (q.getDelaiJours() != null ? -q.getDelaiJours() * .25 : 0)
                        + (q.getQualiteGarage() != null ? q.getQualiteGarage() * .25 : 0)
                        + (q.getGarantieMois() != null ? q.getGarantieMois() * .1 : 0))).orElseThrow();
    }
    public Quote selectQuote(Long quoteId) {
        Quote quote = quoteRepository.findById(quoteId).orElseThrow();
        quoteRepository.findByInterventionId(quote.getInterventionId()).forEach(q -> {
            q.setSelected(false); quoteRepository.save(q);
        });
        quote.setSelected(true);
        return quoteRepository.save(quote);
    }
}
