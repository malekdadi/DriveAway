package tn.driveaway.billing.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import tn.driveaway.billing.model.Advance;
import tn.driveaway.billing.model.Invoice;
import tn.driveaway.billing.model.StripeCheckout;
import tn.driveaway.billing.model.CheckoutPrice;
import tn.driveaway.billing.model.Stats;

@Repository
public class BillingRepository {
    private static final String INVOICES = """
        SELECT f.*,
          COALESCE((SELECT SUM(c.montant_caution) FROM caution c JOIN paiement p ON p.id=c.paiement_id
            WHERE p.facture_id=f.id AND p.statut='CONFIRME' AND c.statut='BLOQUEE'),0) AS caution_versee,
          (SELECT CASE WHEN MAX(a.id) IS NOT NULL THEN CONCAT('CAU-', MAX(a.id))
                       WHEN MAX(c.id) IS NOT NULL THEN CONCAT('', MAX(c.id)) END
            FROM caution c JOIN paiement p ON p.id=c.paiement_id LEFT JOIN caution_avance a ON a.paiement_id=p.id
            WHERE p.facture_id=f.id AND p.statut='CONFIRME' AND c.statut='BLOQUEE') AS caution_id,
          (SELECT COUNT(*) FROM paiement p WHERE p.facture_id=f.id AND p.statut<>'EXPIRE') AS operations,
          l.date_depart, l.date_retour
        FROM facture f LEFT JOIN facture_location l ON l.facture_id=f.id
        """;

    private static final String ADVANCES = """
        SELECT a.*, p.facture_id FROM caution_avance a LEFT JOIN paiement p ON p.id=a.paiement_id
        """;


    private final JdbcTemplate jdbc;

    BillingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Invoice> list(String search, String account, String email) {
        String term = search.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return jdbc.query(INVOICES + """
            WHERE CONCAT_WS(' ', f.numero, f.modele_vehicule, f.email_destinataire) LIKE ? ESCAPE '!'
              AND (? IS NULL OR f.compte_client = ?
                   OR (f.compte_client IS NULL AND LOWER(f.email_destinataire) = LOWER(?)))
            ORDER BY f.date_emission DESC, f.id DESC
            """, this::invoice, "%" + term + "%", account, account, email);
    }

    public Stats stats() {
        return jdbc.queryForObject("""
            SELECT COUNT(*) n, COALESCE(SUM(CASE WHEN reste_a_payer=0 THEN 1 ELSE 0 END),0) paid,
                COALESCE(SUM(montant_total),0) total, COALESCE(SUM(reste_a_payer),0) balance,
                (SELECT COALESCE(SUM(c.montant_caution),0) FROM caution c JOIN paiement p ON p.id=c.paiement_id
                    WHERE c.statut='BLOQUEE' AND p.statut='CONFIRME') deposits
            FROM facture
            """, (rs, row) -> new Stats(rs.getInt("n"), rs.getLong("paid"), rs.getBigDecimal("total"),
                rs.getBigDecimal("deposits"), rs.getBigDecimal("balance")));
    }

    public Optional<Invoice> findInvoice(long id) {
        return jdbc.query(INVOICES + " WHERE f.id=?", this::invoice, id).stream().findFirst();
    }

    public boolean lockInvoice(long id) {
        return !jdbc.queryForList("SELECT id FROM facture WHERE id=? FOR UPDATE", Long.class, id).isEmpty();
    }

    public List<Advance> advances() {
        return jdbc.query(ADVANCES + " ORDER BY a.id DESC", this::advance);
    }

    public Optional<Advance> findAdvance(long id) {
        return jdbc.query(ADVANCES + " WHERE a.id=?", this::advance, id).stream().findFirst();
    }

    public long insertAdvance(String model, BigDecimal amount, LocalDateTime date) {
        return insert("INSERT INTO caution_avance (modele_vehicule,montant,date_depot) VALUES (?,?,?)",
            model, amount, date);
    }

    public boolean attachAdvance(long advanceId, long paymentId) {
        return jdbc.update("UPDATE caution_avance SET paiement_id=? WHERE id=? AND paiement_id IS NULL",
            paymentId, advanceId) == 1;
    }

    public void insertDeposit(long paymentId, BigDecimal amount, LocalDateTime date) {
        jdbc.update("INSERT INTO caution (paiement_id,montant_caution,date_depot,statut) VALUES (?,?,?,'BLOQUEE')",
            paymentId, amount, date);
    }

    public long insertInvoice(String number, String email, String account, String accountEmail,
                              String model, LocalDateTime date,
                              int days, int dailyRate, BigDecimal total) {
        return insertInvoice(number, email, account, accountEmail, model, date, days, dailyRate, total, null);
    }

    public long insertInvoice(String number, String email, String account, String accountEmail,
                              String model, LocalDateTime date,
                              int days, int dailyRate, BigDecimal total, Long reservationId) {
        return insert("""
            INSERT INTO facture (numero,reservation_id,email_destinataire,compte_client,email_compte,modele_vehicule,date_emission,
                nombre_jours,prix_journalier,montant_total,reste_a_payer) VALUES (?,?,?,?,?,?,?,?,?,?,?)
            """, number, reservationId, email, account, accountEmail, model, date, days, dailyRate, total, total);
    }

    public void updateInvoice(long id, String email, String model, int days, int dailyRate, BigDecimal total) {
        updateInvoice(id, email, model, days, dailyRate, total, null);
    }

