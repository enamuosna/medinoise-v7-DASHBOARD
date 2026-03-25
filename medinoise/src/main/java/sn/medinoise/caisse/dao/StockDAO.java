package sn.medinoise.caisse.dao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.model.MouvementStock;

import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

public class StockDAO {
    private static final Logger log = LoggerFactory.getLogger(StockDAO.class);

    // ── Stock global
    public List<Map<String,Object>> getStockComplet() {
        List<Map<String,Object>> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM v_stock_complet ORDER BY famille,designation");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    row.put(meta.getColumnName(i), rs.getObject(i));
                list.add(row);
            }
        } catch (SQLException e) { log.error("getStockComplet: {}", e.getMessage(), e); }
        return list;
    }

    public List<Map<String,Object>> getAlertes() {
        List<Map<String,Object>> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM v_stock_alerte ORDER BY quantite");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    row.put(meta.getColumnName(i), rs.getObject(i));
                list.add(row);
            }
        } catch (SQLException e) { log.error("getAlertes: {}", e.getMessage(), e); }
        return list;
    }

    // ── Mouvements
    public List<MouvementStock> findMouvements(Integer produitId, Integer entrepotId, int limit) {
        List<MouvementStock> list = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
            SELECT ms.*, p.designation AS prod_nom, p.reference AS prod_ref,
                   e.nom AS entrepot_nom,
                   u.nom||' '||u.prenom AS user_nom
            FROM mouvements_stock ms
            JOIN produits p ON p.id = ms.produit_id
            JOIN entrepots e ON e.id = ms.entrepot_id
            LEFT JOIN utilisateurs u ON u.id = ms.utilisateur_id
            WHERE 1=1
            """);
        List<Object> params = new ArrayList<>();
        if (produitId != null) { sql.append(" AND ms.produit_id=?"); params.add(produitId); }
        if (entrepotId != null) { sql.append(" AND ms.entrepot_id=?"); params.add(entrepotId); }
        sql.append(" ORDER BY ms.date_mouvement DESC LIMIT ?");
        params.add(limit);

        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i+1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapperMouvement(rs));
            }
        } catch (SQLException e) { log.error("findMouvements: {}", e.getMessage(), e); }
        return list;
    }

    // ── Enregistrer un mouvement + MAJ stock
    public boolean enregistrerMouvement(MouvementStock mv) {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Stock actuel
                BigDecimal qAvant = getQuantiteStock(conn, mv.getProduitId(), mv.getEntrepotId());
                BigDecimal qApres = mv.getTypeMouvement().isEntree()
                    ? qAvant.add(mv.getQuantite())
                    : qAvant.subtract(mv.getQuantite());
                mv.setQuantiteAvant(qAvant);
                mv.setQuantiteApres(qApres);

                // Insérer mouvement
                String sqlM = """
                    INSERT INTO mouvements_stock
                      (produit_id, entrepot_id, type_mouvement, quantite,
                       quantite_avant, quantite_apres, cout_unitaire,
                       reference_doc, utilisateur_id, libelle, observations)
                    VALUES (?,?,?::type_mouvement,?,?,?,?,?,?,?,?)
                    """;
                try (PreparedStatement ps = conn.prepareStatement(sqlM, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, mv.getProduitId());
                    ps.setInt(2, mv.getEntrepotId() > 0 ? mv.getEntrepotId() : 1);
                    ps.setString(3, mv.getTypeMouvement().name());
                    ps.setBigDecimal(4, mv.getQuantite());
                    ps.setBigDecimal(5, qAvant);
                    ps.setBigDecimal(6, qApres);
                    ps.setBigDecimal(7, mv.getCoutUnitaire());
                    ps.setString(8, mv.getReferenceDoc());
                    ps.setObject(9, mv.getUtilisateurId() > 0 ? mv.getUtilisateurId() : null);
                    ps.setString(10, mv.getLibelle());
                    ps.setString(11, mv.getObservations());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) { if(rs.next()) mv.setId(rs.getInt(1)); }
                }

                // MAJ stock
                String sqlS = """
                    INSERT INTO stocks (produit_id, entrepot_id, quantite, cout_moyen, updated_at)
                    VALUES (?, ?, ?, ?, NOW())
                    ON CONFLICT (produit_id, entrepot_id) DO UPDATE
                    SET quantite = ?, updated_at = NOW()
                    """;
                try (PreparedStatement ps = conn.prepareStatement(sqlS)) {
                    ps.setInt(1, mv.getProduitId());
                    ps.setInt(2, mv.getEntrepotId() > 0 ? mv.getEntrepotId() : 1);
                    ps.setBigDecimal(3, qApres);
                    ps.setBigDecimal(4, mv.getCoutUnitaire() != null ? mv.getCoutUnitaire() : BigDecimal.ZERO);
                    ps.setBigDecimal(5, qApres);
                    ps.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException e) { conn.rollback(); throw e; }
            finally { conn.setAutoCommit(true); }
        } catch (SQLException e) { log.error("enregistrerMouvement: {}", e.getMessage(), e); return false; }
    }

    private BigDecimal getQuantiteStock(Connection conn, int produitId, int entrepotId) throws SQLException {
        String sql = "SELECT COALESCE(quantite,0) FROM stocks WHERE produit_id=? AND entrepot_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, produitId);
            ps.setInt(2, entrepotId > 0 ? entrepotId : 1);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    // ── Dashboard consolidé multi-caisse
    public Map<String,Object> getDashboardData() {
        Map<String,Object> data = new LinkedHashMap<>();
        try (Connection c = DatabaseConfig.getConnection()) {
            // CA aujourd'hui
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(montant_ttc),0) FROM ventes WHERE statut='VALIDEE' AND DATE(date_vente)=CURRENT_DATE");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("ca_jour", rs.getBigDecimal(1));
            }
            // CA semaine
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(montant_ttc),0) FROM ventes WHERE statut='VALIDEE' AND date_vente>=date_trunc('week',NOW())");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("ca_semaine", rs.getBigDecimal(1));
            }
            // CA mois
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(montant_ttc),0) FROM ventes WHERE statut='VALIDEE' AND date_vente>=date_trunc('month',NOW())");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("ca_mois", rs.getBigDecimal(1));
            }
            // Nb tickets jour
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM ventes WHERE statut='VALIDEE' AND DATE(date_vente)=CURRENT_DATE");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("nb_tickets_jour", rs.getLong(1));
            }
            // CA par caisse aujourd'hui
            List<Map<String,Object>> parCaisse = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                SELECT ca.nom, COALESCE(SUM(v.montant_ttc),0) AS ca,
                       COUNT(v.id) AS nb_tickets,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='ESPECES' THEN v.montant_paye END),0) AS especes,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='WAVE' THEN v.montant_paye END),0) AS wave,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='ORANGE_MONEY' THEN v.montant_paye END),0) AS om,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='FREE_MONEY' THEN v.montant_paye END),0) AS free
                FROM caisses ca
                LEFT JOIN ventes v ON v.caisse_id=ca.id AND v.statut='VALIDEE' AND DATE(v.date_vente)=CURRENT_DATE
                WHERE ca.actif=TRUE GROUP BY ca.nom ORDER BY ca.nom
                """); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String,Object> r = new LinkedHashMap<>();
                    r.put("caisse", rs.getString("nom"));
                    r.put("ca", rs.getBigDecimal("ca"));
                    r.put("nb_tickets", rs.getLong("nb_tickets"));
                    r.put("especes", rs.getBigDecimal("especes"));
                    r.put("wave", rs.getBigDecimal("wave"));
                    r.put("om", rs.getBigDecimal("om"));
                    r.put("free", rs.getBigDecimal("free"));
                    parCaisse.add(r);
                }
            }
            data.put("par_caisse", parCaisse);

            // Nb alertes stock
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM v_stock_alerte");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("nb_alertes_stock", rs.getLong(1));
            }
            // Nb demandes en attente
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM demandes_appro WHERE statut='EN_ATTENTE'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("nb_demandes_attente", rs.getLong(1));
            }
            // Nb BC en cours
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM bons_commande WHERE statut IN ('ENVOYE','PARTIELLEMENT_LIVRE')");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) data.put("nb_bc_cours", rs.getLong(1));
            }
            // Ventes 7 derniers jours
            List<Map<String,Object>> tendance = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                SELECT DATE(date_vente) AS jour,
                       COALESCE(SUM(montant_ttc),0) AS ca,
                       COUNT(*) AS nb
                FROM ventes WHERE statut='VALIDEE'
                  AND date_vente >= NOW() - INTERVAL '6 days'
                GROUP BY DATE(date_vente) ORDER BY jour
                """); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String,Object> r = new LinkedHashMap<>();
                    r.put("jour", rs.getDate("jour").toLocalDate());
                    r.put("ca", rs.getBigDecimal("ca"));
                    r.put("nb", rs.getLong("nb"));
                    tendance.add(r);
                }
            }
            data.put("tendance_7j", tendance);

            // Top 5 produits semaine
            List<Map<String,Object>> topProduits = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                SELECT p.designation, SUM(lv.quantite) AS qte, SUM(lv.montant_ttc) AS ca
                FROM lignes_vente lv
                JOIN produits p ON p.id=lv.produit_id
                JOIN ventes v ON v.id=lv.vente_id
                WHERE v.statut='VALIDEE' AND v.date_vente>=date_trunc('week',NOW())
                GROUP BY p.designation ORDER BY ca DESC LIMIT 5
                """); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String,Object> r = new LinkedHashMap<>();
                    r.put("produit", rs.getString("designation"));
                    r.put("qte", rs.getBigDecimal("qte"));
                    r.put("ca", rs.getBigDecimal("ca"));
                    topProduits.add(r);
                }
            }
            data.put("top_produits", topProduits);

        } catch (SQLException e) { log.error("getDashboardData: {}", e.getMessage(), e); }
        return data;
    }

    private MouvementStock mapperMouvement(ResultSet rs) throws SQLException {
        MouvementStock m = new MouvementStock();
        m.setId(rs.getInt("id"));
        m.setProduitId(rs.getInt("produit_id"));
        m.setProduitNom(rs.getString("prod_nom"));
        m.setProduitRef(rs.getString("prod_ref"));
        m.setEntrepotId(rs.getInt("entrepot_id"));
        m.setEntrepotNom(rs.getString("entrepot_nom"));
        m.setTypeMouvement(MouvementStock.TypeMouvement.valueOf(rs.getString("type_mouvement")));
        m.setQuantite(rs.getBigDecimal("quantite"));
        m.setQuantiteAvant(rs.getBigDecimal("quantite_avant"));
        m.setQuantiteApres(rs.getBigDecimal("quantite_apres"));
        m.setCoutUnitaire(rs.getBigDecimal("cout_unitaire"));
        m.setReferenceDoc(rs.getString("reference_doc"));
        m.setLibelle(rs.getString("libelle"));
        m.setObservations(rs.getString("observations"));
        m.setUtilisateurNom(rs.getString("user_nom"));
        Timestamp ts = rs.getTimestamp("date_mouvement");
        if (ts != null) m.setDateMouvement(ts.toLocalDateTime());
        return m;
    }

    // ── Recherche mouvements avec filtres période + type
    public List<MouvementStock> findMouvementsFiltres(
            Integer produitId, String typeFamille,
            java.time.LocalDate dateDebut, java.time.LocalDate dateFin,
            String typeFiltre, int limit) {
        List<MouvementStock> list = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
            SELECT ms.*, p.designation AS prod_nom, p.reference AS prod_ref,
                   e.nom AS entrepot_nom,
                   u.nom||' '||u.prenom AS user_nom
            FROM mouvements_stock ms
            JOIN produits p ON p.id = ms.produit_id
            JOIN entrepots e ON e.id = ms.entrepot_id
            LEFT JOIN utilisateurs u ON u.id = ms.utilisateur_id
            LEFT JOIN categories c ON c.id = p.categorie_id
            LEFT JOIN familles f ON f.id = c.famille_id
            WHERE 1=1
            """);
        List<Object> params = new ArrayList<>();
        if (produitId != null && produitId > 0) {
            sql.append(" AND ms.produit_id=?"); params.add(produitId);
        }
        if (typeFamille != null && !typeFamille.isBlank() && !"TOUS".equals(typeFamille)) {
            sql.append(" AND f.code=?"); params.add(typeFamille);
        }
        if (dateDebut != null) {
            sql.append(" AND ms.date_mouvement >= ?");
            params.add(java.sql.Date.valueOf(dateDebut));
        }
        if (dateFin != null) {
            sql.append(" AND ms.date_mouvement < ?");
            params.add(java.sql.Date.valueOf(dateFin.plusDays(1)));
        }
        if (typeFiltre != null) {
            switch (typeFiltre) {
                case "ENTREES"     -> sql.append(" AND ms.type_mouvement IN ('ENTREE_ACHAT','ENTREE_RETOUR','AJUSTEMENT_POSITIF')");
                case "SORTIES"     -> sql.append(" AND ms.type_mouvement IN ('SORTIE_VENTE','SORTIE_TRANSFERT','AJUSTEMENT_NEGATIF')");
                case "AJUSTEMENTS" -> sql.append(" AND ms.type_mouvement IN ('AJUSTEMENT_POSITIF','AJUSTEMENT_NEGATIF')");
                case "INVENTAIRE"  -> sql.append(" AND ms.reference_doc LIKE 'INV-%'");
            }
        }
        sql.append(" ORDER BY ms.date_mouvement DESC LIMIT ?");
        params.add(limit);
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i+1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapperMouvement(rs));
            }
        } catch (SQLException e) { log.error("findMouvementsFiltres: {}", e.getMessage(), e); }
        return list;
    }

    // ── Statistiques de mouvement pour un produit
    public Map<String,Object> getStatsProduit(int produitId) {
        Map<String,Object> stats = new LinkedHashMap<>();
        String sql = """
            SELECT
              COUNT(*) AS nb_mvt,
              COALESCE(SUM(CASE WHEN type_mouvement IN ('ENTREE_ACHAT','ENTREE_RETOUR','AJUSTEMENT_POSITIF') THEN quantite END),0) AS total_entrees,
              COALESCE(SUM(CASE WHEN type_mouvement IN ('SORTIE_VENTE','SORTIE_TRANSFERT','AJUSTEMENT_NEGATIF') THEN quantite END),0) AS total_sorties,
              MIN(date_mouvement) AS premier_mvt,
              MAX(date_mouvement) AS dernier_mvt
            FROM mouvements_stock
            WHERE produit_id = ?
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, produitId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats.put("nb_mvt",       rs.getInt("nb_mvt"));
                    stats.put("total_entrees",rs.getBigDecimal("total_entrees"));
                    stats.put("total_sorties",rs.getBigDecimal("total_sorties"));
                    stats.put("premier_mvt",  rs.getTimestamp("premier_mvt"));
                    stats.put("dernier_mvt",  rs.getTimestamp("dernier_mvt"));
                }
            }
        } catch (SQLException e) { log.error("getStatsProduit: {}", e.getMessage(), e); }
        return stats;
    }

    // ── Valorisation globale du stock
    public Map<String,Object> getValorisation() {
        Map<String,Object> data = new LinkedHashMap<>();
        String sql = """
            SELECT
              COUNT(DISTINCT p.id) AS nb_references,
              COALESCE(SUM(s.quantite),0) AS qtite_totale,
              COALESCE(SUM(s.quantite * COALESCE(s.cout_moyen,0)),0) AS valeur_totale,
              COUNT(CASE WHEN s.quantite <= p.stock_alerte THEN 1 END) AS nb_alertes,
              COUNT(CASE WHEN s.quantite = 0 THEN 1 END) AS nb_ruptures
            FROM produits p
            LEFT JOIN stocks s ON s.produit_id = p.id AND s.entrepot_id = 1
            WHERE p.actif = TRUE
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                data.put("nb_references", rs.getInt("nb_references"));
                data.put("qtite_totale",  rs.getBigDecimal("qtite_totale"));
                data.put("valeur_totale", rs.getBigDecimal("valeur_totale"));
                data.put("nb_alertes",    rs.getInt("nb_alertes"));
                data.put("nb_ruptures",   rs.getInt("nb_ruptures"));
            }
        } catch (SQLException e) { log.error("getValorisation: {}", e.getMessage(), e); }
        return data;
    }

    // ── Graphique consommation 30 jours pour un produit
    public List<Map<String,Object>> getConsommation30j(int produitId) {
        List<Map<String,Object>> list = new ArrayList<>();
        String sql = """
            SELECT DATE(date_mouvement) AS jour,
                   SUM(CASE WHEN type_mouvement IN ('SORTIE_VENTE','SORTIE_TRANSFERT') THEN quantite ELSE 0 END) AS sorties,
                   SUM(CASE WHEN type_mouvement IN ('ENTREE_ACHAT','ENTREE_RETOUR') THEN quantite ELSE 0 END) AS entrees
            FROM mouvements_stock
            WHERE produit_id = ? AND date_mouvement >= CURRENT_DATE - INTERVAL '30 days'
            GROUP BY DATE(date_mouvement) ORDER BY jour
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, produitId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String,Object> row = new LinkedHashMap<>();
                    row.put("jour",    rs.getDate("jour").toLocalDate());
                    row.put("sorties", rs.getBigDecimal("sorties"));
                    row.put("entrees", rs.getBigDecimal("entrees"));
                    list.add(row);
                }
            }
        } catch (SQLException e) { log.error("getConsommation30j: {}", e.getMessage(), e); }
        return list;
    }
}
