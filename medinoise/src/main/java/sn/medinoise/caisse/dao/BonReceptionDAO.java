package sn.medinoise.caisse.dao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.model.BonReception;
import sn.medinoise.caisse.model.LigneBonReception;

import java.sql.*;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DAO Bons de Réception
 * Transactions : BR + lignes + mise à jour stock + écriture comptable auto
 */
public class BonReceptionDAO {

    private static final Logger log = LoggerFactory.getLogger(BonReceptionDAO.class);

    // ─────────────────────────────────────────────────────────
    //  LECTURE
    // ─────────────────────────────────────────────────────────
    public List<BonReception> findAll() {
        List<BonReception> list = new ArrayList<>();
        String sql = """
            SELECT br.*, fo.nom AS fourn_nom, bc.numero AS bc_num,
                   u.nom||' '||u.prenom AS recep_nom
            FROM bons_reception br
            JOIN fournisseurs fo ON fo.id = br.fournisseur_id
            LEFT JOIN bons_commande bc ON bc.id = br.bc_id
            JOIN utilisateurs u ON u.id = br.receptionnaire_id
            ORDER BY br.date_reception DESC
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapper(rs));
        } catch (SQLException e) { log.error("findAll BR: {}", e.getMessage(), e); }
        return list;
    }

    public Optional<BonReception> findById(int id) {
        String sql = """
            SELECT br.*, fo.nom AS fourn_nom, bc.numero AS bc_num,
                   u.nom||' '||u.prenom AS recep_nom
            FROM bons_reception br
            JOIN fournisseurs fo ON fo.id = br.fournisseur_id
            LEFT JOIN bons_commande bc ON bc.id = br.bc_id
            JOIN utilisateurs u ON u.id = br.receptionnaire_id
            WHERE br.id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BonReception br = mapper(rs);
                    br.setLignes(findLignes(id));
                    return Optional.of(br);
                }
            }
        } catch (SQLException e) { log.error("findById BR: {}", e.getMessage(), e); }
        return Optional.empty();
    }

    public List<LigneBonReception> findLignes(int brId) {
        List<LigneBonReception> list = new ArrayList<>();
        String sql = """
            SELECT lr.*, p.designation AS prod_nom
            FROM lignes_reception lr
            JOIN produits p ON p.id = lr.produit_id
            WHERE lr.br_id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, brId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LigneBonReception l = new LigneBonReception();
                    l.setId(rs.getInt("id"));
                    l.setBrId(rs.getInt("br_id"));
                    l.setProduitId(rs.getInt("produit_id"));
                    l.setProduitNom(rs.getString("prod_nom"));
                    l.setQuantiteRecue(rs.getBigDecimal("quantite_recue"));
                    l.setQuantiteConforme(rs.getBigDecimal("quantite_conforme"));
                    l.setPrixUnitaireHt(rs.getBigDecimal("prix_unitaire_ht"));
                    l.setTvaTaux(rs.getBigDecimal("tva_taux"));
                    l.setObservations(rs.getString("observations"));
                    list.add(l);
                }
            }
        } catch (SQLException e) { log.error("findLignes BR: {}", e.getMessage(), e); }
        return list;
    }

    // ─────────────────────────────────────────────────────────
    //  SAUVEGARDE (transaction complète)
    //  1. Insérer bon_reception
    //  2. Insérer lignes_reception
    //  3. Mettre à jour stock (quantite + cout moyen pondéré)
    //  4. Insérer mouvement_stock par ligne
    //  5. Mettre à jour quantite_livree dans lignes_commande
    //  6. Créer écriture comptable automatique
    //  7. Mettre à jour statut du BC si complètement livré
    // ─────────────────────────────────────────────────────────
    public int sauvegarder(BonReception br, int comptableId) {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // 1. Bon de Réception
                int brId = insererBR(conn, br);
                br.setId(brId);

                for (LigneBonReception l : br.getLignes()) {
                    l.setBrId(brId);

                    // 2. Ligne réception
                    int lrId = insererLigneBR(conn, l);

                    // 3+4. Mise à jour stock + mouvement
                    mettreAJourStock(conn, l, brId, comptableId);

                    // 5. Maj quantite_livree dans lignes_commande
                    if (l.getLcId() != null && l.getLcId() > 0) {
                        majQuantiteLivree(conn, l.getLcId(), l.getQuantiteConforme());
                    }
                }

                // 6. Écriture comptable automatique
                insererEcritureComptable(conn, br, comptableId);

                // 7. Statut du BC
                if (br.getBcId() != null && br.getBcId() > 0) {
                    mettreAJourStatutBC(conn, br.getBcId());
                }

                conn.commit();
                log.info("Bon Réception #{} sauvegardé — {} FCFA", br.getNumero(), br.getMontantTotal());
                return brId;

            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            log.error("Sauvegarde BR: {}", e.getMessage(), e);
            return -1;
        }
    }

    private int insererBR(Connection conn, BonReception br) throws SQLException {
        String sql = """
            INSERT INTO bons_reception
              (numero, bc_id, fournisseur_id, receptionnaire_id, statut,
               montant_total, numero_bl_fournisseur, observations)
            VALUES (?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, br.getNumero());
            ps.setObject(2, br.getBcId());
            ps.setInt(3, br.getFournisseurId());
            ps.setInt(4, br.getReceptionnaireId());
            ps.setString(5, br.getStatut().name());
            ps.setBigDecimal(6, br.getMontantTotal());
            ps.setString(7, br.getNumeroBLFournisseur());
            ps.setString(8, br.getObservations());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        }
    }

    private int insererLigneBR(Connection conn, LigneBonReception l) throws SQLException {
        String sql = """
            INSERT INTO lignes_reception
              (br_id, produit_id, lc_id, quantite_recue, quantite_conforme,
               prix_unitaire_ht, tva_taux, montant_ht, montant_ttc, observations)
            VALUES (?,?,?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, l.getBrId());
            ps.setInt(2, l.getProduitId());
            ps.setObject(3, l.getLcId());
            ps.setBigDecimal(4, l.getQuantiteRecue());
            ps.setBigDecimal(5, l.getQuantiteConforme());
            ps.setBigDecimal(6, l.getPrixUnitaireHt());
            ps.setBigDecimal(7, l.getTvaTaux());
            ps.setBigDecimal(8, l.getMontantHt());
            ps.setBigDecimal(9, l.getMontantTtc());
            ps.setString(10, l.getObservations());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        }
    }

    private void mettreAJourStock(Connection conn, LigneBonReception l,
                                   int brId, int userId) throws SQLException {
        // Lire stock actuel
        java.math.BigDecimal qteActuelle = java.math.BigDecimal.ZERO;
        java.math.BigDecimal coutMoyen   = java.math.BigDecimal.ZERO;

        String sqlRead = "SELECT quantite, cout_moyen FROM stocks WHERE produit_id=? AND entrepot_id=1";
        try (PreparedStatement ps = conn.prepareStatement(sqlRead)) {
            ps.setInt(1, l.getProduitId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    qteActuelle = rs.getBigDecimal("quantite");
                    coutMoyen   = rs.getBigDecimal("cout_moyen");
                    if (qteActuelle == null) qteActuelle = java.math.BigDecimal.ZERO;
                    if (coutMoyen   == null) coutMoyen   = java.math.BigDecimal.ZERO;
                }
            }
        }

        java.math.BigDecimal qteEntree = l.getQuantiteConforme();
        java.math.BigDecimal nouvelleQte = qteActuelle.add(qteEntree);

        // Coût moyen pondéré
        java.math.BigDecimal nouveauCout = coutMoyen;
        if (l.getPrixUnitaireHt() != null && nouvelleQte.compareTo(java.math.BigDecimal.ZERO) > 0) {
            java.math.BigDecimal valActuelle = qteActuelle.multiply(coutMoyen);
            java.math.BigDecimal valEntree   = qteEntree.multiply(l.getPrixUnitaireHt());
            nouveauCout = valActuelle.add(valEntree)
                .divide(nouvelleQte, 2, java.math.RoundingMode.HALF_UP);
        }

        // UPSERT stock
        String sqlStock = """
            INSERT INTO stocks (produit_id, entrepot_id, quantite, cout_moyen, updated_at)
            VALUES (?,1,?,?,NOW())
            ON CONFLICT (produit_id, entrepot_id) DO UPDATE SET
              quantite   = EXCLUDED.quantite,
              cout_moyen = EXCLUDED.cout_moyen,
              updated_at = NOW()
            """;
        try (PreparedStatement ps = conn.prepareStatement(sqlStock)) {
            ps.setInt(1, l.getProduitId());
            ps.setBigDecimal(2, nouvelleQte);
            ps.setBigDecimal(3, nouveauCout);
            ps.executeUpdate();
        }

        // Mouvement de stock
        String sqlMvt = """
            INSERT INTO mouvements_stock
              (produit_id, entrepot_id, type_mouvement, quantite,
               quantite_avant, quantite_apres, cout_unitaire,
               reference_doc, utilisateur_id, br_id, libelle)
            VALUES (?,1,'ENTREE_ACHAT',?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sqlMvt)) {
            ps.setInt(1, l.getProduitId());
            ps.setBigDecimal(2, qteEntree);
            ps.setBigDecimal(3, qteActuelle);
            ps.setBigDecimal(4, nouvelleQte);
            ps.setBigDecimal(5, l.getPrixUnitaireHt());
            ps.setString(6, "BR-" + brId);
            ps.setInt(7, userId);
            ps.setInt(8, brId);
            ps.setString(9, "Réception marchandises BR-" + brId);
            ps.executeUpdate();
        }
    }

    private void majQuantiteLivree(Connection conn, int lcId, java.math.BigDecimal qte) throws SQLException {
        String sql = "UPDATE lignes_commande SET quantite_livree = quantite_livree + ? WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBigDecimal(1, qte);
            ps.setInt(2, lcId);
            ps.executeUpdate();
        }
    }

    private void insererEcritureComptable(Connection conn, BonReception br,
                                           int comptableId) throws SQLException {
        String sql = """
            INSERT INTO ecritures_comptables
              (numero, type_ecriture, reference_doc, description,
               montant_debit, montant_credit, comptable_id, valide)
            VALUES (?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, "ECR-" + br.getNumero());
            ps.setString(2, "RECEPTION");
            ps.setString(3, br.getNumero());
            ps.setString(4, "Réception marchandises — " + br.getFournisseurNom());
            ps.setBigDecimal(5, br.getMontantTotal()); // Débit matières
            ps.setBigDecimal(6, br.getMontantTotal()); // Crédit fournisseur
            ps.setInt(7, comptableId);
            ps.setBoolean(8, true);
            ps.executeUpdate();
        }
    }

    private void mettreAJourStatutBC(Connection conn, int bcId) throws SQLException {
        // Si toutes les lignes sont complètement livrées → statut LIVRE
        String sqlCheck = """
            SELECT COUNT(*) AS total,
                   SUM(CASE WHEN quantite_livree >= quantite THEN 1 ELSE 0 END) AS livrees
            FROM lignes_commande WHERE bc_id = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sqlCheck)) {
            ps.setInt(1, bcId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int total = rs.getInt("total");
                    int livrees = rs.getInt("livrees");
                    String nouveau = (livrees >= total) ? "LIVRE" : "PARTIELLEMENT_LIVRE";
                    try (PreparedStatement ps2 = conn.prepareStatement(
                            "UPDATE bons_commande SET statut=? WHERE id=?")) {
                        ps2.setString(1, nouveau);
                        ps2.setInt(2, bcId);
                        ps2.executeUpdate();
                    }
                }
            }
        }
    }

    public String genererNumero() {
        String sql = "SELECT COUNT(*)+1 AS nb FROM bons_reception WHERE EXTRACT(YEAR FROM date_reception)=EXTRACT(YEAR FROM NOW())";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return String.format("BR-%d-%04d", Year.now().getValue(), rs.getInt("nb"));
        } catch (SQLException e) { log.error("genererNumero BR", e); }
        return "BR-" + System.currentTimeMillis();
    }

    private BonReception mapper(ResultSet rs) throws SQLException {
        BonReception br = new BonReception();
        br.setId(rs.getInt("id"));
        br.setNumero(rs.getString("numero"));
        int bcId = rs.getInt("bc_id");
        if (!rs.wasNull()) { br.setBcId(bcId); br.setBcNumero(rs.getString("bc_num")); }
        br.setFournisseurId(rs.getInt("fournisseur_id"));
        br.setFournisseurNom(rs.getString("fourn_nom"));
        br.setReceptionnaireId(rs.getInt("receptionnaire_id"));
        br.setReceptionnaireNom(rs.getString("recep_nom"));
        Timestamp ts = rs.getTimestamp("date_reception");
        if (ts != null) br.setDateReception(ts.toLocalDateTime());
        br.setStatut(BonReception.Statut.valueOf(rs.getString("statut")));
        br.setMontantTotal(rs.getBigDecimal("montant_total"));
        br.setNumeroBLFournisseur(rs.getString("numero_bl_fournisseur"));
        br.setObservations(rs.getString("observations"));
        return br;
    }
}
