package tn.driveaway.billing.config;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Ensures older local MySQL 'driveaway' schemas created prior to recent columns
 * (e.g. caution.montant_caution, facture.reste_a_payer) are non-destructively upgraded at startup.
 */
@Component
class BillingSchemaRepair implements SmartInitializingSingleton {
    private static final Logger LOG = LoggerFactory.getLogger(BillingSchemaRepair.class);
    private final JdbcTemplate jdbc;

    BillingSchemaRepair(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterSingletonsInstantiated() {
        try {
            Boolean isMysql = jdbc.execute((Connection conn) -> {
                String product = conn.getMetaData().getDatabaseProductName();
                return product != null && product.toLowerCase(Locale.ROOT).contains("mysql");
            });
            if (!Boolean.TRUE.equals(isMysql)) {
                return;
            }
            ensureColumn("stripe_checkout", "devise_stripe", "VARCHAR(3) NOT NULL DEFAULT 'tnd'");
            ensureColumn("stripe_checkout", "montant_stripe_minor", "BIGINT DEFAULT NULL");
            ensureColumn("facture", "statut_envoi_email", "VARCHAR(30) NOT NULL DEFAULT 'EN_ATTENTE'");
            ensureColumn("facture", "reservation_id", "BIGINT DEFAULT NULL");
            ensureColumn("facture", "compte_client", "VARCHAR(255) DEFAULT NULL");
            ensureColumn("facture", "email_compte", "VARCHAR(320) DEFAULT NULL");
            ensureColumn("facture", "reste_a_payer", "DECIMAL(10,2) NOT NULL DEFAULT 0.00");
            ensureColumn("paiement", "reference_transaction", "VARCHAR(100) DEFAULT NULL");
            ensureColumn("paiement", "statut", "VARCHAR(30) NOT NULL DEFAULT 'EN_ATTENTE'");
            ensureColumn("caution", "montant_caution", "DECIMAL(10,2) NOT NULL DEFAULT 0.00");
            ensureColumn("caution", "date_depot", "DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP");
            ensureColumn("caution", "statut", "VARCHAR(30) NOT NULL DEFAULT 'BLOQUEE'");
        } catch (Exception ex) {
            LOG.warn("Verification de compatibilite du schema MySQL ignoree: {}", ex.getMessage());
        }
    }

    private void ensureColumn(String table, String column, String definition) throws SQLException {
        Set<String> cols = jdbc.execute((Connection conn) -> {
            Set<String> names = new HashSet<>();
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getColumns(conn.getCatalog(), null, table, null)) {
                while (rs.next()) {
                    String name = rs.getString("COLUMN_NAME");
                    if (name != null) names.add(name.toLowerCase(Locale.ROOT));
                }
            }
            return names;
        });
        if (cols != null && !cols.isEmpty() && !cols.contains(column.toLowerCase(Locale.ROOT))) {
            LOG.info("Ajout de la colonne manquante {}.{}", table, column);
            jdbc.execute("ALTER TABLE `" + table + "` ADD COLUMN `" + column + "` " + definition);
        }
    }
}
