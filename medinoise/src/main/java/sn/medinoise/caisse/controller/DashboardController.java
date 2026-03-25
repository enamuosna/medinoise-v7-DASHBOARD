package sn.medinoise.caisse.controller;

import javafx.animation.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.*;
import javafx.fxml.Initializable;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.*;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.config.DatabaseConfig;
import sn.medinoise.caisse.dao.StockDAO;
import sn.medinoise.caisse.session.SessionManager;
import sn.medinoise.caisse.util.FormatUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URL;
import java.sql.*;
import java.sql.Date;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Tableau de Bord Multi-Caisse — La Médinoise v6
 * ─────────────────────────────────────────────────────────────────
 * 5 onglets :
 *   1. Vue Globale  — KPIs, flux ventes temps réel, top produits
 *   2. Par Caisse   — Cartes live, sessions, tableau consolidé
 *   3. Analyses     — Tendances 30j, heures de pointe, familles, jours
 *   4. Alertes      — Stock, BC en retard, demandes urgentes
 *   5. Rapport      — Génération rapport journalier avec export texte
 *
 * Auto-refresh toutes les 30 secondes en thread background.
 */
public class DashboardController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(DashboardController.class);
    private static final int    REFRESH_SEC = 30;
    private static final DateTimeFormatter FMT_DT =
        DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm:ss");
    private static final DateTimeFormatter FMT_DAY =
        DateTimeFormatter.ofPattern("EEE dd/MM", Locale.FRENCH);
    private static final DateTimeFormatter FMT_MOIS =
        DateTimeFormatter.ofPattern("MMM yyyy", Locale.FRENCH);

    // ── Topbar
    @FXML private Label   lblDateHeure, lblCountdown, lblUser, lblRole, lblStatutDB;
    @FXML private TabPane tabPane;
    @FXML private Tab     tabGlobal, tabCaisses, tabAnalyses, tabAlertes, tabRapport;
    @FXML private Label   lblLegGraphe30;

    // ── Onglet 1 : Vue globale
    @FXML private Label lblCaJour, lblTicketsJour, lblDiffHier;
    @FXML private Label lblCaSemaine, lblMoyJourSem;
    @FXML private Label lblCaMois, lblMoyJourMois;
    @FXML private Label lblCaHier, lblTicketsHier;
    @FXML private Label lblAlertesStock, lblDemandesAttente, lblBcCours;
    @FXML private Label lblValeurStock, lblNbReferences, lblCaissesOuvertes;
    @FXML private VBox  vboxGraphe30, vboxPaiements, vboxTopProduits;
    @FXML private TableView<Map<String,Object>> tvDernieresVentes;
    @FXML private TableColumn<Map<String,Object>,String>
            colVHeure, colVCaisse, colVMt, colVMode, colVClient, colVNbArt;

    // ── Onglet 2 : Par caisse
    @FXML private HBox  hboxCartesCaisses;
    @FXML private TableView<Map<String,Object>> tvCaisses;
    @FXML private TableColumn<Map<String,Object>,String>
            colCStatut, colCNom, colCCa, colCTickets, colCMoyTick,
            colCEspeces, colCWave, colCOm, colCFree, colCCredit;
    @FXML private TableView<Map<String,Object>> tvSessions;
    @FXML private TableColumn<Map<String,Object>,String>
            colSStat, colSCaisse, colSAgent, colSOuvRef, colSFond, colSTotal, colSDuree;

    // ── Onglet 3 : Analyses
    @FXML private VBox vboxGrapheCaisses7j, vboxHeuresPointe;
    @FXML private VBox vboxCompMois, vboxTicketMoyen;
    @FXML private VBox vboxFamilles, vboxJoursSemaine;

    // ── Onglet 4 : Alertes
    @FXML private Label lblNbRuptures, lblNbAlertesFaibles, lblValeurAlertes;
    @FXML private Label lblDemandesAlerte, lblBcEnRetard;
    @FXML private TableView<Map<String,Object>> tvAlertes;
    @FXML private TableColumn<Map<String,Object>,String>
            colAEtat, colARef, colANom, colAFam, colAQte, colASeuil, colACout, colAValeur;
    @FXML private TableView<Map<String,Object>> tvBcRetard;
    @FXML private TableColumn<Map<String,Object>,String>
            colBCNum, colBCFourn, colBCMontant, colBCLivPrev, colBCRetard, colBCStatut;

    // ── Onglet 5 : Rapport
    @FXML private DatePicker dpRapportDate;
    @FXML private VBox vbRapportGenere;
    @FXML private HBox hboxKpiRapport;
    @FXML private TableView<Map<String,Object>> tvRapportCaisses;
    @FXML private TableColumn<Map<String,Object>,String>
            colRCNom, colRCTick, colRCCa, colRCEsp, colRCWave, colRCOm, colRCFree, colRCCred;
    @FXML private TextArea taRapportTexte;

    // ── DAO
    private final StockDAO       stockDAO  = new StockDAO();
    private final SessionManager sm        = SessionManager.getInstance();

    // ── Timelines
    private Timeline tlHorloge, tlCountdown, tlRefresh;
    private int      countdownVal = REFRESH_SEC;

    // ── Données courantes
    private DonneesDashboard donneesCourantes = new DonneesDashboard();

    // ══════════════════════════════════════════════════════════
    //  INIT
    // ══════════════════════════════════════════════════════════
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurerUser();
        configurerHorloge();
        configurerColonnes();
        configurerAutoRefresh();
        dpRapportDate.setValue(LocalDate.now());
        chargerDonneesAsync();
    }

    private void configurerUser() {
        if (sm.getUtilisateurConnecte() != null) {
            lblUser.setText(sm.getUtilisateurConnecte().getNomComplet());
            lblRole.setText(sm.getUtilisateurConnecte().getRole().getLibelle());
        }
    }

    private void configurerHorloge() {
        tlHorloge = new Timeline(new KeyFrame(Duration.seconds(1), e ->
            lblDateHeure.setText(LocalDateTime.now().format(FMT_DT))));
        tlHorloge.setCycleCount(Animation.INDEFINITE);
        tlHorloge.play();
        lblDateHeure.setText(LocalDateTime.now().format(FMT_DT));
    }

    private void configurerAutoRefresh() {
        tlCountdown = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            countdownVal--;
            lblCountdown.setText(countdownVal + "s");
            lblCountdown.setStyle("-fx-font-size:13px; -fx-font-weight:bold; -fx-text-fill:"
                + (countdownVal <= 5 ? "#FFB74D" : "#81C784") + ";");
        }));
        tlCountdown.setCycleCount(Animation.INDEFINITE);

        tlRefresh = new Timeline(new KeyFrame(Duration.seconds(REFRESH_SEC), e -> {
            countdownVal = REFRESH_SEC;
            chargerDonneesAsync();
        }));
        tlRefresh.setCycleCount(Animation.INDEFINITE);

        tlCountdown.play();
        tlRefresh.play();
    }

    // ══════════════════════════════════════════════════════════
    //  COLONNES
    // ══════════════════════════════════════════════════════════
    private void configurerColonnes() {
        // ── Dernières ventes
        colVHeure.setCellValueFactory(c  -> prop(tsSubstr(c.getValue().get("date_vente"), 11, 16)));
        colVCaisse.setCellValueFactory(c -> prop(str(c.getValue().get("caisse"))));
        colVMt.setCellValueFactory(c     -> prop(fcfa(c.getValue().get("montant_ttc"))));
        colVMt.setStyle("-fx-alignment:CENTER-RIGHT;");
        colVMode.setCellFactory(col -> modeBadgeCell());
        colVMode.setCellValueFactory(c   -> prop(""));
        colVClient.setCellValueFactory(c -> prop(nvl2(str(c.getValue().get("client_nom")))));
        colVNbArt.setCellValueFactory(c  -> prop(str(c.getValue().get("nb_articles"))));
        colVNbArt.setStyle("-fx-alignment:CENTER;");

        // ── Tableau caisses (onglet 2)
        colCStatut.setCellFactory(col -> statutCaisseCell());
        colCStatut.setCellValueFactory(c -> prop(""));
        colCNom.setCellValueFactory(c      -> prop(str(c.getValue().get("caisse"))));
        colCCa.setCellValueFactory(c       -> prop(fcfa(c.getValue().get("ca_total"))));
        colCCa.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCTickets.setCellValueFactory(c  -> prop(str(c.getValue().get("nb_tickets"))));
        colCTickets.setStyle("-fx-alignment:CENTER;");
        colCMoyTick.setCellValueFactory(c  -> {
            BigDecimal ca  = bd(c.getValue().get("ca_total"));
            int nb = Integer.parseInt(str(c.getValue().getOrDefault("nb_tickets","0")).isBlank() ? "0"
                : str(c.getValue().getOrDefault("nb_tickets","0")));
            return prop(nb > 0 ? FormatUtil.fcfa(ca.divide(BigDecimal.valueOf(nb), RoundingMode.HALF_UP)) : "—");
        });
        colCMoyTick.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCEspeces.setCellValueFactory(c  -> prop(fcfa(c.getValue().get("especes"))));
        colCEspeces.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCWave.setCellValueFactory(c     -> prop(fcfa(c.getValue().get("wave"))));
        colCWave.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCOm.setCellValueFactory(c       -> prop(fcfa(c.getValue().get("orange_money"))));
        colCOm.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCFree.setCellValueFactory(c     -> prop(fcfa(c.getValue().get("free_money"))));
        colCFree.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCCredit.setCellValueFactory(c   -> prop(fcfa(c.getValue().get("credit"))));
        colCCredit.setStyle("-fx-alignment:CENTER-RIGHT;");

        // ── Sessions
        colSStat.setCellFactory(col -> sessionStatutCell());
        colSStat.setCellValueFactory(c  -> prop(""));
        colSCaisse.setCellValueFactory(c -> prop(str(c.getValue().get("caisse_nom"))));
        colSAgent.setCellValueFactory(c  -> prop(str(c.getValue().get("agent_nom"))));
        colSOuvRef.setCellValueFactory(c -> prop(tsSubstr(c.getValue().get("date_ouverture"), 0, 16)));
        colSFond.setCellValueFactory(c   -> prop(fcfa(c.getValue().get("fond_caisse"))));
        colSFond.setStyle("-fx-alignment:CENTER-RIGHT;");
        colSTotal.setCellValueFactory(c  -> prop(fcfa(c.getValue().get("total_general"))));
        colSTotal.setStyle("-fx-alignment:CENTER-RIGHT;");
        colSDuree.setCellValueFactory(c  -> prop(str(c.getValue().get("duree"))));
        colSDuree.setStyle("-fx-alignment:CENTER;");

        // ── Alertes
        colAEtat.setCellFactory(col -> etatStockCell());
        colAEtat.setCellValueFactory(c   -> prop(""));
        colARef.setCellValueFactory(c    -> prop(str(c.getValue().get("reference"))));
        colANom.setCellValueFactory(c    -> prop(str(c.getValue().get("designation"))));
        colAFam.setCellValueFactory(c    -> prop(str(c.getValue().get("famille"))));
        colAQte.setCellValueFactory(c    -> prop(str(c.getValue().get("quantite"))));
        colAQte.setStyle("-fx-alignment:CENTER;");
        colASeuil.setCellValueFactory(c  -> prop(str(c.getValue().get("stock_alerte"))));
        colASeuil.setStyle("-fx-alignment:CENTER;");
        colACout.setCellValueFactory(c   -> prop(fcfa(c.getValue().get("cout_moyen"))));
        colACout.setStyle("-fx-alignment:CENTER-RIGHT;");
        colAValeur.setCellValueFactory(c -> prop(fcfa(c.getValue().get("valeur_stock"))));
        colAValeur.setStyle("-fx-alignment:CENTER-RIGHT;");

        // ── BC Retard
        colBCNum.setCellValueFactory(c     -> prop(str(c.getValue().get("numero"))));
        colBCFourn.setCellValueFactory(c   -> prop(str(c.getValue().get("fournisseur"))));
        colBCMontant.setCellValueFactory(c -> prop(fcfa(c.getValue().get("montant_ttc"))));
        colBCMontant.setStyle("-fx-alignment:CENTER-RIGHT;");
        colBCLivPrev.setCellValueFactory(c -> prop(str(c.getValue().get("livraison_prevue"))));
        colBCRetard.setCellFactory(col -> retardCell());
        colBCRetard.setCellValueFactory(c  -> prop(""));
        colBCStatut.setCellValueFactory(c  -> prop(str(c.getValue().get("statut"))));

        // ── Rapport caisses
        colRCNom.setCellValueFactory(c   -> prop(str(c.getValue().get("caisse"))));
        colRCTick.setCellValueFactory(c  -> prop(str(c.getValue().get("nb_tickets"))));
        colRCTick.setStyle("-fx-alignment:CENTER;");
        colRCCa.setCellValueFactory(c    -> prop(fcfa(c.getValue().get("ca_total"))));
        colRCCa.setStyle("-fx-alignment:CENTER-RIGHT;");
        colRCEsp.setCellValueFactory(c   -> prop(fcfa(c.getValue().get("especes"))));
        colRCEsp.setStyle("-fx-alignment:CENTER-RIGHT;");
        colRCWave.setCellValueFactory(c  -> prop(fcfa(c.getValue().get("wave"))));
        colRCWave.setStyle("-fx-alignment:CENTER-RIGHT;");
        colRCOm.setCellValueFactory(c    -> prop(fcfa(c.getValue().get("orange_money"))));
        colRCOm.setStyle("-fx-alignment:CENTER-RIGHT;");
        colRCFree.setCellValueFactory(c  -> prop(fcfa(c.getValue().get("free_money"))));
        colRCFree.setStyle("-fx-alignment:CENTER-RIGHT;");
        colRCCred.setCellValueFactory(c  -> prop(fcfa(c.getValue().get("credit"))));
        colRCCred.setStyle("-fx-alignment:CENTER-RIGHT;");
    }

    // ══════════════════════════════════════════════════════════
    //  CHARGEMENT ASYNCHRONE
    // ══════════════════════════════════════════════════════════
    @FXML private void onActualiser() {
        countdownVal = REFRESH_SEC;
        chargerDonneesAsync();
    }

    private void chargerDonneesAsync() {
        Task<DonneesDashboard> task = new Task<>() {
            @Override protected DonneesDashboard call() { return chargerDB(); }
        };
        task.setOnSucceeded(e -> {
            donneesCourantes = task.getValue();
            afficher(donneesCourantes);
        });
        task.setOnFailed(e -> {
            log.error("Erreur chargement dashboard", task.getException());
            Platform.runLater(() -> {
                if (lblStatutDB != null)
                    lblStatutDB.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:#FFB74D;");
            });
        });
        new Thread(task, "DashboardLoad").start();
    }

    // ══════════════════════════════════════════════════════════
    //  REQUÊTES DB
    // ══════════════════════════════════════════════════════════
    private DonneesDashboard chargerDB() {
        DonneesDashboard d = new DonneesDashboard();
        try (Connection conn = DatabaseConfig.getConnection()) {

            // ── 1. KPIs CA
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT
                  COALESCE(SUM(CASE WHEN DATE(date_vente)=CURRENT_DATE THEN montant_ttc END),0) AS ca_jour,
                  COUNT(CASE WHEN DATE(date_vente)=CURRENT_DATE THEN 1 END) AS tickets_jour,
                  COALESCE(SUM(CASE WHEN DATE(date_vente)=CURRENT_DATE-1 THEN montant_ttc END),0) AS ca_hier,
                  COUNT(CASE WHEN DATE(date_vente)=CURRENT_DATE-1 THEN 1 END) AS tickets_hier,
                  COALESCE(SUM(CASE WHEN date_vente>=date_trunc('week',NOW()) THEN montant_ttc END),0) AS ca_semaine,
                  COUNT(CASE WHEN date_vente>=date_trunc('week',NOW()) THEN 1 END) AS nb_sem,
                  COALESCE(SUM(CASE WHEN date_vente>=date_trunc('month',NOW()) THEN montant_ttc END),0) AS ca_mois,
                  COUNT(CASE WHEN date_vente>=date_trunc('month',NOW()) THEN 1 END) AS nb_mois
                FROM ventes WHERE statut='VALIDEE'
                """); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    d.caJour     = rs.getBigDecimal("ca_jour");
                    d.ticketsJour= rs.getInt("tickets_jour");
                    d.caHier     = rs.getBigDecimal("ca_hier");
                    d.ticketsHier= rs.getInt("tickets_hier");
                    d.caSemaine  = rs.getBigDecimal("ca_semaine");
                    d.nbSem      = rs.getInt("nb_sem");
                    d.caMois     = rs.getBigDecimal("ca_mois");
                    d.nbMois     = rs.getInt("nb_mois");
                }
            }

            // ── 2. Alertes stock
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) AS al, SUM(CASE WHEN quantite=0 THEN 1 ELSE 0 END) AS rup FROM v_stock_alerte");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { d.nbAlertes = rs.getInt("al"); d.nbRuptures = rs.getInt("rup"); }
            }

            // ── 3. Demandes en attente
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM demandes_appro WHERE statut='EN_ATTENTE'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) d.nbDemandesAttente = rs.getInt(1);
            }

            // ── 4. BC en cours + en retard
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT
                  COUNT(*) AS nb_cours,
                  SUM(CASE WHEN date_livraison_prevue < CURRENT_DATE THEN 1 ELSE 0 END) AS en_retard
                FROM bons_commande WHERE statut IN ('ENVOYE','PARTIELLEMENT_LIVRE')
                """); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    d.nbBcCours  = rs.getInt("nb_cours");
                    d.nbBcRetard = rs.getInt("en_retard");
                }
            }

            // ── 5. Valorisation stock
            var valStock = stockDAO.getValorisation();
            d.valeurStock  = bd(valStock.get("valeur_totale"));
            d.nbReferences = ((Number) valStock.getOrDefault("nb_references",0)).intValue();

            // ── 6. Sessions ouvertes
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT COUNT(*) AS ouvertes,
                       (SELECT COUNT(*) FROM caisses WHERE actif=TRUE) AS total
                FROM sessions_caisse WHERE statut='OUVERTE'
                """); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    d.sessionsOuvertes = rs.getInt("ouvertes");
                    d.totalCaisses     = rs.getInt("total");
                }
            }

            // ── 7. Performance par caisse aujourd'hui
            d.performanceCaisses = qMaps(conn, """
                SELECT c.id AS caisse_id, c.nom AS caisse, c.actif,
                  COALESCE(COUNT(v.id),0) AS nb_tickets,
                  COALESCE(SUM(v.montant_ttc),0) AS ca_total,
                  COALESCE(SUM(CASE WHEN v.mode_paiement='ESPECES'      THEN v.montant_paye END),0) AS especes,
                  COALESCE(SUM(CASE WHEN v.mode_paiement='WAVE'         THEN v.montant_paye END),0) AS wave,
                  COALESCE(SUM(CASE WHEN v.mode_paiement='ORANGE_MONEY' THEN v.montant_paye END),0) AS orange_money,
                  COALESCE(SUM(CASE WHEN v.mode_paiement='FREE_MONEY'   THEN v.montant_paye END),0) AS free_money,
                  COALESCE(SUM(CASE WHEN v.mode_paiement='CREDIT'       THEN v.montant_paye END),0) AS credit,
                  EXISTS(SELECT 1 FROM sessions_caisse sc WHERE sc.caisse_id=c.id AND sc.statut='OUVERTE') AS session_ouverte
                FROM caisses c
                LEFT JOIN ventes v ON v.caisse_id=c.id AND DATE(v.date_vente)=CURRENT_DATE AND v.statut='VALIDEE'
                WHERE c.actif=TRUE
                GROUP BY c.id, c.nom, c.actif ORDER BY c.code
                """);

            // ── 8. Sessions en cours
            d.sessionsCaisse = qMaps(conn, """
                SELECT sc.id, c.nom AS caisse_nom,
                       u.nom||' '||u.prenom AS agent_nom,
                       sc.date_ouverture, sc.fond_caisse, sc.statut,
                       COALESCE(sc.total_especes+sc.total_wave+sc.total_om+sc.total_free+sc.total_credit,0) AS total_general
                FROM sessions_caisse sc
                JOIN caisses c ON c.id=sc.caisse_id
                JOIN utilisateurs u ON u.id=sc.utilisateur_id
                WHERE sc.statut='OUVERTE'
                ORDER BY sc.date_ouverture
                """);

            // ── 9. Tendance 30 jours
            d.tendance30j = qMaps(conn, """
                SELECT DATE(date_vente) AS jour,
                       COALESCE(SUM(montant_ttc),0) AS ca,
                       COUNT(*) AS nb
                FROM ventes WHERE statut='VALIDEE'
                  AND date_vente >= CURRENT_DATE - INTERVAL '29 days'
                GROUP BY DATE(date_vente) ORDER BY jour
                """);

            // ── 10. Tendance par caisse 7j
            d.tendanceCaisses7j = qMaps(conn, """
                SELECT c.nom AS caisse, DATE(v.date_vente) AS jour,
                       COALESCE(SUM(v.montant_ttc),0) AS ca
                FROM caisses c
                LEFT JOIN ventes v ON v.caisse_id=c.id AND v.statut='VALIDEE'
                  AND v.date_vente >= CURRENT_DATE - INTERVAL '6 days'
                WHERE c.actif=TRUE
                GROUP BY c.nom, DATE(v.date_vente) ORDER BY c.nom, jour
                """);

            // ── 11. Heures de pointe aujourd'hui
            d.heuresPointe = qMaps(conn, """
                SELECT EXTRACT(HOUR FROM date_vente)::int AS heure,
                       COUNT(*) AS nb,
                       COALESCE(SUM(montant_ttc),0) AS ca
                FROM ventes
                WHERE statut='VALIDEE' AND DATE(date_vente)=CURRENT_DATE
                GROUP BY EXTRACT(HOUR FROM date_vente)
                ORDER BY heure
                """);

            // ── 12. Comparaison mensuelle 12 mois
            d.compMois = qMaps(conn, """
                SELECT DATE_TRUNC('month', date_vente) AS mois,
                       COALESCE(SUM(montant_ttc),0) AS ca,
                       COUNT(*) AS nb
                FROM ventes WHERE statut='VALIDEE'
                  AND date_vente >= CURRENT_DATE - INTERVAL '11 months'
                GROUP BY DATE_TRUNC('month', date_vente)
                ORDER BY mois
                """);

            // ── 13. Ticket moyen par mode paiement (mois)
            d.ticketMoyenMode = qMaps(conn, """
                SELECT mode_paiement,
                       COUNT(*) AS nb,
                       COALESCE(SUM(montant_ttc),0) AS ca,
                       COALESCE(AVG(montant_ttc),0) AS ticket_moyen
                FROM ventes
                WHERE statut='VALIDEE' AND date_vente>=date_trunc('month',NOW())
                GROUP BY mode_paiement ORDER BY ca DESC
                """);

            // ── 14. CA par famille (mois)
            d.caFamilles = qMaps(conn, """
                SELECT f.libelle AS famille, f.couleur,
                       COALESCE(SUM(lv.montant_ttc),0) AS ca
                FROM familles f
                LEFT JOIN categories c ON c.famille_id=f.id
                LEFT JOIN produits p ON p.categorie_id=c.id
                LEFT JOIN lignes_vente lv ON lv.produit_id=p.id
                LEFT JOIN ventes v ON v.id=lv.vente_id
                  AND v.statut='VALIDEE' AND v.date_vente>=date_trunc('month',NOW())
                GROUP BY f.libelle, f.couleur ORDER BY ca DESC
                """);

            // ── 15. CA moyen par jour de la semaine (mois)
            d.caJourSemaine = qMaps(conn, """
                SELECT EXTRACT(DOW FROM date_vente)::int AS dow,
                       COUNT(DISTINCT DATE(date_vente)) AS nb_jours,
                       COALESCE(SUM(montant_ttc),0) AS ca_total,
                       COALESCE(AVG(montant_ttc),0) AS moy_par_vente
                FROM ventes
                WHERE statut='VALIDEE' AND date_vente>=date_trunc('month',NOW())
                GROUP BY EXTRACT(DOW FROM date_vente)
                ORDER BY dow
                """);

            // ── 16. Top 10 produits semaine
            d.topProduits = qMaps(conn, """
                SELECT p.designation, SUM(lv.quantite) AS qte, SUM(lv.montant_ttc) AS ca
                FROM lignes_vente lv
                JOIN produits p ON p.id=lv.produit_id
                JOIN ventes v ON v.id=lv.vente_id
                WHERE v.statut='VALIDEE' AND v.date_vente>=date_trunc('week',NOW())
                GROUP BY p.designation ORDER BY ca DESC LIMIT 10
                """);

            // ── 17. Paiements aujourd'hui
            d.paiements = qMaps(conn, """
                SELECT mode_paiement, COUNT(*) AS nb_trans,
                       COALESCE(SUM(montant_paye),0) AS montant
                FROM ventes
                WHERE statut='VALIDEE' AND DATE(date_vente)=CURRENT_DATE
                GROUP BY mode_paiement ORDER BY montant DESC
                """);

            // ── 18. Dernières 30 ventes avec nb articles
            d.dernieresVentes = qMaps(conn, """
                SELECT v.date_vente, c.nom AS caisse, v.montant_ttc,
                       v.mode_paiement, v.client_nom,
                       COUNT(lv.id) AS nb_articles
                FROM ventes v
                JOIN caisses c ON c.id=v.caisse_id
                LEFT JOIN lignes_vente lv ON lv.vente_id=v.id
                WHERE v.statut='VALIDEE'
                GROUP BY v.id, v.date_vente, c.nom, v.montant_ttc, v.mode_paiement, v.client_nom
                ORDER BY v.date_vente DESC LIMIT 30
                """);

            // ── 19. Articles en alerte (enrichi)
            d.articlesAlertes = qMaps(conn, """
                SELECT p.reference, p.designation, f.libelle AS famille,
                       COALESCE(s.quantite,0) AS quantite, p.stock_alerte,
                       COALESCE(s.cout_moyen,0) AS cout_moyen,
                       COALESCE(s.quantite,0)*COALESCE(s.cout_moyen,0) AS valeur_stock
                FROM produits p
                LEFT JOIN categories c ON c.id=p.categorie_id
                LEFT JOIN familles f ON f.id=c.famille_id
                LEFT JOIN stocks s ON s.produit_id=p.id AND s.entrepot_id=1
                WHERE p.actif=TRUE AND COALESCE(s.quantite,0) <= p.stock_alerte
                ORDER BY COALESCE(s.quantite,0) ASC
                """);

            // ── 20. BC en retard
            d.bcRetard = qMaps(conn, """
                SELECT bc.numero,
                       fo.nom AS fournisseur,
                       bc.montant_ttc,
                       bc.date_livraison_prevue::text AS livraison_prevue,
                       (CURRENT_DATE - bc.date_livraison_prevue) AS jours_retard,
                       bc.statut
                FROM bons_commande bc
                JOIN fournisseurs fo ON fo.id=bc.fournisseur_id
                WHERE bc.statut IN ('ENVOYE','PARTIELLEMENT_LIVRE')
                  AND bc.date_livraison_prevue < CURRENT_DATE
                ORDER BY bc.date_livraison_prevue ASC
                """);

        } catch (SQLException e) {
            log.error("chargerDB dashboard: {}", e.getMessage(), e);
        }

        // Durée sessions
        for (Map<String,Object> s : d.sessionsCaisse) {
            Object ov = s.get("date_ouverture");
            if (ov != null) {
                try {
                    LocalDateTime debut = ((Timestamp)ov).toLocalDateTime();
                    java.time.Duration dur = java.time.Duration.between(debut, LocalDateTime.now());
                    long h = (long) dur.toHours(), m = dur.toMinutesPart();
                    s.put("duree", h + "h" + String.format("%02d", m));
                } catch (Exception ex) { s.put("duree","—"); }
            }
        }
        return d;
    }

    // ══════════════════════════════════════════════════════════
    //  AFFICHAGE
    // ══════════════════════════════════════════════════════════
    private void afficher(DonneesDashboard d) {
        Platform.runLater(() -> {
            if (lblStatutDB != null)
                lblStatutDB.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:#81C784;");

            afficherGlobal(d);
            afficherParCaisse(d);
            afficherAnalyses(d);
            afficherAlertes(d);
        });
    }

    // ── Onglet 1
    private void afficherGlobal(DonneesDashboard d) {
        lblCaJour.setText(FormatUtil.fcfa(d.caJour));
        lblTicketsJour.setText(d.ticketsJour + (d.ticketsJour>1?" tickets":" ticket"));
        lblCaHier.setText(FormatUtil.fcfa(d.caHier));
        lblTicketsHier.setText(d.ticketsHier + " ticket(s)");
        lblCaSemaine.setText(FormatUtil.fcfa(d.caSemaine));
        lblMoyJourSem.setText("Moy. / jour : " + (d.nbSem>0
            ? FormatUtil.fcfa(d.caSemaine.divide(BigDecimal.valueOf(d.nbSem), RoundingMode.HALF_UP))
            : "0 F"));
        lblCaMois.setText(FormatUtil.fcfa(d.caMois));
        int joursEcoules = LocalDate.now().getDayOfMonth();
        lblMoyJourMois.setText("Moy. / jour : " + (joursEcoules>0
            ? FormatUtil.fcfa(d.caMois.divide(BigDecimal.valueOf(joursEcoules), RoundingMode.HALF_UP))
            : "0 F"));
        // Diff vs hier
        if (d.caHier.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal diff = d.caJour.subtract(d.caHier)
                .multiply(BigDecimal.valueOf(100))
                .divide(d.caHier, 1, RoundingMode.HALF_UP);
            boolean pos = diff.compareTo(BigDecimal.ZERO) >= 0;
            lblDiffHier.setText((pos?"+":"")+diff+"%  vs hier");
            lblDiffHier.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:"
                +(pos?"#2E7D32":"#C62828")+";");
        } else lblDiffHier.setText("");

        lblAlertesStock.setText(String.valueOf(d.nbAlertes));
        lblDemandesAttente.setText(String.valueOf(d.nbDemandesAttente));
        lblBcCours.setText(String.valueOf(d.nbBcCours));
        lblValeurStock.setText(FormatUtil.fcfa(d.valeurStock));
        lblNbReferences.setText(d.nbReferences + " références");
        lblCaissesOuvertes.setText(d.sessionsOuvertes + " / " + d.totalCaisses);

        afficherGraphe30j(d.tendance30j);
        afficherPaiements(d.paiements);
        afficherTopProduits(d.topProduits);
        tvDernieresVentes.setItems(FXCollections.observableArrayList(d.dernieresVentes));
    }

    // ── Onglet 2
    private void afficherParCaisse(DonneesDashboard d) {
        tvCaisses.setItems(FXCollections.observableArrayList(d.performanceCaisses));
        tvSessions.setItems(FXCollections.observableArrayList(d.sessionsCaisse));

        // Cartes par caisse
        hboxCartesCaisses.getChildren().clear();
        String[] paletteCaisses = {"#C8522A","#1565C0","#2E7D32","#6A1B9A","#E65100"};
        int ci = 0;
        for (Map<String,Object> row : d.performanceCaisses) {
            hboxCartesCaisses.getChildren().add(
                creerCarteCaisse(row, paletteCaisses[ci % paletteCaisses.length]));
            ci++;
        }
    }

    private VBox creerCarteCaisse(Map<String,Object> row, String couleur) {
        boolean ouvert = Boolean.TRUE.equals(row.get("session_ouverte"));
        BigDecimal ca  = bd(row.get("ca_total"));
        int tickets    = Integer.parseInt(str(row.getOrDefault("nb_tickets","0")).isBlank()?"0":str(row.getOrDefault("nb_tickets","0")));

        VBox card = new VBox(8);
        card.setStyle("-fx-background-color:white; -fx-background-radius:16;"
            + " -fx-border-color:" + (ouvert ? couleur : "#D4B896") + ";"
            + " -fx-border-radius:16; -fx-border-width:2.5; -fx-padding:16;"
            + " -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.1),10,0,0,2);"
            + " -fx-min-width:200; -fx-pref-width:220;");
        card.setAlignment(Pos.TOP_LEFT);

        // Statut + nom
        HBox topRow = new HBox(8);
        topRow.setAlignment(Pos.CENTER_LEFT);
        Label statLbl = new Label(ouvert ? "● OUVERTE" : "○ FERMÉE");
        statLbl.setStyle("-fx-font-size:10px; -fx-font-weight:bold; -fx-text-fill:"
            +(ouvert? "#2E7D32":"#7A6255")+";");
        topRow.getChildren().add(statLbl);

        Label nomLbl = lbl(str(row.get("caisse")), "15px bold", "#3D2010");
        Label caLbl  = lbl(FormatUtil.fcfa(ca), "22px bold", couleur);
        Label tikLbl = lbl(tickets + " ticket" + (tickets>1?"s":""), "11px", "#7A6255");

        // Barres paiements miniatures
        VBox barres = new VBox(3);
        Map<String,String> couleursMode = Map.of(
            "especes","#2E7D32","wave","#00B4D8","orange_money","#FF6900","free_money","#E30613","credit","#6A1B9A");
        for (var entry : couleursMode.entrySet()) {
            BigDecimal val = bd(row.get(entry.getKey()));
            if (val.compareTo(BigDecimal.ZERO) > 0 && ca.compareTo(BigDecimal.ZERO) > 0) {
                double pct = val.divide(ca, 4, RoundingMode.HALF_UP).doubleValue();
                HBox bRow = new HBox(6); bRow.setAlignment(Pos.CENTER_LEFT);
                Label lMod = lbl(entry.getKey().replace("_"," "), "10px", entry.getValue());
                lMod.setPrefWidth(90);
                Region bar = new Region(); bar.setPrefHeight(6);
                bar.setPrefWidth(Math.max(2, pct * 80));
                bar.setStyle("-fx-background-color:"+entry.getValue()+"; -fx-background-radius:3;");
                bRow.getChildren().addAll(lMod, bar,
                    lbl(FormatUtil.fcfa(val), "10px", entry.getValue()));
                barres.getChildren().add(bRow);
            }
        }

        card.getChildren().addAll(topRow, nomLbl, caLbl, tikLbl, barres);
        return card;
    }

    // ── Onglet 3
    private void afficherAnalyses(DonneesDashboard d) {
        afficherGrapheCaisses7j(d.tendanceCaisses7j);
        afficherHeuresPointe(d.heuresPointe);
        afficherCompMois(d.compMois);
        afficherTicketMoyen(d.ticketMoyenMode);
        afficherFamilles(d.caFamilles);
        afficherJoursSemaine(d.caJourSemaine);
    }

    // ── Onglet 4
    private void afficherAlertes(DonneesDashboard d) {
        lblNbRuptures.setText(String.valueOf(d.nbRuptures));
        lblNbAlertesFaibles.setText(String.valueOf(d.nbAlertes - d.nbRuptures));
        BigDecimal valAlerte = d.articlesAlertes.stream()
            .map(r -> bd(r.get("valeur_stock"))).reduce(BigDecimal.ZERO, BigDecimal::add);
        lblValeurAlertes.setText(FormatUtil.fcfa(valAlerte));
        lblDemandesAlerte.setText(String.valueOf(d.nbDemandesAttente));
        lblBcEnRetard.setText(String.valueOf(d.nbBcRetard));
        tvAlertes.setItems(FXCollections.observableArrayList(d.articlesAlertes));
        tvBcRetard.setItems(FXCollections.observableArrayList(d.bcRetard));
    }

    // ══════════════════════════════════════════════════════════
    //  GRAPHIQUES
    // ══════════════════════════════════════════════════════════
    private void afficherGraphe30j(List<Map<String,Object>> data) {
        vboxGraphe30.getChildren().clear();
        if (data.isEmpty()) { vboxGraphe30.getChildren().add(lbl("Aucune donnée","12px","#C8B09A")); return; }
        BigDecimal max = data.stream().map(r->bd(r.get("ca"))).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        LocalDate today = LocalDate.now();
        for (Map<String,Object> r : data) {
            BigDecimal ca = bd(r.get("ca")); int nb = intOf(r.get("nb"));
            double pct = ca.divide(max,4,RoundingMode.HALF_UP).doubleValue();
            String jourStr = str(r.get("jour"));
            boolean isToday = jourStr.equals(today.toString());
            String col = isToday ? "#C8522A" : "#E8A020";
            String jourLabel;
            try { jourLabel = LocalDate.parse(jourStr).format(FMT_DAY); } catch (Exception e) { jourLabel = jourStr.substring(5); }
            HBox row = barRow(jourLabel, 70, pct, 380, 14, col,
                FormatUtil.fcfa(ca) + (nb>0 ? "  ("+nb+" t.)" : ""), isToday);
            vboxGraphe30.getChildren().add(row);
        }
    }

    private void afficherHeuresPointe(List<Map<String,Object>> data) {
        vboxHeuresPointe.getChildren().clear();
        if (data.isEmpty()) { vboxHeuresPointe.getChildren().add(lbl("Aucune vente aujourd'hui","12px","#C8B09A")); return; }
        BigDecimal max = data.stream().map(r->bd(r.get("ca"))).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        for (Map<String,Object> r : data) {
            int h = intOf(r.get("heure")); BigDecimal ca = bd(r.get("ca")); int nb = intOf(r.get("nb"));
            double pct = ca.divide(max,4,RoundingMode.HALF_UP).doubleValue();
            String col = pct > 0.7 ? "#C62828" : pct > 0.4 ? "#E65100" : "#2E7D32";
            HBox row = barRow(String.format("%02dh",h), 40, pct, 200, 12, col, nb+" v.", false);
            vboxHeuresPointe.getChildren().add(row);
        }
    }

    private void afficherGrapheCaisses7j(List<Map<String,Object>> data) {
        vboxGrapheCaisses7j.getChildren().clear();
        if (data.isEmpty()) { vboxGrapheCaisses7j.getChildren().add(lbl("Aucune donnée","12px","#C8B09A")); return; }
        // Grouper par caisse
        Map<String,Map<String,BigDecimal>> parCaisse = new LinkedHashMap<>();
        for (Map<String,Object> r : data) {
            String caisse = str(r.get("caisse")); String jour = str(r.get("jour")); BigDecimal ca = bd(r.get("ca"));
            parCaisse.computeIfAbsent(caisse, k -> new LinkedHashMap<>()).put(jour, ca);
        }
        BigDecimal max = parCaisse.values().stream().flatMap(m->m.values().stream()).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        String[] cols = {"#C8522A","#1565C0","#2E7D32","#6A1B9A","#E65100"};
        int ci = 0;
        for (var entry : parCaisse.entrySet()) {
            String col = cols[ci++ % cols.length];
            Label titre = lbl(entry.getKey(), "12px bold", col);
            vboxGrapheCaisses7j.getChildren().add(titre);
            for (var dayEntry : entry.getValue().entrySet()) {
                if (dayEntry.getValue().compareTo(BigDecimal.ZERO) == 0) continue;
                double pct = dayEntry.getValue().divide(max,4,RoundingMode.HALF_UP).doubleValue();
                String jourLabel;
                try { jourLabel = LocalDate.parse(dayEntry.getKey()).format(FMT_DAY); }
                catch (Exception e) { jourLabel = dayEntry.getKey().substring(5); }
                HBox row = barRow(jourLabel, 80, pct, 300, 12, col, FormatUtil.fcfa(dayEntry.getValue()), false);
                vboxGrapheCaisses7j.getChildren().add(row);
            }
            vboxGrapheCaisses7j.getChildren().add(new Separator());
        }
    }

    private void afficherCompMois(List<Map<String,Object>> data) {
        vboxCompMois.getChildren().clear();
        if (data.isEmpty()) { vboxCompMois.getChildren().add(lbl("Pas assez de données","12px","#C8B09A")); return; }
        BigDecimal max = data.stream().map(r->bd(r.get("ca"))).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        for (Map<String,Object> r : data) {
            Object moisObj = r.get("mois"); BigDecimal ca = bd(r.get("ca"));
            double pct = ca.divide(max,4,RoundingMode.HALF_UP).doubleValue();
            String moisLabel;
            try { moisLabel = ((Timestamp)moisObj).toLocalDateTime().toLocalDate().format(FMT_MOIS); }
            catch (Exception e) { moisLabel = str(moisObj).substring(0,7); }
            boolean isCurrent = moisLabel.equalsIgnoreCase(LocalDate.now().format(FMT_MOIS));
            HBox row = barRow(moisLabel, 80, pct, 380, 16, isCurrent?"#C8522A":"#5C3319",
                FormatUtil.fcfa(ca), isCurrent);
            vboxCompMois.getChildren().add(row);
        }
    }

    private void afficherTicketMoyen(List<Map<String,Object>> data) {
        vboxTicketMoyen.getChildren().clear();
        Map<String,String> colorsMode = Map.of(
            "ESPECES","#2E7D32","WAVE","#00B4D8","ORANGE_MONEY","#FF6900","FREE_MONEY","#E30613","CREDIT","#6A1B9A");
        for (Map<String,Object> r : data) {
            String mode = str(r.get("mode_paiement")); BigDecimal moy = bd(r.get("ticket_moyen")); int nb = intOf(r.get("nb"));
            String col = colorsMode.getOrDefault(mode,"#5C3319");
            HBox row = new HBox(10); row.setAlignment(Pos.CENTER_LEFT);
            Label lblM = lbl(mode.replace("_"," "), "12px bold", col); lblM.setPrefWidth(130);
            Label lblV = lbl(FormatUtil.fcfa(moy), "14px bold", col);
            Label lblN = lbl("("+nb+" t.)", "11px", "#7A6255");
            row.getChildren().addAll(lblM, lblV, lblN);
            vboxTicketMoyen.getChildren().add(row);
        }
        if (data.isEmpty()) vboxTicketMoyen.getChildren().add(lbl("Aucune vente ce mois","12px","#C8B09A"));
    }

    private void afficherFamilles(List<Map<String,Object>> data) {
        vboxFamilles.getChildren().clear();
        BigDecimal total = data.stream().map(r->bd(r.get("ca"))).reduce(BigDecimal.ZERO,BigDecimal::add);
        if (total.compareTo(BigDecimal.ZERO)==0) { vboxFamilles.getChildren().add(lbl("Aucune vente ce mois","12px","#C8B09A")); return; }
        for (Map<String,Object> r : data) {
            BigDecimal ca = bd(r.get("ca")); if (ca.compareTo(BigDecimal.ZERO)==0) continue;
            String nom = str(r.get("famille")); String col = str(r.get("couleur"));
            if (col.isBlank()) col = "#C8522A";
            double pct = ca.divide(total,4,RoundingMode.HALF_UP).doubleValue();
            int pctInt = (int)(pct*100);
            HBox row = barRow(nom, 120, pct, 280, 16, col, pctInt+"% — "+FormatUtil.fcfa(ca), false);
            vboxFamilles.getChildren().add(row);
        }
    }

    private void afficherJoursSemaine(List<Map<String,Object>> data) {
        vboxJoursSemaine.getChildren().clear();
        if (data.isEmpty()) { vboxJoursSemaine.getChildren().add(lbl("Aucune donnée ce mois","12px","#C8B09A")); return; }
        String[] joursNoms = {"Dim","Lun","Mar","Mer","Jeu","Ven","Sam"};
        // Calculer CA moyen par jour
        Map<Integer,BigDecimal> moyJour = new LinkedHashMap<>();
        for (Map<String,Object> r : data) {
            int dow = intOf(r.get("dow")); int nbJ = Math.max(1, intOf(r.get("nb_jours")));
            BigDecimal caTot = bd(r.get("ca_total"));
            moyJour.put(dow, caTot.divide(BigDecimal.valueOf(nbJ), RoundingMode.HALF_UP));
        }
        BigDecimal max = moyJour.values().stream().max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        for (var e : moyJour.entrySet()) {
            String nom = joursNoms[e.getKey()%7]; BigDecimal val = e.getValue();
            double pct = val.divide(max,4,RoundingMode.HALF_UP).doubleValue();
            String col = pct > 0.8 ? "#C8522A" : pct > 0.5 ? "#E8A020" : "#5C3319";
            HBox row = barRow(nom, 40, pct, 240, 18, col, FormatUtil.fcfa(val)+"/j", false);
            vboxJoursSemaine.getChildren().add(row);
        }
    }

    private void afficherTopProduits(List<Map<String,Object>> tops) {
        vboxTopProduits.getChildren().clear();
        if (tops.isEmpty()) { vboxTopProduits.getChildren().add(lbl("Aucune vente cette semaine","12px","#C8B09A")); return; }
        BigDecimal max = tops.stream().map(r->bd(r.get("ca"))).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.compareTo(BigDecimal.ZERO)==0) max = BigDecimal.ONE;
        String[] palCols = {"#C8522A","#D4542A","#E8A020","#F5C97A","#EDE0D0"};
        int idx = 0;
        for (Map<String,Object> r : tops) {
            BigDecimal ca = bd(r.get("ca")); String nom = str(r.get("designation"));
            double pct = ca.divide(max,4,RoundingMode.HALF_UP).doubleValue();
            String col = palCols[Math.min(idx,4)];
            HBox row = new HBox(8); row.setAlignment(Pos.CENTER_LEFT);
            Label rang = lbl(String.valueOf(idx+1), "11px bold", col);
            rang.setStyle(rang.getStyle()+" -fx-background-color:"+hexLight(col)+";"
                +" -fx-background-radius:20; -fx-padding:1 6; -fx-min-width:22;");
            rang.setAlignment(Pos.CENTER);
            Label nomLbl = lbl(tronq(nom,26), "11px", "#3D2010"); nomLbl.setPrefWidth(180);
            Region bar = new Region(); bar.setPrefHeight(14); bar.setPrefWidth(Math.max(2, pct*160));
            bar.setStyle("-fx-background-color:"+col+"; -fx-background-radius:3;");
            Label mtLbl = lbl(FormatUtil.fcfa(ca), "11px bold", col);
            row.getChildren().addAll(rang, nomLbl, bar, mtLbl);
            vboxTopProduits.getChildren().add(row);
            idx++;
        }
    }

    private void afficherPaiements(List<Map<String,Object>> paiements) {
        vboxPaiements.getChildren().clear();
        if (paiements.isEmpty()) { vboxPaiements.getChildren().add(lbl("Aucune vente aujourd'hui","12px","#C8B09A")); return; }
        BigDecimal total = paiements.stream().map(r->bd(r.get("montant"))).reduce(BigDecimal.ZERO,BigDecimal::add);
        Map<String,String> couleurs = Map.of(
            "ESPECES","#2E7D32","WAVE","#00B4D8","ORANGE_MONEY","#FF6900","FREE_MONEY","#E30613","CREDIT","#6A1B9A","MIXTE","#5C3319");
        Map<String,String> icones = Map.of(
            "ESPECES","💵","WAVE","〰","ORANGE_MONEY","🟠","FREE_MONEY","🔴","CREDIT","📒");
        for (Map<String,Object> r : paiements) {
            String mode = str(r.get("mode_paiement")); BigDecimal mt = bd(r.get("montant")); int nb = intOf(r.get("nb_trans"));
            String col = couleurs.getOrDefault(mode,"#5C3319");
            double pct = total.compareTo(BigDecimal.ZERO)>0 ? mt.divide(total,4,RoundingMode.HALF_UP).doubleValue() : 0;
            HBox row = new HBox(8); row.setAlignment(Pos.CENTER_LEFT);
            String ico = icones.getOrDefault(mode,"💳");
            Label lblM = lbl(ico+" "+mode.replace("_"," "), "11px bold", col); lblM.setPrefWidth(130);
            Region bar = new Region(); bar.setPrefHeight(16); bar.setPrefWidth(Math.max(2,pct*110));
            bar.setStyle("-fx-background-color:"+col+"; -fx-background-radius:3;");
            int pctI = (int)(pct*100);
            Label lblP = lbl(pctI+"%","10px","#7A6255"); lblP.setPrefWidth(32);
            Label lblV = lbl(FormatUtil.fcfa(mt),"11px bold",col);
            Label lblN = lbl("("+nb+" t.)","10px","#7A6255");
            row.getChildren().addAll(lblM, bar, lblP, lblV, lblN);
            vboxPaiements.getChildren().add(row);
        }
        vboxPaiements.getChildren().add(new Separator());
        HBox totRow = new HBox(10); totRow.setAlignment(Pos.CENTER_LEFT);
        Label tl = lbl("TOTAL","13px bold","#3D2010"); tl.setPrefWidth(130);
        totRow.getChildren().addAll(tl, lbl(FormatUtil.fcfa(total),"16px bold","#C8522A"));
        vboxPaiements.getChildren().add(totRow);
    }

    // ══════════════════════════════════════════════════════════
    //  ONGLET RAPPORT
    // ══════════════════════════════════════════════════════════
    @FXML private void onGenererRapport() {
        LocalDate date = dpRapportDate.getValue();
        if (date == null) date = LocalDate.now();
        final LocalDate dateF = date;

        Task<Map<String,Object>> task = new Task<>() {
            @Override protected Map<String,Object> call() { return chargerRapportJour(dateF); }
        };
        task.setOnSucceeded(e -> {
            Platform.runLater(() -> afficherRapport(task.getValue(), dateF));
        });
        new Thread(task, "RapportLoad").start();
    }

    private Map<String,Object> chargerRapportJour(LocalDate date) {
        Map<String,Object> data = new LinkedHashMap<>();
        try (Connection conn = DatabaseConfig.getConnection()) {
            // KPIs
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT COUNT(*) AS nb_tickets,
                       COALESCE(SUM(montant_ttc),0) AS ca_total,
                       COALESCE(SUM(CASE WHEN mode_paiement='ESPECES'      THEN montant_paye END),0) AS especes,
                       COALESCE(SUM(CASE WHEN mode_paiement='WAVE'         THEN montant_paye END),0) AS wave,
                       COALESCE(SUM(CASE WHEN mode_paiement='ORANGE_MONEY' THEN montant_paye END),0) AS orange_money,
                       COALESCE(SUM(CASE WHEN mode_paiement='FREE_MONEY'   THEN montant_paye END),0) AS free_money,
                       COALESCE(SUM(CASE WHEN mode_paiement='CREDIT'       THEN montant_paye END),0) AS credit,
                       COALESCE(AVG(montant_ttc),0) AS ticket_moyen
                FROM ventes WHERE statut='VALIDEE' AND DATE(date_vente)=?
                """)) {
                ps.setDate(1, Date.valueOf(date));
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) {
                    data.put("nb_tickets",   rs.getInt("nb_tickets"));
                    data.put("ca_total",     rs.getBigDecimal("ca_total"));
                    data.put("especes",      rs.getBigDecimal("especes"));
                    data.put("wave",         rs.getBigDecimal("wave"));
                    data.put("orange_money", rs.getBigDecimal("orange_money"));
                    data.put("free_money",   rs.getBigDecimal("free_money"));
                    data.put("credit",       rs.getBigDecimal("credit"));
                    data.put("ticket_moyen", rs.getBigDecimal("ticket_moyen"));
                }}
            }
            // Par caisse
            List<Map<String,Object>> caisses = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT c.nom AS caisse, COUNT(v.id) AS nb_tickets,
                       COALESCE(SUM(v.montant_ttc),0) AS ca_total,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='ESPECES'      THEN v.montant_paye END),0) AS especes,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='WAVE'         THEN v.montant_paye END),0) AS wave,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='ORANGE_MONEY' THEN v.montant_paye END),0) AS orange_money,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='FREE_MONEY'   THEN v.montant_paye END),0) AS free_money,
                       COALESCE(SUM(CASE WHEN v.mode_paiement='CREDIT'       THEN v.montant_paye END),0) AS credit
                FROM caisses c
                LEFT JOIN ventes v ON v.caisse_id=c.id AND DATE(v.date_vente)=? AND v.statut='VALIDEE'
                WHERE c.actif=TRUE GROUP BY c.id, c.nom ORDER BY c.code
                """)) {
                ps.setDate(1, Date.valueOf(date));
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData m = rs.getMetaData();
                    while (rs.next()) {
                        Map<String,Object> r = new LinkedHashMap<>();
                        for (int i=1;i<=m.getColumnCount();i++) r.put(m.getColumnName(i), rs.getObject(i));
                        caisses.add(r);
                    }
                }
            }
            data.put("caisses", caisses);
        } catch (SQLException e) { log.error("chargerRapportJour: {}", e.getMessage(), e); }
        return data;
    }

    @SuppressWarnings("unchecked")
    private void afficherRapport(Map<String,Object> data, LocalDate date) {
        vbRapportGenere.setVisible(true); vbRapportGenere.setManaged(true);

        // KPI cards
        hboxKpiRapport.getChildren().clear();
        hboxKpiRapport.getChildren().addAll(
            kpiCard("TICKETS",   str(data.get("nb_tickets")),    "#3D2010"),
            kpiCard("CA TOTAL",  fcfa(data.get("ca_total")),     "#2E7D32"),
            kpiCard("ESPÈCES",   fcfa(data.get("especes")),      "#2E7D32"),
            kpiCard("WAVE",      fcfa(data.get("wave")),         "#00B4D8"),
            kpiCard("ORANGE M.", fcfa(data.get("orange_money")), "#FF6900"),
            kpiCard("FREE M.",   fcfa(data.get("free_money")),   "#E30613"),
            kpiCard("TICKET MOY",fcfa(data.get("ticket_moyen")), "#C8522A")
        );

        // Tableau par caisse
        List<Map<String,Object>> caisses = (List<Map<String,Object>>) data.getOrDefault("caisses", List.of());
        tvRapportCaisses.setItems(FXCollections.observableArrayList(caisses));

        // Aperçu texte
        taRapportTexte.setText(genererRapportTexte(data, caisses, date));
    }

    private String genererRapportTexte(Map<String,Object> data, List<Map<String,Object>> caisses, LocalDate date) {
        String sep = "═".repeat(60);
        String sep2 = "─".repeat(60);
        StringBuilder sb = new StringBuilder();
        sb.append(sep).append("\n");
        sb.append("      RAPPORT JOURNALIER — LA MÉDINOISE\n");
        sb.append("      Boulangerie · Pâtisserie · Dakar\n");
        sb.append(sep).append("\n");
        sb.append(String.format("Date        : %s%n", date.format(DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy", Locale.FRENCH))));
        sb.append(String.format("Généré le   : %s%n", LocalDateTime.now().format(FMT_DT)));
        sb.append(sep2).append("\n");
        sb.append("RÉSUMÉ GLOBAL\n");
        sb.append(sep2).append("\n");
        sb.append(String.format("%-30s %28s%n","Nb tickets", str(data.get("nb_tickets"))));
        sb.append(String.format("%-30s %28s%n","CA Total",   fcfa(data.get("ca_total"))));
        sb.append(String.format("%-30s %28s%n","Ticket moyen",fcfa(data.get("ticket_moyen"))));
        sb.append(sep2).append("\n");
        sb.append("DÉTAIL PAR MODE DE PAIEMENT\n");
        sb.append(sep2).append("\n");
        String[][] modes = {
            {"Espèces",     fcfa(data.get("especes"))},
            {"Wave",        fcfa(data.get("wave"))},
            {"Orange Money",fcfa(data.get("orange_money"))},
            {"Free Money",  fcfa(data.get("free_money"))},
            {"Crédit",      fcfa(data.get("credit"))}
        };
        for (String[] m : modes) sb.append(String.format("%-30s %28s%n", m[0], m[1]));
        sb.append(sep2).append("\n");
        sb.append("DÉTAIL PAR CAISSE\n");
        sb.append(sep2).append("\n");
        sb.append(String.format("%-20s %8s %15s %15s %15s%n","CAISSE","TICKETS","CA TTC","ESPÈCES","MOBILE"));
        sb.append(sep2).append("\n");
        for (Map<String,Object> c : caisses) {
            BigDecimal mobile = bd(c.get("wave")).add(bd(c.get("orange_money"))).add(bd(c.get("free_money")));
            sb.append(String.format("%-20s %8s %15s %15s %15s%n",
                tronq(str(c.get("caisse")),20),
                str(c.get("nb_tickets")),
                fcfa(c.get("ca_total")),
                fcfa(c.get("especes")),
                FormatUtil.fcfa(mobile)));
        }
        sb.append(sep).append("\n");
        sb.append("             Fin du rapport — La Médinoise\n");
        sb.append(sep).append("\n");
        return sb.toString();
    }

    @FXML private void onImprimerRapport() {
        if (taRapportTexte.getText().isBlank()) return;
        Stage s = new Stage();
        s.initModality(Modality.APPLICATION_MODAL);
        s.setTitle("Rapport — La Médinoise");
        TextArea ta = new TextArea(taRapportTexte.getText());
        ta.setEditable(false);
        ta.setFont(javafx.scene.text.Font.font("Courier New",11));
        ta.setStyle("-fx-background-color:#FAFAFA;");
        Button close = new Button("Fermer");
        close.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white; -fx-padding:8 20; -fx-background-radius:8;");
        close.setOnAction(e->s.close());
        VBox root = new VBox(10, ta, close); root.setPadding(new Insets(14));
        VBox.setVgrow(ta, Priority.ALWAYS);
        s.setScene(new Scene(root, 700, 700)); s.show();
    }

    // ══════════════════════════════════════════════════════════
    //  ACTIONS FXML
    // ══════════════════════════════════════════════════════════
    @FXML private void onClicAlertes() {
        if (tabPane != null) tabPane.getSelectionModel().select(3);
    }

    @FXML private void onCommanderAlerts() {
        new Alert(Alert.AlertType.INFORMATION,
            "Fonctionnalité : Créer un BC groupé depuis les alertes\n"
            + "(Accédez au module Comptabilité → Bons de Commande)").showAndWait();
    }

    @FXML private void onDeconnexion() {
        stopTimelines(); sm.deconnecter();
        try {
            FXMLLoader l = new FXMLLoader(getClass().getResource("/sn/medinoise/caisse/fxml/login.fxml"));
            Stage stage = (Stage) lblUser.getScene().getWindow();
            stage.setScene(new Scene(l.load())); stage.setMaximized(false); stage.centerOnScreen();
        } catch (Exception e) { log.error("Déconnexion", e); }
    }

    private void stopTimelines() {
        if (tlHorloge  != null) tlHorloge.stop();
        if (tlCountdown!= null) tlCountdown.stop();
        if (tlRefresh  != null) tlRefresh.stop();
    }

    // ══════════════════════════════════════════════════════════
    //  CELL FACTORIES
    // ══════════════════════════════════════════════════════════
    private TableCell<Map<String,Object>,String> modeBadgeCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                String mode = str(getTableRow().getItem().get("mode_paiement"));
                Map<String,String> cols = Map.of("ESPECES","#2E7D32","WAVE","#00B4D8",
                    "ORANGE_MONEY","#FF6900","FREE_MONEY","#E30613","CREDIT","#6A1B9A");
                String c = cols.getOrDefault(mode,"#5C3319");
                Label lbl = new Label(mode.replace("_"," "));
                lbl.setStyle("-fx-background-radius:10; -fx-padding:2 8; -fx-font-size:10px;"
                    +" -fx-font-weight:bold; -fx-background-color:"+hexLight(c)+"; -fx-text-fill:"+c+";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        };
    }

    private TableCell<Map<String,Object>,String> statutCaisseCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                boolean ouvert = Boolean.TRUE.equals(getTableRow().getItem().get("session_ouverte"));
                Label lbl = new Label(ouvert ? "● Ouv." : "○ Ferm.");
                lbl.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:"+(ouvert?"#2E7D32":"#7A6255")+";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        };
    }

    private TableCell<Map<String,Object>,String> sessionStatutCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                Label lbl = new Label("● Ouverte");
                lbl.setStyle("-fx-background-radius:10; -fx-padding:3 8; -fx-font-size:10px;"
                    +" -fx-font-weight:bold; -fx-background-color:#E8F5E9; -fx-text-fill:#2E7D32;");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        };
    }

    private TableCell<Map<String,Object>,String> etatStockCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                BigDecimal q = bd(getTableRow().getItem().get("quantite"));
                boolean rupt = q.compareTo(BigDecimal.ZERO)<=0;
                String col = rupt ? "#C62828" : "#E65100";
                Label lbl = new Label(rupt ? "RUPTURE" : "ALERTE");
                lbl.setStyle("-fx-background-radius:12; -fx-padding:3 10; -fx-font-size:11px;"
                    +" -fx-font-weight:bold; -fx-background-color:"+hexLight(col)+"; -fx-text-fill:"+col+";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        };
    }

    private TableCell<Map<String,Object>,String> retardCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setText(null);return;}
                Object retardObj = getTableRow().getItem().get("jours_retard");
                if (retardObj == null) { setText("—"); return; }
                int j = intOf(retardObj);
                String col = j > 7 ? "#C62828" : j > 3 ? "#E65100" : "#F57C00";
                setText(j + " jour(s)");
                setStyle("-fx-font-weight:bold; -fx-text-fill:"+col+";");
                setAlignment(Pos.CENTER);
            }
        };
    }

    // ══════════════════════════════════════════════════════════
    //  WIDGETS UI
    // ══════════════════════════════════════════════════════════
    private HBox barRow(String labelTxt, int labelW, double pct, int maxW, int barH,
                        String col, String valTxt, boolean bold) {
        HBox row = new HBox(8); row.setAlignment(Pos.CENTER_LEFT);
        Label lblJ = lbl(labelTxt, (bold?"12px bold":"11px"), bold?col:"#7A6255");
        lblJ.setPrefWidth(labelW); lblJ.setMinWidth(labelW);
        Region bar = new Region(); bar.setPrefHeight(barH);
        bar.setPrefWidth(Math.max(2, pct * maxW));
        bar.setStyle("-fx-background-color:"+col+"; -fx-background-radius:4;");
        Label lblV = lbl(valTxt, bold?"11px bold":"11px", bold?col:"#5C3319");
        row.getChildren().addAll(lblJ, bar, lblV);
        return row;
    }

    private VBox kpiCard(String titre, String valeur, String col) {
        VBox v = new VBox(4); v.setAlignment(Pos.CENTER);
        v.setStyle("-fx-background-color:"+hexLight(col)+"; -fx-background-radius:10;"
            +" -fx-padding:10 14; -fx-min-width:110;");
        HBox.setHgrow(v, Priority.ALWAYS);
        Label lt = lbl(titre, "10px bold", col);
        Label lv = lbl(valeur, "15px bold", col);
        v.getChildren().addAll(lt, lv); return v;
    }

    // ══════════════════════════════════════════════════════════
    //  UTILITAIRES
    // ══════════════════════════════════════════════════════════
    private List<Map<String,Object>> qMaps(Connection conn, String sql) throws SQLException {
        List<Map<String,Object>> res = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData(); int cols = meta.getColumnCount();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i=1;i<=cols;i++) row.put(meta.getColumnName(i), rs.getObject(i));
                res.add(row);
            }
        }
        return res;
    }

    private Label lbl(String txt, String style, String col) {
        Label l = new Label(txt);
        boolean bold = style.contains("bold"); String sz = style.replace("bold","").trim();
        l.setStyle("-fx-font-size:"+sz+";"+(bold?" -fx-font-weight:bold;":"")+" -fx-text-fill:"+col+";");
        return l;
    }

    private javafx.beans.property.SimpleStringProperty prop(String s) {
        return new javafx.beans.property.SimpleStringProperty(s!=null?s:"");
    }
    private String str(Object o)  { return o!=null?o.toString():""; }
    private String nvl2(String s) { return (s!=null&&!s.isBlank())?s:"—"; }
    private BigDecimal bd(Object o) {
        try { return o!=null ? new BigDecimal(o.toString()) : BigDecimal.ZERO; }
        catch (Exception e) { return BigDecimal.ZERO; }
    }
    private int intOf(Object o) {
        try { return o!=null ? Integer.parseInt(o.toString().split("\\.")[0]) : 0; }
        catch (Exception e) { return 0; }
    }
    private String fcfa(Object o) { return FormatUtil.fcfa(bd(o)); }
    private String tsSubstr(Object o, int s, int e) {
        if (o==null) return ""; String str=o.toString(); return str.length()>=e?str.substring(s,e):str;
    }
    private String hexLight(String hex) {
        try { Color c=Color.web(hex);
            return String.format("rgba(%d,%d,%d,0.13)",(int)(c.getRed()*255),(int)(c.getGreen()*255),(int)(c.getBlue()*255));
        } catch (Exception e) { return "rgba(200,82,42,0.13)"; }
    }
    private String tronq(String s, int n) { return s!=null&&s.length()>n?s.substring(0,n-1)+"…":nvl2(s); }

    // ══════════════════════════════════════════════════════════
    //  DTO
    // ══════════════════════════════════════════════════════════
    private static class DonneesDashboard {
        BigDecimal caJour=BigDecimal.ZERO, caHier=BigDecimal.ZERO;
        BigDecimal caSemaine=BigDecimal.ZERO, caMois=BigDecimal.ZERO;
        BigDecimal valeurStock=BigDecimal.ZERO;
        int ticketsJour=0, ticketsHier=0, nbSem=0, nbMois=0;
        int nbAlertes=0, nbRuptures=0, nbDemandesAttente=0;
        int nbBcCours=0, nbBcRetard=0, nbReferences=0;
        int sessionsOuvertes=0, totalCaisses=0;
        List<Map<String,Object>> performanceCaisses=new ArrayList<>();
        List<Map<String,Object>> sessionsCaisse=new ArrayList<>();
        List<Map<String,Object>> tendance30j=new ArrayList<>();
        List<Map<String,Object>> tendanceCaisses7j=new ArrayList<>();
        List<Map<String,Object>> heuresPointe=new ArrayList<>();
        List<Map<String,Object>> compMois=new ArrayList<>();
        List<Map<String,Object>> ticketMoyenMode=new ArrayList<>();
        List<Map<String,Object>> caFamilles=new ArrayList<>();
        List<Map<String,Object>> caJourSemaine=new ArrayList<>();
        List<Map<String,Object>> topProduits=new ArrayList<>();
        List<Map<String,Object>> paiements=new ArrayList<>();
        List<Map<String,Object>> dernieresVentes=new ArrayList<>();
        List<Map<String,Object>> articlesAlertes=new ArrayList<>();
        List<Map<String,Object>> bcRetard=new ArrayList<>();
    }
}
