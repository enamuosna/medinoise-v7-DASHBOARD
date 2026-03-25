package sn.medinoise.caisse.dao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.model.Inventaire;
import sn.medinoise.caisse.model.LigneInventaire;
import sn.medinoise.caisse.model.MouvementStock;

import java.sql.*;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DAO Inventaires physiques
 * Gère la création, mise à jour, validation et ajustements de stock automatiques
 */
public class InventaireDAO {

    private static final Logger log = LoggerFactory.getLogger(InventaireDAO.class);
    private final StockDAO stockDAO = new StockDAO();

    // ─────────────────────────────────────────────────────────
    //  LECTURE
    // ─────────────────────────────────────────────────────────
    public List<Inventaire> findAll() {
        List<Inventaire> list = new ArrayList<>();
        String sql = """
            SELECT i.*, e.nom AS entrepot_nom,
                   u.nom||' '||u.prenom AS resp_nom
            FROM inventaires i
            JOIN entrepots e ON e.id = i.entrepot_id
            JOIN utilisateurs u ON u.id = i.responsable_id
            ORDER BY i.date_debut DESC
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapperHeader(rs));
        } catch (SQLException e) { log.error("findAll inventaires: {}", e.getMessage(), e); }
        return list;
    }

    public Optional<Inventaire> findById(int id) {
        String sql = """
            SELECT i.*, e.nom AS entrepot_nom,
                   u.nom||' '||u.prenom AS resp_nom
            FROM inventaires i
            JOIN entrepots e ON e.id = i.entrepot_id
            JOIN utilisateurs u ON u.id = i.responsable_id
            WHERE i.id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Inventaire inv = mapperHeader(rs);
                    inv.setLignes(findLignes(id));
                    return Optional.of(inv);
                }
            }
        } catch (SQLException e) { log.error("findById inventaire: {}", e.getMessage(), e); }
        return Optional.empty();
    }

    public List<LigneInventaire> findLignes(int inventaireId) {
        List<LigneInventaire> list = new ArrayList<>();
        String sql = """
            SELECT li.*, p.reference AS prod_ref, p.designation AS prod_nom,
                   f.libelle AS fam_nom, c.libelle AS cat_nom,
                   COALESCE(s.cout_moyen, 0) AS cout_moyen
            FROM lignes_inventaire li
            JOIN produits p ON p.id = li.produit_id
            LEFT JOIN categories c ON c.id = p.categorie_id
            LEFT JOIN familles f ON f.id = c.famille_id
            LEFT JOIN stocks s ON s.produit_id = p.id AND s.entrepot_id = 1
            WHERE li.inventaire_id = ?
            ORDER BY f.libelle, p.designation
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, inventaireId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapperLigne(rs));
            }
        } catch (SQLException e) { log.error("findLignes inventaire: {}", e.getMessage(), e); }
        return list;
    }

    // ─────────────────────────────────────────────────────────
    //  CRÉATION : Initialise toutes les lignes depuis le stock actuel
    // ─────────────────────────────────────────────────────────
    public int creer(Inventaire inv) {
        String sqlInv = """
            INSERT INTO inventaires (reference, entrepot_id, responsable_id, observations)
            VALUES (?, ?, ?, ?)
            """;
        String sqlLignes = """
            INSERT INTO lignes_inventaire (inventaire_id, produit_id, quantite_theorique)
            SELECT ?, p.id, COALESCE(s.quantite, 0)
            FROM produits p
            LEFT JOIN stocks s ON s.produit_id = p.id AND s.entrepot_id = ?
            WHERE p.actif = TRUE
            ORDER BY p.designation
            """;
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int invId;
                try (PreparedStatement ps = conn.prepareStatement(sqlInv, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, inv.getReference());
                    ps.setInt(2, inv.getEntrepotId());
                    ps.setInt(3, inv.getResponsableId());
                    ps.setString(4, inv.getObservations());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); invId = rs.getInt(1); }
                }
                // Générer toutes les lignes avec les quantités théoriques actuelles
                try (PreparedStatement ps = conn.prepareStatement(sqlLignes)) {
                    ps.setInt(1, invId);
                    ps.setInt(2, inv.getEntrepotId() > 0 ? inv.getEntrepotId() : 1);
                    ps.executeUpdate();
                }
                conn.commit();
                log.info("Inventaire {} créé avec id={}", inv.getReference(), invId);
                return invId;
            } catch (SQLException e) { conn.rollback(); throw e; }
            finally { conn.setAutoCommit(true); }
        } catch (SQLException e) { log.error("Création inventaire: {}", e.getMessage(), e); return -1; }
    }

    // ─────────────────────────────────────────────────────────
    //  MISE À JOUR D'UNE LIGNE (saisie quantité physique)
    // ─────────────────────────────────────────────────────────
    public boolean mettreAJourLigne(int ligneId, java.math.BigDecimal qtePhysique, String obs) {
        String sql = """
            UPDATE lignes_inventaire
            SET quantite_physique = ?, observations = ?
            WHERE id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBigDecimal(1, qtePhysique);
            ps.setString(2, obs);
            ps.setInt(3, ligneId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { log.error("mettreAJourLigne inventaire: {}", e.getMessage(), e); return false; }
    }

    // ─────────────────────────────────────────────────────────
    //  VALIDATION : Génère les ajustements de stock pour tous les écarts
    // ─────────────────────────────────────────────────────────
    public ValidationResult valider(int inventaireId, int utilisateurId) {
        ValidationResult result = new ValidationResult();
        Optional<Inventaire> optInv = findById(inventaireId);
        if (optInv.isEmpty()) { result.message = "Inventaire introuvable."; return result; }
        Inventaire inv = optInv.get();

        if (inv.getStatut() != Inventaire.Statut.EN_COURS) {
            result.message = "Cet inventaire a déjà été " + inv.getStatut().getLibelle().toLowerCase() + ".";
            return result;
        }

        long nbComptees = inv.getLignes().stream().filter(LigneInventaire::isComptee).count();
        if (nbComptees == 0) {
            result.message = "Aucune ligne n'a été comptée. Saisissez les quantités physiques d'abord.";
            return result;
        }

        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String refInv = "INV-" + inv.getReference();

                for (LigneInventaire ligne : inv.getLignes()) {
                    if (!ligne.isComptee()) continue;
                    java.math.BigDecimal ecart = ligne.getEcart();
                    if (ecart.compareTo(java.math.BigDecimal.ZERO) == 0) { result.nbSansEcart++; continue; }

                    // Créer mouvement d'ajustement
                    MouvementStock mv = new MouvementStock();
                    mv.setProduitId(ligne.getProduitId());
                    mv.setEntrepotId(inv.getEntrepotId() > 0 ? inv.getEntrepotId() : 1);
                    mv.setTypeMouvement(ecart.compareTo(java.math.BigDecimal.ZERO) > 0
                        ? MouvementStock.TypeMouvement.AJUSTEMENT_POSITIF
                        : MouvementStock.TypeMouvement.AJUSTEMENT_NEGATIF);
                    mv.setQuantite(ecart.abs());
                    mv.setReferenceDoc(refInv);
                    mv.setLibelle("Inventaire physique — " + inv.getReference());
                    mv.setUtilisateurId(utilisateurId);

                    if (stockDAO.enregistrerMouvement(mv)) {
                        result.nbAjustements++;
                    } else {
                        result.nbErreurs++;
                    }
                }

                // Mettre à jour le statut de l'inventaire
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE inventaires SET statut='VALIDE', date_fin=NOW() WHERE id=?")) {
                    ps.setInt(1, inventaireId);
                    ps.executeUpdate();
                }

                conn.commit();
                result.succes = true;
                result.message = String.format(
                    "Inventaire validé : %d ajustement(s) effectué(s), %d article(s) sans écart, %d erreur(s).",
                    result.nbAjustements, result.nbSansEcart, result.nbErreurs);
                log.info("Inventaire {} validé — {} ajustements", inv.getReference(), result.nbAjustements);

            } catch (SQLException e) { conn.rollback(); throw e; }
            finally { conn.setAutoCommit(true); }
        } catch (SQLException e) {
            log.error("Validation inventaire: {}", e.getMessage(), e);
            result.message = "Erreur technique : " + e.getMessage();
        }
        return result;
    }

    public boolean annuler(int inventaireId) {
        String sql = "UPDATE inventaires SET statut='ANNULE' WHERE id=? AND statut='EN_COURS'";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, inventaireId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { log.error("annuler inventaire: {}", e.getMessage(), e); return false; }
    }

    public String genererReference() {
        String sql = "SELECT COUNT(*)+1 AS nb FROM inventaires WHERE EXTRACT(YEAR FROM date_debut)=EXTRACT(YEAR FROM NOW())";
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return String.format("INV-%d-%04d", Year.now().getValue(), rs.getInt("nb"));
        } catch (SQLException e) { log.error("genererReference inventaire", e); }
        return "INV-" + System.currentTimeMillis();
    }

    // ─────────────────────────────────────────────────────────
    //  MAPPERS
    // ─────────────────────────────────────────────────────────
    private Inventaire mapperHeader(ResultSet rs) throws SQLException {
        Inventaire i = new Inventaire();
        i.setId(rs.getInt("id"));
        i.setReference(rs.getString("reference"));
        i.setEntrepotId(rs.getInt("entrepot_id"));
        i.setEntrepotNom(rs.getString("entrepot_nom"));
        i.setResponsableId(rs.getInt("responsable_id"));
        i.setResponsableNom(rs.getString("resp_nom"));
        Timestamp td = rs.getTimestamp("date_debut");
        if (td != null) i.setDateDebut(td.toLocalDateTime());
        Timestamp tf = rs.getTimestamp("date_fin");
        if (tf != null) i.setDateFin(tf.toLocalDateTime());
        i.setStatut(Inventaire.Statut.valueOf(rs.getString("statut")));
        i.setObservations(rs.getString("observations"));
        return i;
    }

    private LigneInventaire mapperLigne(ResultSet rs) throws SQLException {
        LigneInventaire l = new LigneInventaire();
        l.setId(rs.getInt("id"));
        l.setInventaireId(rs.getInt("inventaire_id"));
        l.setProduitId(rs.getInt("produit_id"));
        l.setProduitRef(rs.getString("prod_ref"));
        l.setProduitNom(rs.getString("prod_nom"));
        l.setFamilleNom(rs.getString("fam_nom"));
        l.setCategorieNom(rs.getString("cat_nom"));
        l.setQuantiteTheorique(rs.getBigDecimal("quantite_theorique"));
        l.setQuantitePhysique(rs.getBigDecimal("quantite_physique"));
        l.setCoutMoyen(rs.getBigDecimal("cout_moyen"));
        l.setObservations(rs.getString("observations"));
        return l;
    }

    // ─────────────────────────────────────────────────────────
    //  DTO Résultat de validation
    // ─────────────────────────────────────────────────────────
    public static class ValidationResult {
        public boolean succes = false;
        public String message = "";
        public int nbAjustements = 0;
        public int nbSansEcart   = 0;
        public int nbErreurs     = 0;
    }
}
