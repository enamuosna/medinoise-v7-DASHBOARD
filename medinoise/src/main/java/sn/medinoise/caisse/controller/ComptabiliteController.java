package sn.medinoise.caisse.controller;

import javafx.animation.*;
import javafx.collections.FXCollections;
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
import sn.medinoise.caisse.dao.*;
import sn.medinoise.caisse.model.*;
import sn.medinoise.caisse.session.SessionManager;
import sn.medinoise.caisse.util.FormatUtil;

import java.math.BigDecimal;
import java.net.URL;
import java.sql.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ComptabiliteController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(ComptabiliteController.class);

    // ── Topbar
    @FXML private Label lblModule, lblHeure, lblUser, lblRole;
    @FXML private Label lblNbDemandes, lblNbBC, lblNbBR;

    // ── Menus
    @FXML private Button btnDemandes, btnBons, btnReceptions, btnEcritures, btnFournisseurs;

    // ── Panneaux
    @FXML private StackPane spContenu;
    @FXML private VBox panelDemandes, panelBons, panelReceptions, panelEcritures, panelFournisseurs;

    // ── Tables Demandes
    @FXML private TableView<DemandeAppro> tvDemandes;
    @FXML private TableColumn<DemandeAppro,String> colDNum, colDDate, colDDemandeur,
            colDService, colDPriorite, colDMontant, colDStatut, colDActions;
    @FXML private ComboBox<String> cbFiltreDemande;

    // ── Tables BC
    @FXML private TableView<BonCommande> tvBons;
    @FXML private TableColumn<BonCommande,String> colBNum, colBDate, colBFourn,
            colBMontant, colBLivraison, colBStatut, colBActions;

    // ── Tables BR / Écritures / Fournisseurs
    @FXML private TableView<Map<String,Object>> tvReceptions, tvEcritures, tvFournisseurs;
    @FXML private TableColumn<Map<String,Object>,String>
            colRNum, colRDate, colRFourn, colRBC, colRMontant, colRStatut, colRActions;
    @FXML private TableColumn<Map<String,Object>,String>
            colENum, colEDate, colEType, colEDesc, colEDebit, colECredit, colEVal, colEActions;
    @FXML private TableColumn<Map<String,Object>,String>
            colFCode, colFNom, colFTel, colFMail, colFNinea;
    @FXML private Label lblTotalDebits, lblTotalCredits, lblSolde;

    // ── DAOs
    private final DemandeApproDAO demandeDAO  = new DemandeApproDAO();
    private final BonCommandeDAO  bcDAO       = new BonCommandeDAO();
    private final BonReceptionDAO brDAO       = new BonReceptionDAO();
    private final SessionManager  sm          = SessionManager.getInstance();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurerTopbar();
        configurerHorloge();
        configurerColonnes();
        cbFiltreDemande.setItems(FXCollections.observableArrayList(
            "Tous","EN_ATTENTE","APPROUVEE","REJETEE","EN_COMMANDE","LIVREE"));
        chargerStats();
        chargerDemandes();
        afficherPanel(panelDemandes, btnDemandes);
    }

    // ─────────────────────────────────────────────────────────
    //  TOPBAR & HORLOGE
    // ─────────────────────────────────────────────────────────
    private void configurerTopbar() {
        boolean isOrdo  = sm.hasRole("ORDONNATEUR_MATIERES");
        boolean isAdmin = sm.hasRole("ADMIN");
        lblModule.setText(isOrdo ? "📋 Ordonnateur des Matières" : "📒 Comptable des Matières");
        if (sm.getUtilisateurConnecte() != null) {
            lblUser.setText(sm.getUtilisateurConnecte().getNomComplet());
            lblRole.setText(sm.getUtilisateurConnecte().getRole().getLibelle());
        }
        if (!isOrdo && !isAdmin) {
            btnBons.setVisible(false); btnBons.setManaged(false);
        }
    }

    private void configurerHorloge() {
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(1), e ->
            lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))));
        t.setCycleCount(Animation.INDEFINITE); t.play();
        lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
    }

    // ─────────────────────────────────────────────────────────
    //  STATS
    // ─────────────────────────────────────────────────────────
    private void chargerStats() {
        if (lblNbDemandes != null)
            lblNbDemandes.setText(String.valueOf(demandeDAO.findEnAttente().size()));
        if (lblNbBC != null) {
            long nb = bcDAO.findByStatut("ENVOYE").size() + bcDAO.findByStatut("PARTIELLEMENT_LIVRE").size();
            lblNbBC.setText(String.valueOf(nb));
        }
        if (lblNbBR != null) {
            String sql = "SELECT COUNT(*) FROM bons_reception WHERE DATE(date_reception)=CURRENT_DATE";
            try (Connection c = DatabaseConfig.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) lblNbBR.setText(String.valueOf(rs.getInt(1)));
            } catch (SQLException e) { lblNbBR.setText("0"); }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  NAVIGATION PANNEAUX
    // ─────────────────────────────────────────────────────────
    private void afficherPanel(VBox panel, Button btn) {
        List.of(panelDemandes, panelBons, panelReceptions, panelEcritures, panelFournisseurs)
            .forEach(p -> { p.setVisible(false); p.setManaged(false); });
        List.of(btnDemandes, btnBons, btnReceptions, btnEcritures, btnFournisseurs)
            .forEach(b -> b.getStyleClass().remove("menu-btn-actif"));
        panel.setVisible(true); panel.setManaged(true);
        if (btn != null) btn.getStyleClass().add("menu-btn-actif");
    }

    @FXML private void onMenuDemandes()    { chargerDemandes();    afficherPanel(panelDemandes,    btnDemandes); }
    @FXML private void onMenuBons()        { chargerBons();        afficherPanel(panelBons,         btnBons); }
    @FXML private void onMenuReceptions()  { chargerReceptions();  afficherPanel(panelReceptions,  btnReceptions); }
    @FXML private void onMenuEcritures()   { chargerEcritures();   afficherPanel(panelEcritures,   btnEcritures); }
    @FXML private void onMenuFournisseurs(){ chargerFournisseurs(); afficherPanel(panelFournisseurs,btnFournisseurs); }

    // ─────────────────────────────────────────────────────────
    //  CHARGEMENT DONNÉES
    // ─────────────────────────────────────────────────────────
    private void chargerDemandes() {
        String filtre = cbFiltreDemande.getValue();
        List<DemandeAppro> list = (filtre == null || "Tous".equals(filtre))
            ? demandeDAO.findAll()
            : demandeDAO.findAll().stream()
                .filter(d -> filtre.equals(d.getStatut().name())).toList();
        tvDemandes.setItems(FXCollections.observableArrayList(list));
    }

    @FXML private void onFiltrerDemandes() { chargerDemandes(); }

    private void chargerBons() {
        tvBons.setItems(FXCollections.observableArrayList(bcDAO.findAll()));
    }

    private void chargerReceptions() {
        List<Map<String,Object>> list = new ArrayList<>();
        String sql = """
            SELECT br.id, br.numero, br.date_reception, fo.nom AS fourn_nom,
                   bc.numero AS bc_num, br.montant_total, br.statut, br.observations
            FROM bons_reception br
            JOIN fournisseurs fo ON fo.id = br.fournisseur_id
            LEFT JOIN bons_commande bc ON bc.id = br.bc_id
            ORDER BY br.date_reception DESC
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    row.put(meta.getColumnName(i), rs.getObject(i));
                list.add(row);
            }
        } catch (SQLException e) { log.error("chargerReceptions: {}", e.getMessage(), e); }
        tvReceptions.setItems(FXCollections.observableArrayList(list));
    }

    private void chargerEcritures() {
        List<Map<String,Object>> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT * FROM ecritures_comptables ORDER BY date_ecriture DESC LIMIT 200");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    row.put(meta.getColumnName(i), rs.getObject(i));
                list.add(row);
            }
        } catch (SQLException e) { log.error("chargerEcritures: {}", e.getMessage(), e); }
        tvEcritures.setItems(FXCollections.observableArrayList(list));

        // Totaux du mois courant
        String sqlTot = """
            SELECT COALESCE(SUM(montant_debit),0) AS d, COALESCE(SUM(montant_credit),0) AS cr
            FROM ecritures_comptables
            WHERE date_ecriture >= date_trunc('month', NOW())
            """;
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(sqlTot);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                BigDecimal d = rs.getBigDecimal("d"), cr = rs.getBigDecimal("cr");
                if (lblTotalDebits != null) lblTotalDebits.setText(FormatUtil.fcfa(d));
                if (lblTotalCredits != null) lblTotalCredits.setText(FormatUtil.fcfa(cr));
                if (lblSolde != null) lblSolde.setText(FormatUtil.fcfa(cr.subtract(d)));
            }
        } catch (SQLException e) { log.error("chargerTotaux: {}", e.getMessage(), e); }
    }

    private void chargerFournisseurs() {
        List<Map<String,Object>> list = new ArrayList<>();
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT * FROM fournisseurs WHERE actif=TRUE ORDER BY nom");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    row.put(meta.getColumnName(i), rs.getObject(i));
                list.add(row);
            }
        } catch (SQLException e) { log.error("chargerFournisseurs: {}", e.getMessage(), e); }
        tvFournisseurs.setItems(FXCollections.observableArrayList(list));
    }

    // ─────────────────────────────────────────────────────────
    //  CONFIGURATION COLONNES TABLE
    // ─────────────────────────────────────────────────────────
    private void configurerColonnes() {
        // ── Demandes
        colDNum.setCellValueFactory(c -> prop(c.getValue().getNumero()));
        colDDate.setCellValueFactory(c -> prop(c.getValue().getDateDemande() != null ?
            c.getValue().getDateDemande().format(DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")) : ""));
        colDDemandeur.setCellValueFactory(c -> prop(c.getValue().getDemandeurNom()));
        colDService.setCellValueFactory(c -> prop(nvl(c.getValue().getService())));
        colDPriorite.setCellFactory(col -> statutCell(
            d -> d.getPriorite().getLibelle(),
            d -> switch(d.getPriorite()) {
                case URGENTE -> "#C62828"; case BASSE -> "#388E3C"; default -> "#E65100";
            }));
        colDPriorite.setCellValueFactory(c -> prop(c.getValue().getPriorite().getLibelle()));
        colDMontant.setCellValueFactory(c -> prop(FormatUtil.fcfa(c.getValue().getMontantEstime())));
        colDStatut.setCellFactory(col -> statutCell(
            d -> d.getStatut().getLibelle(), d -> d.getStatut().getCouleur()));
        colDStatut.setCellValueFactory(c -> prop(c.getValue().getStatut().getLibelle()));
        colDActions.setCellFactory(col -> new TableCell<>() {
            private final Button bAppr = btn("✓ Approuver","#2E7D32");
            private final Button bRej  = btn("✗ Rejeter","#C62828");
            private final Button bBC   = btn("→ Créer BC","#1565C0");
            private final HBox   hb    = new HBox(5, bAppr, bRej, bBC);
            {
                hb.setAlignment(Pos.CENTER);
                bAppr.setOnAction(e -> {
                    DemandeAppro d = getTableView().getItems().get(getIndex());
                    if (confirm("Approuver la demande " + d.getNumero() + " ?")) {
                        demandeDAO.traiter(d.getId(),"APPROUVEE",sm.getUtilisateurConnecte().getId());
                        chargerDemandes(); chargerStats();
                    }
                });
                bRej.setOnAction(e -> {
                    DemandeAppro d = getTableView().getItems().get(getIndex());
                    if (confirm("Rejeter la demande " + d.getNumero() + " ?")) {
                        demandeDAO.traiter(d.getId(),"REJETEE",sm.getUtilisateurConnecte().getId());
                        chargerDemandes(); chargerStats();
                    }
                });
                bBC.setOnAction(e -> {
                    if (!isEmpty()) {
                        DemandeAppro d = getTableView().getItems().get(getIndex());
                        if (d.getStatut() == DemandeAppro.Statut.APPROUVEE)
                            ouvrirDialogBC(d);
                    }
                });
            }
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getIndex() >= getTableView().getItems().size()) { setGraphic(null); return; }
                DemandeAppro d = getTableView().getItems().get(getIndex());
                boolean canAppr = d.getStatut() == DemandeAppro.Statut.EN_ATTENTE
                    && sm.hasAnyRole("ORDONNATEUR_MATIERES","ADMIN");
                boolean canBC   = d.getStatut() == DemandeAppro.Statut.APPROUVEE
                    && sm.hasAnyRole("ORDONNATEUR_MATIERES","ADMIN");
                bAppr.setVisible(canAppr); bAppr.setManaged(canAppr);
                bRej.setVisible(canAppr);  bRej.setManaged(canAppr);
                bBC.setVisible(canBC);     bBC.setManaged(canBC);
                setGraphic((canAppr || canBC) ? hb : null);
            }
        });

        // ── Bons de Commande
        colBNum.setCellValueFactory(c -> prop(c.getValue().getNumero()));
        colBDate.setCellValueFactory(c -> prop(c.getValue().getDateCommande() != null ?
            c.getValue().getDateCommande().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : ""));
        colBFourn.setCellValueFactory(c -> prop(c.getValue().getFournisseurNom()));
        colBMontant.setCellValueFactory(c -> prop(FormatUtil.fcfa(c.getValue().getMontantTtc())));
        colBLivraison.setCellValueFactory(c -> prop(c.getValue().getDateLivraisonPrevue() != null ?
            c.getValue().getDateLivraisonPrevue().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "—"));
        colBStatut.setCellFactory(col -> statutCell(
            bc -> bc.getStatut().getLibelle(), bc -> bc.getStatut().getCouleur()));
        colBStatut.setCellValueFactory(c -> prop(c.getValue().getStatut().getLibelle()));
        colBActions.setCellFactory(col -> new TableCell<>() {
            private final Button bVoir = btn("👁 Voir","#1565C0");
            private final Button bEnv  = btn("📤 Envoyer","#2E7D32");
            private final Button bBR   = btn("📦 Réceptionner","#C8522A");
            private final HBox   hb    = new HBox(5, bVoir, bEnv, bBR);
            {
                hb.setAlignment(Pos.CENTER);
                bVoir.setOnAction(e -> { if (!isEmpty()) voirBC(getTableView().getItems().get(getIndex())); });
                bEnv.setOnAction(e -> {
                    if (!isEmpty()) {
                        BonCommande bc = getTableView().getItems().get(getIndex());
                        if (bc.getStatut() == BonCommande.Statut.BROUILLON) {
                            bcDAO.changerStatut(bc.getId(),"ENVOYE");
                            chargerBons(); chargerStats();
                        }
                    }
                });
                bBR.setOnAction(e -> {
                    if (!isEmpty()) {
                        BonCommande bc = getTableView().getItems().get(getIndex());
                        if (bc.getStatut() == BonCommande.Statut.ENVOYE
                                || bc.getStatut() == BonCommande.Statut.PARTIELLEMENT_LIVRE)
                            ouvrirDialogBR(bc);
                    }
                });
            }
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : hb);
            }
        });

        // ── Réceptions
        colRNum.setCellValueFactory(c -> prop((String)c.getValue().get("numero")));
        colRDate.setCellValueFactory(c -> {
            Object d = c.getValue().get("date_reception");
            return prop(d != null ? d.toString().substring(0,10) : "");
        });
        colRFourn.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("fourn_nom"))));
        colRBC.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("bc_num"))));
        colRMontant.setCellValueFactory(c -> {
            Object v = c.getValue().get("montant_total");
            return prop(v != null ? FormatUtil.fcfa(new BigDecimal(v.toString())) : "0 F");
        });
        colRStatut.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("statut"))));
        if (colRActions != null) {
            colRActions.setCellFactory(col -> new TableCell<>() {
                private final Button bVoir = btn("👁 Voir","#1565C0");
                { bVoir.setOnAction(e -> {
                    if (!isEmpty()) {
                        Object idObj = getTableView().getItems().get(getIndex()).get("id");
                        if (idObj != null) voirBR(((Number)idObj).intValue());
                    }
                }); }
                @Override protected void updateItem(String v, boolean empty) {
                    super.updateItem(v, empty); setGraphic(empty ? null : bVoir);
                }
            });
        }

        // ── Écritures
        colENum.setCellValueFactory(c -> prop((String)c.getValue().get("numero")));
        colEDate.setCellValueFactory(c -> { Object d = c.getValue().get("date_ecriture");
            return prop(d != null ? d.toString().substring(0,10) : ""); });
        colEType.setCellValueFactory(c -> prop((String)c.getValue().get("type_ecriture")));
        colEDesc.setCellValueFactory(c -> prop((String)c.getValue().get("description")));
        colEDebit.setCellValueFactory(c -> { Object v = c.getValue().get("montant_debit");
            return prop(v != null ? FormatUtil.fcfa(new BigDecimal(v.toString())) : ""); });
        colECredit.setCellValueFactory(c -> { Object v = c.getValue().get("montant_credit");
            return prop(v != null ? FormatUtil.fcfa(new BigDecimal(v.toString())) : ""); });
        colEVal.setCellValueFactory(c -> prop(Boolean.TRUE.equals(c.getValue().get("valide")) ? "✓" : "—"));
        if (colEActions != null) {
            colEActions.setCellFactory(col -> new TableCell<>() {
                private final Button bVal = btn("✓ Valider","#2E7D32");
                { bVal.setOnAction(e -> {
                    if (!isEmpty()) {
                        Object idObj = getTableView().getItems().get(getIndex()).get("id");
                        if (idObj != null) validerEcriture(((Number)idObj).intValue());
                    }
                }); }
                @Override protected void updateItem(String v, boolean empty) {
                    super.updateItem(v, empty);
                    if (empty || getIndex() >= getTableView().getItems().size()) { setGraphic(null); return; }
                    boolean validee = Boolean.TRUE.equals(getTableView().getItems().get(getIndex()).get("valide"));
                    setGraphic(validee ? null : bVal);
                }
            });
        }

        // ── Fournisseurs
        colFCode.setCellValueFactory(c -> prop((String)c.getValue().get("code")));
        colFNom.setCellValueFactory(c -> prop((String)c.getValue().get("nom")));
        colFTel.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("telephone"))));
        colFMail.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("email"))));
        colFNinea.setCellValueFactory(c -> prop(nvl2((String)c.getValue().get("ninea"))));
    }

    // ─────────────────────────────────────────────────────────
    //  ACTIONS FXML — BOUTONS PRINCIPAUX
    // ─────────────────────────────────────────────────────────
    @FXML private void onNouveauBC()         { ouvrirDialogBC(null); }
    @FXML private void onNouvelleReception() { ouvrirDialogBR(null); }
    @FXML private void onNouvelleEcriture()  { ouvrirDialogEcriture(); }
    @FXML private void onNouveauFournisseur(){ ouvrirDialogFournisseur(); }

    // ─────────────────────────────────────────────────────────
    //  DIALOG — NOUVEAU BON DE COMMANDE
    // ─────────────────────────────────────────────────────────
    private void ouvrirDialogBC(DemandeAppro fromDemande) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle(fromDemande != null ?
            "Bon de Commande — depuis " + fromDemande.getNumero() : "Nouveau Bon de Commande");

        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color:#F5EEE4;");

        VBox root = new VBox(14);
        root.setPadding(new Insets(24));
        root.setStyle("-fx-background-color:#F5EEE4;");

        // Titre
        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Label titre = new Label("📋 Créer un Bon de Commande");
        titre.setStyle("-fx-font-size:20px; -fx-font-weight:bold; -fx-text-fill:#3D2010;");
        header.getChildren().add(titre);

        // ── Section 1 : En-tête BC
        VBox secHeader = section("Informations générales");
        GridPane grid = new GridPane();
        grid.setHgap(14); grid.setVgap(10);

        Label lbF = formLabel("Fournisseur *");
        ComboBox<Fournisseur> cbF = new ComboBox<>();
        cbF.setItems(FXCollections.observableArrayList(bcDAO.findFournisseurs()));
        cbF.setPromptText("Sélectionner un fournisseur...");
        cbF.setMaxWidth(Double.MAX_VALUE);

        Label lbLiv = formLabel("Date livraison prévue");
        DatePicker dpLiv = new DatePicker();

        Label lbCond = formLabel("Conditions de paiement");
        TextField tfCond = new TextField(); tfCond.setPromptText("ex: 30 jours net");

        Label lbLieu = formLabel("Lieu de livraison");
        TextField tfLieu = new TextField(); tfLieu.setPromptText("ex: Boulangerie Médinoise, Dakar");

        Label lbObs = formLabel("Observations");
        TextField tfObs = new TextField(); tfObs.setPromptText("Notes...");

        // Pré-remplir depuis demande
        if (fromDemande != null && fromDemande.getMotif() != null)
            tfObs.setText("DA: " + fromDemande.getNumero() + " — " + fromDemande.getMotif());

        styleField(cbF); styleField(dpLiv); styleField(tfCond); styleField(tfLieu); styleField(tfObs);

        grid.addRow(0, lbF, cbF);     GridPane.setHgrow(cbF, Priority.ALWAYS);
        grid.addRow(1, lbLiv, dpLiv);
        grid.addRow(2, lbCond, tfCond); GridPane.setHgrow(tfCond, Priority.ALWAYS);
        grid.addRow(3, lbLieu, tfLieu); GridPane.setHgrow(tfLieu, Priority.ALWAYS);
        grid.addRow(4, lbObs, tfObs);  GridPane.setHgrow(tfObs, Priority.ALWAYS);
        secHeader.getChildren().add(grid);

        // ── Section 2 : Articles
        VBox secArticles = section("Articles à commander");
        TableView<LigneCommande> tvL = new TableView<>();
        tvL.setStyle("-fx-border-color:#EDE0D0; -fx-background-color:white;");
        tvL.setPrefHeight(200);

        TableColumn<LigneCommande,String> cNom  = col("Article", 230, lc -> prop(lc.getDesignation()));
        TableColumn<LigneCommande,String> cQte  = col("Qté", 70, lc -> prop(lc.getQuantite().toPlainString()));
        TableColumn<LigneCommande,String> cUnit = col("Unité", 70, lc -> prop(lc.getUnite()));
        TableColumn<LigneCommande,String> cPU   = col("P.U HT", 100, lc -> prop(FormatUtil.fcfa(lc.getPrixUnitaireHt())));
        TableColumn<LigneCommande,String> cTTC  = col("Montant TTC", 110, lc -> prop(FormatUtil.fcfa(lc.getMontantTtc())));
        TableColumn<LigneCommande,Void>   cDel  = new TableColumn<>("");
        cDel.setPrefWidth(36);
        cDel.setCellFactory(c -> new TableCell<>() {
            private final Button b = new Button("✕");
            { b.setStyle("-fx-background-color:transparent; -fx-text-fill:#C62828; -fx-cursor:hand;");
              b.setOnAction(e -> { tvL.getItems().remove(getIndex()); }); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });
        tvL.getColumns().addAll(cNom, cQte, cUnit, cPU, cTTC, cDel);

        // Pré-remplir depuis demande
        if (fromDemande != null && !fromDemande.getLignes().isEmpty()) {
            for (LigneDemande ld : fromDemande.getLignes()) {
                LigneCommande lc = new LigneCommande();
                lc.setProduitId(ld.getProduitId());
                lc.setDesignation(ld.getProduitNom());
                lc.setQuantite(ld.getQuantiteDemandee() != null ? ld.getQuantiteDemandee() : BigDecimal.ONE);
                lc.setPrixUnitaireHt(ld.getPrixUnitaireEstime() != null ? ld.getPrixUnitaireEstime() : BigDecimal.ZERO);
                lc.setUnite(ld.getUnite() != null ? ld.getUnite() : "KG");
                tvL.getItems().add(lc);
            }
        }

        // Saisie article
        List<Produit> produits = new ProduitDAO().findActifs();
        ComboBox<Produit> cbP = new ComboBox<>(FXCollections.observableArrayList(produits));
        cbP.setPromptText("Article..."); cbP.setPrefWidth(250);
        TextField tfQ  = new TextField(); tfQ.setPromptText("Qté"); tfQ.setPrefWidth(70);
        ComboBox<String> cbU = new ComboBox<>(FXCollections.observableArrayList(
            "KG","L","PIECE","SAC","CARTON","BOITE","TONNE","LITRE"));
        cbU.setValue("KG"); cbU.setPrefWidth(80);
        TextField tfPU = new TextField(); tfPU.setPromptText("Prix HT (F)"); tfPU.setPrefWidth(110);
        Button btnAdd  = btn("+ Ajouter", "#C8522A");

        btnAdd.setOnAction(e -> {
            if (cbP.getValue() == null || tfQ.getText().isBlank() || tfPU.getText().isBlank()) {
                afficherAlerte("Renseignez l'article, la quantité et le prix."); return;
            }
            try {
                LigneCommande l = new LigneCommande();
                l.setProduitId(cbP.getValue().getId());
                l.setDesignation(cbP.getValue().getDesignation());
                l.setQuantite(new BigDecimal(tfQ.getText().trim()));
                l.setPrixUnitaireHt(new BigDecimal(tfPU.getText().trim()));
                l.setUnite(cbU.getValue());
                tvL.getItems().add(l);
                cbP.setValue(null); tfQ.clear(); tfPU.clear();
            } catch (NumberFormatException ex) { afficherAlerte("Quantité/prix invalide."); }
        });

        HBox ligneSaisie = new HBox(8, cbP, tfQ, cbU, tfPU, btnAdd);
        ligneSaisie.setAlignment(Pos.CENTER_LEFT);

        // Total TTC
        Label lblTot = new Label("Total TTC : 0 F");
        lblTot.setStyle("-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:#C8522A;");
        tvL.getItems().addListener(
            (javafx.collections.ListChangeListener<LigneCommande>) c -> {
                BigDecimal tot = tvL.getItems().stream()
                    .map(LigneCommande::getMontantTtc)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
                lblTot.setText("Total TTC : " + FormatUtil.fcfa(tot));
            });

        secArticles.getChildren().addAll(ligneSaisie, tvL, lblTot);

        // ── Bouton Enregistrer
        Button btnSave = new Button("✓  Enregistrer le Bon de Commande");
        btnSave.setStyle("-fx-background-color:linear-gradient(to bottom,#2E7D32,#1B5E20);"
            + "-fx-text-fill:white; -fx-font-size:15px; -fx-font-weight:bold;"
            + "-fx-background-radius:12; -fx-padding:14 0; -fx-cursor:hand;");
        btnSave.setMaxWidth(Double.MAX_VALUE);

        btnSave.setOnAction(e -> {
            if (cbF.getValue() == null) { afficherAlerte("Sélectionnez un fournisseur."); return; }
            if (tvL.getItems().isEmpty()) { afficherAlerte("Ajoutez au moins un article."); return; }
            BonCommande bc = new BonCommande();
            bc.setNumero(bcDAO.genererNumero());
            bc.setFournisseurId(cbF.getValue().getId());
            bc.setOrdinateurId(sm.getUtilisateurConnecte().getId());
            bc.setDateLivraisonPrevue(dpLiv.getValue());
            bc.setConditionsPaiement(tfCond.getText());
            bc.setLieuLivraison(tfLieu.getText());
            bc.setObservations(tfObs.getText());
            bc.setStatut(BonCommande.Statut.BROUILLON);
            bc.setLignes(new ArrayList<>(tvL.getItems()));
            if (fromDemande != null) bc.setDemandeId(fromDemande.getId());
            bc.recalculer();
            int id = bcDAO.sauvegarder(bc);
            if (id > 0) {
                if (fromDemande != null)
                    demandeDAO.traiter(fromDemande.getId(),"EN_COMMANDE",
                        sm.getUtilisateurConnecte().getId());
                stage.close();
                chargerBons(); chargerDemandes(); chargerStats();
                afficherPanel(panelBons, btnBons);
            } else afficherAlerte("Erreur lors de l'enregistrement en base.");
        });

        root.getChildren().addAll(header, secHeader, secArticles, btnSave);
        scroll.setContent(root);
        stage.setScene(new Scene(scroll, 780, 680));
        stage.show();
    }

    // ─────────────────────────────────────────────────────────
    //  DIALOG — BON DE RÉCEPTION
    // ─────────────────────────────────────────────────────────
    private void ouvrirDialogBR(BonCommande bc) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle(bc != null ? "Réception — BC " + bc.getNumero() : "Nouveau Bon de Réception");

        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color:#F5EEE4;");

        VBox root = new VBox(14);
        root.setPadding(new Insets(24));
        root.setStyle("-fx-background-color:#F5EEE4;");

        Label titre = new Label("📦 Bon de Réception");
        titre.setStyle("-fx-font-size:20px; -fx-font-weight:bold; -fx-text-fill:#3D2010;");

        // ── En-tête
        VBox secHeader = section("Informations réception");
        GridPane grid = new GridPane();
        grid.setHgap(14); grid.setVgap(10);

        // Fournisseur
        ComboBox<Fournisseur> cbF = new ComboBox<>();
        cbF.setItems(FXCollections.observableArrayList(bcDAO.findFournisseurs()));
        cbF.setMaxWidth(Double.MAX_VALUE);
        if (bc != null) {
            cbF.getItems().stream()
                .filter(f -> f.getId() == bc.getFournisseurId()).findFirst()
                .ifPresent(cbF::setValue);
            cbF.setDisable(true);
        }

        // BC lié
        ComboBox<BonCommande> cbBC = new ComboBox<>();
        List<BonCommande> bcsOuverts = new ArrayList<>();
        bcsOuverts.addAll(bcDAO.findByStatut("ENVOYE"));
        bcsOuverts.addAll(bcDAO.findByStatut("PARTIELLEMENT_LIVRE"));
        cbBC.setItems(FXCollections.observableArrayList(bcsOuverts));
        cbBC.setPromptText("BC lié (optionnel)");
        if (bc != null) { cbBC.setValue(bc); cbBC.setDisable(true); }
        cbBC.setMaxWidth(Double.MAX_VALUE);

        // BL fournisseur
        TextField tfBL = new TextField(); tfBL.setPromptText("N° BL fournisseur");
        ComboBox<String> cbStatut = new ComboBox<>(FXCollections.observableArrayList(
            "VALIDE","PARTIEL","LITIGE"));
        cbStatut.setValue("VALIDE");
        TextField tfObs = new TextField(); tfObs.setPromptText("Observations...");

        styleField(cbF); styleField(cbBC); styleField(tfBL); styleField(cbStatut); styleField(tfObs);

        grid.addRow(0, formLabel("Fournisseur *"), cbF); GridPane.setHgrow(cbF, Priority.ALWAYS);
        grid.addRow(1, formLabel("BC lié"), cbBC);       GridPane.setHgrow(cbBC, Priority.ALWAYS);
        grid.addRow(2, formLabel("N° BL Fourn."), tfBL); GridPane.setHgrow(tfBL, Priority.ALWAYS);
        grid.addRow(3, formLabel("Statut"), cbStatut);
        grid.addRow(4, formLabel("Observations"), tfObs); GridPane.setHgrow(tfObs, Priority.ALWAYS);
        secHeader.getChildren().add(grid);

        // ── Articles reçus
        VBox secArticles = section("Marchandises reçues");
        TableView<LigneBonReception> tvL = new TableView<>();
        tvL.setPrefHeight(220);
        tvL.setStyle("-fx-border-color:#EDE0D0; -fx-background-color:white;");

        TableColumn<LigneBonReception,String> cNom  = col("Article", 190, l -> prop(l.getProduitNom()));
        TableColumn<LigneBonReception,String> cQR   = col("Qté Reçue", 90, l -> prop(l.getQuantiteRecue() != null ? l.getQuantiteRecue().toPlainString() : ""));
        TableColumn<LigneBonReception,String> cQC   = col("Conforme", 90, l -> prop(l.getQuantiteConforme() != null ? l.getQuantiteConforme().toPlainString() : ""));
        TableColumn<LigneBonReception,String> cPU   = col("P.U HT", 100, l -> prop(FormatUtil.fcfa(l.getPrixUnitaireHt())));
        TableColumn<LigneBonReception,String> cMt   = col("Montant TTC", 110, l -> prop(FormatUtil.fcfa(l.getMontantTtc())));
        TableColumn<LigneBonReception,Void>   cDel  = new TableColumn<>("");
        cDel.setPrefWidth(36);
        cDel.setCellFactory(c -> new TableCell<>() {
            private final Button b = new Button("✕");
            { b.setStyle("-fx-background-color:transparent; -fx-text-fill:#C62828; -fx-cursor:hand;");
              b.setOnAction(e -> tvL.getItems().remove(getIndex())); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });
        tvL.getColumns().addAll(cNom, cQR, cQC, cPU, cMt, cDel);

        // Pré-remplir depuis BC
        if (bc != null) {
            List<LigneCommande> lignesBC = bcDAO.findLignes(bc.getId());
            for (LigneCommande lc : lignesBC) {
                BigDecimal reste = lc.getQuantite().subtract(
                    lc.getQuantiteLivree() != null ? lc.getQuantiteLivree() : BigDecimal.ZERO);
                if (reste.compareTo(BigDecimal.ZERO) > 0) {
                    LigneBonReception l = new LigneBonReception();
                    l.setProduitId(lc.getProduitId());
                    l.setProduitNom(lc.getDesignation());
                    l.setLcId(lc.getId());
                    l.setQuantiteRecue(reste);
                    l.setQuantiteConforme(reste);
                    l.setPrixUnitaireHt(lc.getPrixUnitaireHt());
                    l.setTvaTaux(lc.getTvaTaux());
                    tvL.getItems().add(l);
                }
            }
        }

        // Saisie manuelle
        List<Produit> produits = new ProduitDAO().findActifs();
        ComboBox<Produit> cbP = new ComboBox<>(FXCollections.observableArrayList(produits));
        cbP.setPromptText("Article..."); cbP.setPrefWidth(240);
        TextField tfQR  = new TextField(); tfQR.setPromptText("Qté Reçue"); tfQR.setPrefWidth(80);
        TextField tfQC  = new TextField(); tfQC.setPromptText("Qté Conforme"); tfQC.setPrefWidth(80);
        TextField tfPU2 = new TextField(); tfPU2.setPromptText("Prix HT (F)"); tfPU2.setPrefWidth(100);
        Button btnAdd   = btn("+ Ajouter","#C8522A");

        btnAdd.setOnAction(e -> {
            if (cbP.getValue() == null || tfQR.getText().isBlank()) return;
            try {
                LigneBonReception l = new LigneBonReception();
                l.setProduitId(cbP.getValue().getId());
                l.setProduitNom(cbP.getValue().getDesignation());
                l.setQuantiteRecue(new BigDecimal(tfQR.getText().trim()));
                l.setQuantiteConforme(tfQC.getText().isBlank()
                    ? new BigDecimal(tfQR.getText().trim())
                    : new BigDecimal(tfQC.getText().trim()));
                l.setPrixUnitaireHt(tfPU2.getText().isBlank() ? BigDecimal.ZERO
                    : new BigDecimal(tfPU2.getText().trim()));
                tvL.getItems().add(l);
                cbP.setValue(null); tfQR.clear(); tfQC.clear(); tfPU2.clear();
            } catch (NumberFormatException ex) { afficherAlerte("Valeur numérique invalide."); }
        });

        HBox saisie = new HBox(8, cbP, tfQR, tfQC, tfPU2, btnAdd);
        saisie.setAlignment(Pos.CENTER_LEFT);

        Label lblTot = new Label("Montant total : 0 F");
        lblTot.setStyle("-fx-font-size:16px; -fx-font-weight:bold; -fx-text-fill:#C8522A;");
        tvL.getItems().addListener((javafx.collections.ListChangeListener<LigneBonReception>) c -> {
            BigDecimal tot = tvL.getItems().stream()
                .map(LigneBonReception::getMontantTtc)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            lblTot.setText("Montant total : " + FormatUtil.fcfa(tot));
        });

        secArticles.getChildren().addAll(saisie, tvL, lblTot);

        // ── Bouton Enregistrer
        Button btnSave = new Button("📦  Enregistrer la Réception");
        btnSave.setStyle("-fx-background-color:linear-gradient(to bottom,#2E7D32,#1B5E20);"
            + "-fx-text-fill:white; -fx-font-size:15px; -fx-font-weight:bold;"
            + "-fx-background-radius:12; -fx-padding:14 0; -fx-cursor:hand;");
        btnSave.setMaxWidth(Double.MAX_VALUE);

        btnSave.setOnAction(e -> {
            if (cbF.getValue() == null) { afficherAlerte("Sélectionnez un fournisseur."); return; }
            if (tvL.getItems().isEmpty()) { afficherAlerte("Ajoutez au moins une ligne."); return; }

            BonReception br = new BonReception();
            br.setNumero(brDAO.genererNumero());
            br.setFournisseurId(cbF.getValue().getId());
            br.setFournisseurNom(cbF.getValue().getNom());
            br.setReceptionnaireId(sm.getUtilisateurConnecte().getId());
            if (cbBC.getValue() != null) br.setBcId(cbBC.getValue().getId());
            br.setStatut(BonReception.Statut.valueOf(cbStatut.getValue()));
            br.setNumeroBLFournisseur(tfBL.getText().trim());
            br.setObservations(tfObs.getText().trim());
            br.setLignes(new ArrayList<>(tvL.getItems()));
            br.recalculer();

            int id = brDAO.sauvegarder(br, sm.getUtilisateurConnecte().getId());
            if (id > 0) {
                stage.close();
                chargerReceptions(); chargerStats();
                if (panelReceptions.isVisible()) chargerReceptions();
                else afficherPanel(panelReceptions, btnReceptions);
            } else afficherAlerte("Erreur lors de l'enregistrement.");
        });

        root.getChildren().addAll(titre, secHeader, secArticles, btnSave);
        scroll.setContent(root);
        stage.setScene(new Scene(scroll, 820, 700));
        stage.show();
    }

    // ─────────────────────────────────────────────────────────
    //  DIALOG — ÉCRITURE COMPTABLE MANUELLE
    // ─────────────────────────────────────────────────────────
    private void ouvrirDialogEcriture() {
        Stage s = new Stage(); s.initModality(Modality.APPLICATION_MODAL);
        s.setTitle("Nouvelle Écriture Comptable");
        VBox root = new VBox(12); root.setPadding(new Insets(24));
        root.setStyle("-fx-background-color:#F5EEE4;");
        Label titre = new Label("📒 Nouvelle Écriture Comptable");
        titre.setStyle("-fx-font-size:18px; -fx-font-weight:bold; -fx-text-fill:#3D2010;");

        ComboBox<String> cbType = new ComboBox<>(FXCollections.observableArrayList(
            "ACHAT","RECEPTION","SORTIE","AJUSTEMENT","INVENTAIRE"));
        cbType.setPromptText("Type..."); cbType.setMaxWidth(Double.MAX_VALUE);
        TextField tfRef   = new TextField(); tfRef.setPromptText("Référence document (ex: BR-2024-0012)");
        TextField tfDesc  = new TextField(); tfDesc.setPromptText("Description...");
        TextField tfDebit = new TextField(); tfDebit.setPromptText("Montant Débit (F)");
        TextField tfCred  = new TextField(); tfCred.setPromptText("Montant Crédit (F)");
        CheckBox  cbVal   = new CheckBox("Valider immédiatement");

        List.of(cbType, tfRef, tfDesc, tfDebit, tfCred).forEach(this::styleField);

        Button btnSave = new Button("Enregistrer l'écriture");
        btnSave.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white;"
            + " -fx-background-radius:10; -fx-padding:12 24; -fx-cursor:hand; -fx-font-weight:bold;");
        btnSave.setMaxWidth(Double.MAX_VALUE);

        btnSave.setOnAction(e -> {
            if (cbType.getValue() == null || tfDesc.getText().isBlank()) {
                afficherAlerte("Type et description obligatoires."); return;
            }
            String sql = """
                INSERT INTO ecritures_comptables
                  (numero, type_ecriture, reference_doc, description,
                   montant_debit, montant_credit, comptable_id, valide)
                VALUES (?,?,?,?,?,?,?,?)
                """;
            try (Connection c = DatabaseConfig.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, "ECR-" + System.currentTimeMillis());
                ps.setString(2, cbType.getValue());
                ps.setString(3, tfRef.getText().trim());
                ps.setString(4, tfDesc.getText());
                ps.setBigDecimal(5, tfDebit.getText().isBlank() ? BigDecimal.ZERO : new BigDecimal(tfDebit.getText()));
                ps.setBigDecimal(6, tfCred.getText().isBlank()  ? BigDecimal.ZERO : new BigDecimal(tfCred.getText()));
                ps.setInt(7, sm.getUtilisateurConnecte().getId());
                ps.setBoolean(8, cbVal.isSelected());
                ps.executeUpdate();
                s.close(); chargerEcritures();
            } catch (Exception ex) { afficherAlerte("Erreur: " + ex.getMessage()); }
        });

        root.getChildren().addAll(titre,
            formLabel("Type d'écriture *"), cbType,
            formLabel("Référence document"), tfRef,
            formLabel("Description *"), tfDesc,
            formLabel("Montant Débit (F)"), tfDebit,
            formLabel("Montant Crédit (F)"), tfCred,
            cbVal, btnSave);
        s.setScene(new Scene(root, 460, 480));
        s.show();
    }

    // ─────────────────────────────────────────────────────────
    //  DIALOG — FOURNISSEUR
    // ─────────────────────────────────────────────────────────
    private void ouvrirDialogFournisseur() {
        Stage s = new Stage(); s.initModality(Modality.APPLICATION_MODAL);
        s.setTitle("Nouveau Fournisseur");
        VBox root = new VBox(10); root.setPadding(new Insets(24));
        root.setStyle("-fx-background-color:#F5EEE4;");
        Label titre = new Label("🏢 Nouveau Fournisseur");
        titre.setStyle("-fx-font-size:18px; -fx-font-weight:bold; -fx-text-fill:#3D2010;");

        TextField tfCode  = new TextField(); tfCode.setPromptText("Code (ex: F006)");
        TextField tfNom   = new TextField(); tfNom.setPromptText("Nom du fournisseur *");
        TextField tfTel   = new TextField(); tfTel.setPromptText("Téléphone");
        TextField tfMail  = new TextField(); tfMail.setPromptText("Email");
        TextField tfNinea = new TextField(); tfNinea.setPromptText("NINEA");
        TextField tfRC    = new TextField(); tfRC.setPromptText("Registre Commercial");
        TextField tfAdr   = new TextField(); tfAdr.setPromptText("Adresse complète");

        List.of(tfCode, tfNom, tfTel, tfMail, tfNinea, tfRC, tfAdr).forEach(this::styleField);

        Button btnSave = new Button("Enregistrer le fournisseur");
        btnSave.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white;"
            + " -fx-background-radius:10; -fx-padding:12 24; -fx-cursor:hand; -fx-font-weight:bold;");
        btnSave.setMaxWidth(Double.MAX_VALUE);

        btnSave.setOnAction(e -> {
            if (tfCode.getText().isBlank() || tfNom.getText().isBlank()) {
                afficherAlerte("Code et nom sont obligatoires."); return;
            }
            String sql = "INSERT INTO fournisseurs (code,nom,adresse,telephone,email,ninea,rc) VALUES (?,?,?,?,?,?,?)";
            try (Connection c = DatabaseConfig.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, tfCode.getText()); ps.setString(2, tfNom.getText());
                ps.setString(3, tfAdr.getText());  ps.setString(4, tfTel.getText());
                ps.setString(5, tfMail.getText());  ps.setString(6, tfNinea.getText());
                ps.setString(7, tfRC.getText());
                ps.executeUpdate();
                s.close(); chargerFournisseurs();
            } catch (Exception ex) { afficherAlerte("Erreur: " + ex.getMessage()); }
        });

        root.getChildren().addAll(titre,
            formLabel("Code *"), tfCode, formLabel("Nom *"), tfNom,
            formLabel("Téléphone"), tfTel, formLabel("Email"), tfMail,
            formLabel("NINEA"), tfNinea, formLabel("RC"), tfRC,
            formLabel("Adresse"), tfAdr, btnSave);
        s.setScene(new Scene(root, 420, 560)); s.show();
    }

    // ─────────────────────────────────────────────────────────
    //  VISUALISATION
    // ─────────────────────────────────────────────────────────
    private void voirBC(BonCommande bc) {
        bcDAO.findById(bc.getId()).ifPresent(full -> {
            Stage s = new Stage(); s.initModality(Modality.APPLICATION_MODAL);
            s.setTitle("BC — " + full.getNumero());
            TextArea ta = new TextArea(formatBC(full));
            ta.setEditable(false);
            ta.setFont(javafx.scene.text.Font.font("Courier New",12));
            ta.setStyle("-fx-background-color:#FAFAFA;");
            Button close = btn("Fermer","#C8522A");
            close.setOnAction(e -> s.close());
            close.setMaxWidth(Double.MAX_VALUE);
            VBox r = new VBox(10, ta, close); r.setPadding(new Insets(14));
            s.setScene(new Scene(r, 580, 620)); s.show();
        });
    }

    private void voirBR(int brId) {
        brDAO.findById(brId).ifPresent(br -> {
            Stage s = new Stage(); s.initModality(Modality.APPLICATION_MODAL);
            s.setTitle("BR — " + br.getNumero());
            StringBuilder sb = new StringBuilder();
            sb.append("═".repeat(52)).append("\n");
            sb.append("       BON DE RÉCEPTION — LA MÉDINOISE\n");
            sb.append("═".repeat(52)).append("\n");
            sb.append(String.format("N°        : %s%n", br.getNumero()));
            sb.append(String.format("Date      : %s%n", br.getDateReception() != null ?
                br.getDateReception().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : ""));
            sb.append(String.format("Fourn.    : %s%n", br.getFournisseurNom()));
            if (br.getBcNumero() != null)
                sb.append(String.format("BC lié    : %s%n", br.getBcNumero()));
            sb.append(String.format("Statut    : %s%n", br.getStatut().getLibelle()));
            sb.append(String.format("BL Fourn. : %s%n", nvl(br.getNumeroBLFournisseur())));
            sb.append("─".repeat(52)).append("\n");
            sb.append(String.format("%-28s %8s %8s %12s%n","ARTICLE","REÇU","CONF.","MONTANT TTC"));
            sb.append("─".repeat(52)).append("\n");
            for (LigneBonReception l : br.getLignes()) {
                sb.append(String.format("%-28s %8s %8s %12s%n",
                    tronq(l.getProduitNom(), 28),
                    l.getQuantiteRecue(),
                    l.getQuantiteConforme(),
                    FormatUtil.fcfa(l.getMontantTtc())));
            }
            sb.append("─".repeat(52)).append("\n");
            sb.append(String.format("%-40s %12s%n","TOTAL TTC",FormatUtil.fcfa(br.getMontantTotal())));
            sb.append("═".repeat(52)).append("\n");
            TextArea ta = new TextArea(sb.toString());
            ta.setEditable(false);
            ta.setFont(javafx.scene.text.Font.font("Courier New",12));
            Button close = btn("Fermer","#C8522A");
            close.setOnAction(e -> s.close()); close.setMaxWidth(Double.MAX_VALUE);
            VBox r = new VBox(10, ta, close); r.setPadding(new Insets(14));
            s.setScene(new Scene(r, 580, 500)); s.show();
        });
    }

    private void validerEcriture(int id) {
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement(
                 "UPDATE ecritures_comptables SET valide=TRUE WHERE id=?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
            chargerEcritures();
        } catch (SQLException e) { log.error("validerEcriture: {}", e.getMessage(), e); }
    }

    private String formatBC(BonCommande bc) {
        StringBuilder sb = new StringBuilder();
        sb.append("═".repeat(52)).append("\n");
        sb.append("       BON DE COMMANDE — LA MÉDINOISE\n");
        sb.append("═".repeat(52)).append("\n");
        sb.append(String.format("Numéro    : %s%n", bc.getNumero()));
        sb.append(String.format("Date      : %s%n", bc.getDateCommande() != null ?
            bc.getDateCommande().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : ""));
        sb.append(String.format("Statut    : %s%n", bc.getStatut().getLibelle()));
        sb.append(String.format("Fourn.    : %s%n", bc.getFournisseurNom()));
        sb.append(String.format("Ordonnat. : %s%n", bc.getOrdinateurNom()));
        if (bc.getDateLivraisonPrevue() != null)
            sb.append(String.format("Livraison : %s%n",
                bc.getDateLivraisonPrevue().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
        sb.append("─".repeat(52)).append("\n");
        sb.append(String.format("%-30s %8s %14s%n","ARTICLE","QTÉ","MONTANT HT"));
        sb.append("─".repeat(52)).append("\n");
        for (LigneCommande l : bc.getLignes())
            sb.append(String.format("%-30s %8s %14s%n",
                tronq(l.getDesignation(),30),
                l.getQuantite().toPlainString()+" "+l.getUnite(),
                FormatUtil.fcfa(l.getMontantHt())));
        sb.append("─".repeat(52)).append("\n");
        sb.append(String.format("%-38s %14s%n","TOTAL HT",  FormatUtil.fcfa(bc.getMontantHt())));
        sb.append(String.format("%-38s %14s%n","TVA (18%)", FormatUtil.fcfa(bc.getMontantTva())));
        sb.append(String.format("%-38s %14s%n","TOTAL TTC", FormatUtil.fcfa(bc.getMontantTtc())));
        sb.append("═".repeat(52)).append("\n");
        if (bc.getObservations() != null) sb.append("Obs: ").append(bc.getObservations()).append("\n");
        return sb.toString();
    }

    // ─────────────────────────────────────────────────────────
    //  DÉCONNEXION
    // ─────────────────────────────────────────────────────────
    @FXML private void onDeconnexion() {
        sm.deconnecter();
        try {
            FXMLLoader l = new FXMLLoader(
                getClass().getResource("/sn/medinoise/caisse/fxml/login.fxml"));
            Stage stage = (Stage) lblHeure.getScene().getWindow();
            stage.setScene(new Scene(l.load()));
            stage.setMaximized(false);
            stage.centerOnScreen();
        } catch (Exception e) { log.error("Déconnexion: {}", e.getMessage(), e); }
    }

    // ─────────────────────────────────────────────────────────
    //  UTILITAIRES UI
    // ─────────────────────────────────────────────────────────
    private VBox section(String titre) {
        VBox box = new VBox(10);
        box.setStyle("-fx-background-color:white; -fx-background-radius:12;"
            + " -fx-border-color:#EDE0D0; -fx-border-radius:12; -fx-border-width:1.5;"
            + " -fx-padding:16; -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.06),6,0,0,1);");
        Label lbl = new Label(titre);
        lbl.setStyle("-fx-font-size:14px; -fx-font-weight:bold; -fx-text-fill:#3D2010;"
            + " -fx-border-color:transparent transparent #EDE0D0 transparent;"
            + " -fx-border-width:0 0 1.5 0; -fx-padding:0 0 8 0;");
        lbl.setMaxWidth(Double.MAX_VALUE);
        box.getChildren().add(lbl);
        return box;
    }

    private Label formLabel(String txt) {
        Label l = new Label(txt);
        l.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:#5C3319;");
        return l;
    }

    private void styleField(javafx.scene.Node n) {
        n.setStyle(n.getStyle()
            + "; -fx-background-color:white; -fx-background-radius:8;"
            + " -fx-border-color:#D4B896; -fx-border-radius:8; -fx-border-width:1.5;"
            + " -fx-padding:8 12; -fx-font-size:13px; -fx-pref-height:40px;");
    }

    private <T> TableColumn<T,String> col(String txt, int w,
            java.util.function.Function<T,javafx.beans.value.ObservableValue<String>> vf) {
        TableColumn<T,String> c = new TableColumn<>(txt);
        c.setPrefWidth(w); c.setCellValueFactory(cell -> vf.apply(cell.getValue()));
        return c;
    }

    private javafx.beans.property.SimpleStringProperty prop(String s) {
        return new javafx.beans.property.SimpleStringProperty(s != null ? s : "");
    }

    private <T> TableCell<T,String> statutCell(
            java.util.function.Function<T,String> libFn,
            java.util.function.Function<T,String> colorFn) {
        return new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty); setText(null);
                if (empty || v == null || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null); return;
                }
                @SuppressWarnings("unchecked") T item = (T) getTableRow().getItem();
                String col = colorFn.apply(item);
                Label lbl = new Label(libFn.apply(item));
                lbl.setStyle("-fx-background-radius:12; -fx-padding:3 10; -fx-font-size:11px;"
                    + " -fx-font-weight:bold; -fx-background-color:" + hexToLight(col)
                    + "; -fx-text-fill:" + col + ";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        };
    }

    private String hexToLight(String hex) {
        try { Color c = Color.web(hex);
            return String.format("rgba(%d,%d,%d,0.15)",(int)(c.getRed()*255),
                (int)(c.getGreen()*255),(int)(c.getBlue()*255));
        } catch (Exception e) { return "rgba(200,82,42,0.15)"; }
    }

    private Button btn(String txt, String col) {
        Button b = new Button(txt);
        b.setStyle("-fx-background-color:" + col + "; -fx-text-fill:white;"
            + " -fx-background-radius:6; -fx-padding:5 12; -fx-cursor:hand;"
            + " -fx-font-size:11px; -fx-font-weight:bold;");
        return b;
    }

    private boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION);
        a.setContentText(msg);
        return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void afficherAlerte(String msg) {
        Alert a = new Alert(Alert.AlertType.WARNING);
        a.setHeaderText(null); a.setContentText(msg); a.showAndWait();
    }

    private String nvl(String s)  { return s != null && !s.isBlank() ? s : "—"; }
    private String nvl2(String s) { return s != null ? s : ""; }
    private String tronq(String s, int n) {
        return s != null && s.length() > n ? s.substring(0, n-1) + "…" : nvl2(s);
    }
}
