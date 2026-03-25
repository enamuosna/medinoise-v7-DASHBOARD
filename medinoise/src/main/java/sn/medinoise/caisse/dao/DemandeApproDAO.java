package sn.medinoise.caisse.dao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.model.DemandeAppro;
import sn.medinoise.caisse.model.LigneDemande;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DemandeApproDAO {
    private static final Logger log = LoggerFactory.getLogger(DemandeApproDAO.class);

    private static final String SELECT_BASE = """
        SELECT da.*, u.nom||' '||u.prenom AS dem_nom,
               u2.nom||' '||u2.prenom AS ordo_nom
        FROM demandes_appro da
        JOIN utilisateurs u ON u.id = da.demandeur_id
        LEFT JOIN utilisateurs u2 ON u2.id = da.ordonnateur_id
        """;

    public List<DemandeAppro> findAll() {
        List<DemandeAppro> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BASE + " ORDER BY da.date_demande DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapper(rs));
        } catch (SQLException e) { log.error("findAll demandes: {}", e.getMessage(), e); }
        return list;
    }

    public List<DemandeAppro> findByDemandeur(int demandeurId) {
        List<DemandeAppro> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 SELECT_BASE + " WHERE da.demandeur_id=? ORDER BY da.date_demande DESC")) {
            ps.setInt(1, demandeurId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapper(rs));
            }
        } catch (SQLException e) { log.error("findByDemandeur: {}", e.getMessage(), e); }
        return list;
    }

    public List<DemandeAppro> findEnAttente() {
        List<DemandeAppro> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 SELECT_BASE + " WHERE da.statut='EN_ATTENTE' ORDER BY da.priorite DESC, da.date_demande");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapper(rs));
        } catch (SQLException e) { log.error("findEnAttente: {}", e.getMessage(), e); }
        return list;
    }

    public Optional<DemandeAppro> findById(int id) {
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BASE + " WHERE da.id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    DemandeAppro d = mapper(rs);
                    d.setLignes(findLignes(id));
                    return Optional.of(d);
                }
            }
        } catch (SQLException e) { log.error("findById demande: {}", e.getMessage(), e); }
        return Optional.empty();
    }

    public List<LigneDemande> findLignes(int demandeId) {
        List<LigneDemande> list = new ArrayList<>();
        String sql = """
            SELECT ld.*, p.designation AS prod_nom
            FROM lignes_demande ld
            JOIN produits p ON p.id = ld.produit_id
            WHERE ld.demande_id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, demandeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LigneDemande l = new LigneDemande();
                    l.setId(rs.getInt("id"));
                    l.setDemandeId(rs.getInt("demande_id"));
                    l.setProduitId(rs.getInt("produit_id"));
                    l.setProduitNom(rs.getString("prod_nom"));
                    l.setQuantiteDemandee(rs.getBigDecimal("quantite_demandee"));
                    l.setQuantiteAccordee(rs.getBigDecimal("quantite_accordee"));
                    l.setUnite(rs.getString("unite"));
                    l.setPrixUnitaireEstime(rs.getBigDecimal("prix_unitaire_estime"));
                    l.setObservations(rs.getString("observations"));
                    list.add(l);
                }
            }
        } catch (SQLException e) { log.error("findLignes demande: {}", e.getMessage(), e); }
        return list;
    }

    public int sauvegarder(DemandeAppro da) {
        String sql = """
            INSERT INTO demandes_appro
              (numero, demandeur_id, service, date_besoin, statut, priorite, motif, observations)
            VALUES (?,?,?,?,?,?,?,?)
            """;
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int daId;
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, da.getNumero());
                    ps.setInt(2, da.getDemandeurId());
                    ps.setString(3, da.getService());
                    ps.setObject(4, da.getDateBesoin() != null ? Date.valueOf(da.getDateBesoin()) : null);
                    ps.setString(5, da.getStatut().name());
                    ps.setString(6, da.getPriorite().name());
                    ps.setString(7, da.getMotif());
                    ps.setString(8, da.getObservations());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); daId = rs.getInt(1); }
                }
                da.setId(daId);
                String sqlL = """
                    INSERT INTO lignes_demande
                      (demande_id, produit_id, quantite_demandee, unite, prix_unitaire_estime, observations)
                    VALUES (?,?,?,?,?,?)
                    """;
                try (PreparedStatement ps = conn.prepareStatement(sqlL)) {
                    for (LigneDemande l : da.getLignes()) {
                        ps.setInt(1, daId);
                        ps.setInt(2, l.getProduitId());
                        ps.setBigDecimal(3, l.getQuantiteDemandee());
                        ps.setString(4, l.getUnite());
                        ps.setBigDecimal(5, l.getPrixUnitaireEstime());
                        ps.setString(6, l.getObservations());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                conn.commit();
                return daId;
            } catch (SQLException e) { conn.rollback(); throw e; }
            finally { conn.setAutoCommit(true); }
        } catch (SQLException e) { log.error("Sauvegarde demande: {}", e.getMessage(), e); return -1; }
    }

    public boolean traiter(int demandeId, String statut, int ordinateurId) {
        String sql = """
            UPDATE demandes_appro
            SET statut=?, ordonnateur_id=?, date_traitement=NOW()
            WHERE id=?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, statut);
            ps.setInt(2, ordinateurId);
            ps.setInt(3, demandeId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { log.error("traiter demande: {}", e.getMessage(), e); return false; }
    }

    public String genererNumero() {
        String sql = "SELECT COUNT(*)+1 AS nb FROM demandes_appro WHERE EXTRACT(YEAR FROM date_demande)=EXTRACT(YEAR FROM NOW())";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return String.format("DA-%s-%04d",
                java.time.Year.now().getValue(), rs.getInt("nb"));
        } catch (SQLException e) { log.error("genererNumero DA", e); }
        return "DA-" + System.currentTimeMillis();
    }

    private DemandeAppro mapper(ResultSet rs) throws SQLException {
        DemandeAppro d = new DemandeAppro();
        d.setId(rs.getInt("id"));
        d.setNumero(rs.getString("numero"));
        d.setDemandeurId(rs.getInt("demandeur_id"));
        d.setDemandeurNom(rs.getString("dem_nom"));
        d.setService(rs.getString("service"));
        d.setMotif(rs.getString("motif"));
        d.setObservations(rs.getString("observations"));
        d.setStatut(DemandeAppro.Statut.valueOf(rs.getString("statut")));
        d.setPriorite(DemandeAppro.Priorite.valueOf(rs.getString("priorite")));
        Timestamp ts = rs.getTimestamp("date_demande");
        if (ts != null) d.setDateDemande(ts.toLocalDateTime());
        Date db = rs.getDate("date_besoin");
        if (db != null) d.setDateBesoin(db.toLocalDate());
        d.setOrdinateurNom(rs.getString("ordo_nom"));
        return d;
    }

    /** Annuler une demande EN_ATTENTE par son demandeur */
    public boolean annuler(int demandeId) {
        String sql = "UPDATE demandes_appro SET statut='ANNULEE' WHERE id=? AND statut='EN_ATTENTE'";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, demandeId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { log.error("annuler demande: {}", e.getMessage(), e); return false; }
    }

    /** Statistiques rapides pour un demandeur */
    public java.util.Map<String, Long> getStatsParStatut(int demandeurId) {
        java.util.Map<String, Long> stats = new java.util.LinkedHashMap<>();
        String sql = """
            SELECT statut, COUNT(*) AS nb
            FROM demandes_appro
            WHERE demandeur_id = ?
            GROUP BY statut
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, demandeurId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) stats.put(rs.getString("statut"), rs.getLong("nb"));
            }
        } catch (SQLException e) { log.error("getStatsParStatut: {}", e.getMessage(), e); }
        return stats;
    }

    /** Recherche full-text dans les demandes d'un demandeur */
    public List<DemandeAppro> rechercherParDemandeur(int demandeurId, String terme, String statut) {
        StringBuilder sql = new StringBuilder(SELECT_BASE)
            .append(" WHERE da.demandeur_id=?");
        List<Object> params = new ArrayList<>();
        params.add(demandeurId);
        if (terme != null && !terme.isBlank()) {
            sql.append(" AND (LOWER(da.numero) LIKE LOWER(?)"
                + " OR LOWER(da.motif) LIKE LOWER(?)"
                + " OR LOWER(da.service) LIKE LOWER(?))"
                + " OR EXISTS (SELECT 1 FROM lignes_demande ld"
                + " JOIN produits p ON p.id=ld.produit_id"
                + " WHERE ld.demande_id=da.id AND LOWER(p.designation) LIKE LOWER(?))");
            String t = "%" + terme + "%";
            params.add(t); params.add(t); params.add(t); params.add(t);
        }
        if (statut != null && !statut.isBlank() && !"TOUS".equals(statut))
            { sql.append(" AND da.statut=?"); params.add(statut); }
        sql.append(" ORDER BY da.date_demande DESC");
        List<DemandeAppro> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i+1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DemandeAppro d = mapper(rs);
                    d.setLignes(findLignes(d.getId()));
                    list.add(d);
                }
            }
        } catch (SQLException e) { log.error("rechercherParDemandeur: {}", e.getMessage(), e); }
        return list;
    }
}
