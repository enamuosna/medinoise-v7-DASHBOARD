package sn.medinoise.caisse.dao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.model.BonCommande;
import sn.medinoise.caisse.model.Fournisseur;
import sn.medinoise.caisse.model.LigneCommande;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BonCommandeDAO {
    private static final Logger log = LoggerFactory.getLogger(BonCommandeDAO.class);

    public List<BonCommande> findAll() {
        List<BonCommande> list = new ArrayList<>();
        String sql = """
            SELECT bc.*, fo.nom AS fourn_nom,
                   u1.nom||' '||u1.prenom AS ordo_nom,
                   u2.nom||' '||u2.prenom AS dem_nom
            FROM bons_commande bc
            JOIN fournisseurs fo ON fo.id = bc.fournisseur_id
            JOIN utilisateurs u1 ON u1.id = bc.ordonnateur_id
            LEFT JOIN utilisateurs u2 ON u2.id = bc.demandeur_id
            ORDER BY bc.date_commande DESC
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapper(rs));
        } catch (SQLException e) { log.error("findAll BC: {}", e.getMessage(), e); }
        return list;
    }

    public List<BonCommande> findByStatut(String statut) {
        List<BonCommande> list = new ArrayList<>();
        String sql = """
            SELECT bc.*, fo.nom AS fourn_nom,
                   u1.nom||' '||u1.prenom AS ordo_nom,
                   u2.nom||' '||u2.prenom AS dem_nom
            FROM bons_commande bc
            JOIN fournisseurs fo ON fo.id = bc.fournisseur_id
            JOIN utilisateurs u1 ON u1.id = bc.ordonnateur_id
            LEFT JOIN utilisateurs u2 ON u2.id = bc.demandeur_id
            WHERE bc.statut = ?
            ORDER BY bc.date_commande DESC
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, statut);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapper(rs));
            }
        } catch (SQLException e) { log.error("findByStatut BC: {}", e.getMessage(), e); }
        return list;
    }

    public Optional<BonCommande> findById(int id) {
        String sql = """
            SELECT bc.*, fo.nom AS fourn_nom,
                   u1.nom||' '||u1.prenom AS ordo_nom,
                   u2.nom||' '||u2.prenom AS dem_nom
            FROM bons_commande bc
            JOIN fournisseurs fo ON fo.id = bc.fournisseur_id
            JOIN utilisateurs u1 ON u1.id = bc.ordonnateur_id
            LEFT JOIN utilisateurs u2 ON u2.id = bc.demandeur_id
            WHERE bc.id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BonCommande bc = mapper(rs);
                    bc.setLignes(findLignes(id));
                    return Optional.of(bc);
                }
            }
        } catch (SQLException e) { log.error("findById BC: {}", e.getMessage(), e); }
        return Optional.empty();
    }

    public List<LigneCommande> findLignes(int bcId) {
        List<LigneCommande> list = new ArrayList<>();
        String sql = """
            SELECT lc.*, p.designation AS prod_nom
            FROM lignes_commande lc
            JOIN produits p ON p.id = lc.produit_id
            WHERE lc.bc_id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bcId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LigneCommande l = new LigneCommande();
                    l.setId(rs.getInt("id"));
                    l.setBcId(rs.getInt("bc_id"));
                    l.setProduitId(rs.getInt("produit_id"));
                    l.setDesignation(rs.getString("prod_nom"));
                    l.setQuantite(rs.getBigDecimal("quantite"));
                    l.setQuantiteLivree(rs.getBigDecimal("quantite_livree"));
                    l.setPrixUnitaireHt(rs.getBigDecimal("prix_unitaire_ht"));
                    l.setTvaTaux(rs.getBigDecimal("tva_taux"));
                    l.setUnite(rs.getString("unite"));
                    list.add(l);
                }
            }
        } catch (SQLException e) { log.error("findLignes BC: {}", e.getMessage(), e); }
        return list;
    }

    public int sauvegarder(BonCommande bc) {
        String sql = """
            INSERT INTO bons_commande
              (numero, fournisseur_id, demandeur_id, ordonnateur_id,
               date_livraison_prevue, statut, montant_ht, montant_tva, montant_ttc,
               conditions_paiement, lieu_livraison, observations, demande_id)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int bcId;
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, bc.getNumero());
                    ps.setInt(2, bc.getFournisseurId());
                    ps.setObject(3, bc.getDemandeurId() > 0 ? bc.getDemandeurId() : null);
                    ps.setInt(4, bc.getOrdinateurId());
                    ps.setObject(5, bc.getDateLivraisonPrevue() != null ?
                        Date.valueOf(bc.getDateLivraisonPrevue()) : null);
                    ps.setString(6, bc.getStatut().name());
                    ps.setBigDecimal(7, bc.getMontantHt());
                    ps.setBigDecimal(8, bc.getMontantTva());
                    ps.setBigDecimal(9, bc.getMontantTtc());
                    ps.setString(10, bc.getConditionsPaiement());
                    ps.setString(11, bc.getLieuLivraison());
                    ps.setString(12, bc.getObservations());
                    ps.setObject(13, bc.getDemandeId());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); bcId = rs.getInt(1); }
                }
                bc.setId(bcId);
                // Lignes
                String sqlL = """
                    INSERT INTO lignes_commande
                      (bc_id, produit_id, designation, quantite, prix_unitaire_ht,
                       tva_taux, montant_ht, montant_ttc, unite)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """;
                try (PreparedStatement ps = conn.prepareStatement(sqlL)) {
                    for (LigneCommande l : bc.getLignes()) {
                        ps.setInt(1, bcId);
                        ps.setInt(2, l.getProduitId());
                        ps.setString(3, l.getDesignation());
                        ps.setBigDecimal(4, l.getQuantite());
                        ps.setBigDecimal(5, l.getPrixUnitaireHt());
                        ps.setBigDecimal(6, l.getTvaTaux());
                        ps.setBigDecimal(7, l.getMontantHt());
                        ps.setBigDecimal(8, l.getMontantTtc());
                        ps.setString(9, l.getUnite());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                conn.commit();
                return bcId;
            } catch (SQLException e) { conn.rollback(); throw e; }
            finally { conn.setAutoCommit(true); }
        } catch (SQLException e) { log.error("Sauvegarde BC: {}", e.getMessage(), e); return -1; }
    }

    public boolean changerStatut(int bcId, String statut) {
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 "UPDATE bons_commande SET statut=? WHERE id=?")) {
            ps.setString(1, statut); ps.setInt(2, bcId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { log.error("changerStatut BC: {}", e.getMessage(), e); return false; }
    }

    public List<Fournisseur> findFournisseurs() {
        List<Fournisseur> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT * FROM fournisseurs WHERE actif=TRUE ORDER BY nom");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Fournisseur f = new Fournisseur(rs.getInt("id"), rs.getString("code"), rs.getString("nom"));
                f.setTelephone(rs.getString("telephone"));
                f.setEmail(rs.getString("email"));
                list.add(f);
            }
        } catch (SQLException e) { log.error("findFournisseurs: {}", e.getMessage(), e); }
        return list;
    }

    public String genererNumero() {
        String sql = "SELECT COUNT(*)+1 AS nb FROM bons_commande WHERE date_commande >= date_trunc('year',NOW())";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return String.format("BC-%s-%04d",
                java.time.Year.now().getValue(), rs.getInt("nb"));
        } catch (SQLException e) { log.error("genererNumero BC", e); }
        return "BC-" + System.currentTimeMillis();
    }

    private BonCommande mapper(ResultSet rs) throws SQLException {
        BonCommande bc = new BonCommande();
        bc.setId(rs.getInt("id"));
        bc.setNumero(rs.getString("numero"));
        bc.setFournisseurId(rs.getInt("fournisseur_id"));
        bc.setFournisseurNom(rs.getString("fourn_nom"));
        bc.setOrdinateurId(rs.getInt("ordonnateur_id"));
        bc.setOrdinateurNom(rs.getString("ordo_nom"));
        bc.setDemandeurNom(rs.getString("dem_nom"));
        Timestamp ts = rs.getTimestamp("date_commande");
        if (ts != null) bc.setDateCommande(ts.toLocalDateTime());
        Date dl = rs.getDate("date_livraison_prevue");
        if (dl != null) bc.setDateLivraisonPrevue(dl.toLocalDate());
        bc.setStatut(BonCommande.Statut.valueOf(rs.getString("statut")));
        bc.setMontantHt(rs.getBigDecimal("montant_ht"));
        bc.setMontantTva(rs.getBigDecimal("montant_tva"));
        bc.setMontantTtc(rs.getBigDecimal("montant_ttc"));
        bc.setConditionsPaiement(rs.getString("conditions_paiement"));
        bc.setObservations(rs.getString("observations"));
        return bc;
    }
}