    public void updateInvoice(long id, String email, String model, int days, int dailyRate, BigDecimal total, Long reservationId) {
        jdbc.update("""
            UPDATE facture SET reservation_id=COALESCE(?, reservation_id), email_destinataire=?,modele_vehicule=?,nombre_jours=?,prix_journalier=?,
                montant_total=?,reste_a_payer=?,statut_envoi_email='EN_ATTENTE' WHERE id=?
            """, reservationId, email, model, days, dailyRate, total, total, id);
    }

    public void saveDates(long id, LocalDate departure, LocalDate returnDate) {
        if (departure == null) {
            jdbc.update("DELETE FROM facture_location WHERE facture_id=?", id);
            return;
        }
        jdbc.update("""
            INSERT INTO facture_location (facture_id,date_depart,date_retour) VALUES (?,?,?)
            ON DUPLICATE KEY UPDATE date_depart=?, date_retour=?
            """, id, departure, returnDate, departure, returnDate);
    }

    public void deleteInvoice(long id) {
        jdbc.update("DELETE FROM facture WHERE id=?", id);
    }

    public List<BigDecimal> recordedCashAmounts(long id, String reference) {
        return jdbc.queryForList("""
            SELECT montant FROM paiement WHERE facture_id=? AND mode_paiement='ESPECES' AND reference_transaction=?
            """, BigDecimal.class, id, reference);
    }

    public void emailStatus(long id, String status) {
        jdbc.update("UPDATE facture SET statut_envoi_email=? WHERE id=?", status, id);
    }

    public List<Long> queuedEmails(String queue) {
        return jdbc.queryForList("""
            SELECT id FROM facture WHERE statut_envoi_email=? AND reste_a_payer=0
            ORDER BY id LIMIT 20
            """, Long.class, queue);
    }

    public Optional<StripeCheckout> checkout(long id) {
        return jdbc.query("SELECT *, COALESCE(montant_stripe_minor, montant*1000) AS units FROM stripe_checkout WHERE facture_id=?", (rs, row) ->
            new StripeCheckout(id, rs.getString("session_id"), rs.getBigDecimal("montant"),
                rs.getString("etat"), new CheckoutPrice(rs.getString("devise_stripe"), rs.getLong("units"))), id).stream().findFirst();
    }

    public Optional<Long> checkoutInvoice(String session) {
        return jdbc.queryForList("SELECT facture_id FROM stripe_checkout WHERE session_id=?",
            Long.class, session).stream().findFirst();
    }

    public void openCheckout(long id, String session, BigDecimal amount, CheckoutPrice price) {
        if (jdbc.update("""
            UPDATE stripe_checkout SET session_id=?, montant=?, etat='OPEN', devise_stripe=?, montant_stripe_minor=?
            WHERE facture_id=? AND etat='EXPIRED'
            """, session, amount, price.currency(), price.minorUnits(), id) == 0) {
            jdbc.update("""
                INSERT INTO stripe_checkout(facture_id,session_id,montant,etat,devise_stripe,montant_stripe_minor)
                VALUES (?,?,?,'OPEN',?,?)
                """, id, session, amount, price.currency(), price.minorUnits());
        }
    }

    public boolean closeCheckout(String session, String intent) {
        return jdbc.update("""
            UPDATE stripe_checkout SET etat=?, payment_intent=? WHERE session_id=? AND etat='OPEN'
            """, intent == null ? "EXPIRED" : "PAID", intent, session) == 1;
    }

    public boolean hasUnresolvedPayment(long id) {
        return !jdbc.queryForList("SELECT id FROM paiement WHERE facture_id=? AND statut='EN_ATTENTE'",
            Long.class, id).isEmpty();
    }

    public long insertPayment(long id, BigDecimal amount, LocalDateTime date, String mode, String ref, String status) {
        return insert("""
            INSERT INTO paiement (facture_id,montant,date_paiement,mode_paiement,reference_transaction,statut)
                VALUES (?,?,?,?,?,?)
            """, id, amount, date, mode, ref, status);
    }

    public boolean reduceBalance(long id, BigDecimal amount, String settledEmailStatus) {
        return jdbc.update("""
            UPDATE facture SET statut_envoi_email=CASE WHEN reste_a_payer=? THEN ? ELSE statut_envoi_email END,
                reste_a_payer=reste_a_payer-? WHERE id=? AND reste_a_payer>=?
            """, amount, settledEmailStatus, amount, id, amount) == 1;
    }

    private long insert(String sql, Object... values) {
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, new String[] {"id"});
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    private Invoice invoice(ResultSet rs, int row) throws SQLException {
        return new Invoice(rs.getLong("id"), rs.getString("numero"), rs.getString("email_destinataire"),
            rs.getString("modele_vehicule"), rs.getObject("date_emission", LocalDateTime.class),
            rs.getInt("nombre_jours"), rs.getBigDecimal("prix_journalier"), rs.getBigDecimal("montant_total"),
            rs.getBigDecimal("reste_a_payer"), rs.getString("statut_envoi_email"), rs.getBigDecimal("caution_versee"),
            rs.getString("caution_id"), rs.getLong("operations"),
            rs.getObject("date_depart", LocalDate.class), rs.getObject("date_retour", LocalDate.class),
            rs.getString("compte_client"), rs.getString("email_compte"),
            rs.getObject("reservation_id", Long.class));
    }

    private Advance advance(ResultSet rs, int row) throws SQLException {
        return new Advance(rs.getLong("id"), rs.getString("modele_vehicule"), rs.getBigDecimal("montant"),
            rs.getObject("date_depot", LocalDateTime.class), rs.getObject("facture_id", Long.class));
    }
}
