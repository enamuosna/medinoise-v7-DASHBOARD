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
import sn.medinoise.caisse.dao.InventaireDAO;
import sn.medinoise.caisse.dao.ProduitDAO;
import sn.medinoise.caisse.dao.StockDAO;
import sn.medinoise.caisse.model.*;
import sn.medinoise.caisse.session.SessionManager;
import sn.medinoise.caisse.util.FormatUtil;

import java.math.BigDecimal;
import java.net.URL;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Magasinier Fichiste — La Médinoise
 * ─────────────────────────────────────────────────────────────────────
 * • Tableau de bord stock : alertes, valorisation, top mouvements
 * • Fiches de stock individuelles avec graphique de consommation
 * • Mouvements : filtres avancés (date, type, famille, produit)
 * • Entrée / Sortie manuelle avec contrôle de cohérence
 * • Inventaire physique complet :
 *   – Création (pré-rempli avec stock théorique)
 *   – Saisie des quantités physiques (cellule éditable)
 *   – Validation + ajustements automatiques
 *   – Historique des inventaires passés
 */
public class MagasinController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(MagasinController.class);

    // ── Topbar
    @FXML private Label lblHeure, lblUser, lblRole;

    // ── Badges KPI sidebar
    @FXML private Label lblNbAlertes, lblNbRuptures, lblValeurStock, lblNbRef;

    // ── Boutons menu
    @FXML private Button btnMenuStock, btnMenuMouvements,
                         btnMenuEntree, btnMenuSortie, btnMenuInventaire;

    // ── Panels
    @FXML private VBox panelStock, panelMouvements, panelEntree, panelSortie, panelInventaire;

    // ── PANEL STOCK ──────────────────────────────────────────
    @FXML private TableView<Map<String,Object>> tvStock;
    @FXML private TableColumn<Map<String,Object>,String>
            colSRef, colSNom, colSFamille, colSQte, colSAlerte, colSCout, colSValeur, colSEtat;
    @FXML private TableColumn<Map<String,Object>,Void> colSFiche;
    @FXML private TextField  tfRechercheStock;
    @FXML private ComboBox<String> cbFiltreEtat, cbFiltreFamilleStock;

    // ── PANEL MOUVEMENTS ──────────────────────────────────────
    @FXML private TableView<MouvementStock> tvMouvements;
    @FXML private TableColumn<MouvementStock,String>
            colMDate, colMRef, colMProd, colMType, colMQte, colMAvant, colMApres, colMDoc, colMAgent;
    @FXML private ComboBox<String>   cbFiltreMouv, cbFiltreFamilleMouv;
    @FXML private ComboBox<Produit>  cbFiltreProduitMouv;
    @FXML private DatePicker         dpMouvDebut, dpMouvFin;
    @FXML private Label              lblNbMouvements, lblTotalEntrees, lblTotalSorties;

    // ── PANEL ENTRÉE ──────────────────────────────────────────
    @FXML private ComboBox<Produit>                  cbProduitEntree;
    @FXML private ComboBox<MouvementStock.TypeMouvement> cbTypeEntree;
    @FXML private TextField tfQteEntree, tfCoutEntree, tfRefEntree, tfObsEntree;
    @FXML private Label     lblStockActuelEntree, lblStatutEntree;

    // ── PANEL SORTIE ──────────────────────────────────────────
    @FXML private ComboBox<Produit>                  cbProduitSortie;
    @FXML private ComboBox<MouvementStock.TypeMouvement> cbTypeSortie;
    @FXML private TextField tfQteSortie, tfRefSortie, tfObsSortie;
    @FXML private Label     lblStockActuel, lblStockApres, lblStatutSortie;

    // ── PANEL INVENTAIRE ──────────────────────────────────────
    @FXML private VBox vbInventaireActif;         // inventaire en cours
    @FXML private VBox vbInventaireHistorique;    // historique
    @FXML private Label lblInvRef, lblInvDate, lblInvStatut;
    @FXML private Label lblInvNbLignes, lblInvNbEcarts, lblInvValeurEcart;
    @FXML private TableView<LigneInventaire> tvInventaire;
    @FXML private TableColumn<LigneInventaire,String> colIRef, colINom, colIFamille;
    @FXML private TableColumn<LigneInventaire,String> colITheor, colIPhys, colIEcart, colIValEcart, colIEtat;
    @FXML private TableColumn<LigneInventaire,Void>   colISaisie;
    @FXML private TextField tfSearchInv;
    @FXML private ComboBox<String> cbFiltreInv;
    @FXML private TableView<Inventaire> tvHistoInv;
    @FXML private TableColumn<Inventaire,String>
            colHInvRef, colHInvDate, colHInvResp, colHInvNbAj, colHInvStatut;
    @FXML private TableColumn<Inventaire,Void> colHInvAction;

    // ── DAO
    private final StockDAO      stockDAO     = new StockDAO();
    private final ProduitDAO    produitDAO   = new ProduitDAO();
    private final InventaireDAO inventaireDAO= new InventaireDAO();
    private final SessionManager sm          = SessionManager.getInstance();

    // ── État interne
    private List<Map<String,Object>> toutLeStock = new ArrayList<>();
    private List<Produit>            tousLesProduits = new ArrayList<>();
    private Inventaire               inventaireCourant = null;
    private List<LigneInventaire>    lignesInventaireAffichees = new ArrayList<>();

    // ═══════════════════════════════════════════════════════════
    //  INITIALISATION
    // ═══════════════════════════════════════════════════════════
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurerTopbar();
        configurerHorloge();
        tousLesProduits = produitDAO.findActifs();
        configurerComboboxes();
        configurerColonnesStock();
        configurerColonnesMouvements();
        configurerColonnesInventaire();
        chargerStockAsync();
        afficherPanel(panelStock, btnMenuStock);
    }

    private void configurerTopbar() {
        if (sm.getUtilisateurConnecte() != null) {
            lblUser.setText(sm.getUtilisateurConnecte().getNomComplet());
            lblRole.setText(sm.getUtilisateurConnecte().getRole().getLibelle());
        }
    }

    private void configurerHorloge() {
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(1), e ->
            lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))));
        t.setCycleCount(Animation.INDEFINITE); t.play();
        lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
    }

    private void configurerComboboxes() {
        // Stock
        cbFiltreEtat.setItems(FXCollections.observableArrayList("Tous","OK","ALERTE","RUPTURE"));
        cbFiltreFamilleStock.setItems(FXCollections.observableArrayList(
            "Toutes","PAIN","PATISS","VIENNO","BOISSON","TRAITEU","DIVERS"));

        // Mouvements
        cbFiltreMouv.setItems(FXCollections.observableArrayList(
            "Tous","ENTREES","SORTIES","AJUSTEMENTS","INVENTAIRE"));
        cbFiltreFamilleMouv.setItems(FXCollections.observableArrayList(
            "Toutes","PAIN","PATISS","VIENNO","BOISSON","TRAITEU","DIVERS"));
        cbFiltreProduitMouv.setItems(FXCollections.observableArrayList(tousLesProduits));
        cbFiltreProduitMouv.setPromptText("Tous les articles");

        // Entrée
        cbProduitEntree.setItems(FXCollections.observableArrayList(tousLesProduits));
        cbTypeEntree.setItems(FXCollections.observableArrayList(
            MouvementStock.TypeMouvement.ENTREE_ACHAT,
            MouvementStock.TypeMouvement.ENTREE_RETOUR,
            MouvementStock.TypeMouvement.AJUSTEMENT_POSITIF));
        cbTypeEntree.setValue(MouvementStock.TypeMouvement.ENTREE_ACHAT);
        cbProduitEntree.setOnAction(e -> mettreAJourStockActuelEntree());

        // Sortie
        cbProduitSortie.setItems(FXCollections.observableArrayList(tousLesProduits));
        cbTypeSortie.setItems(FXCollections.observableArrayList(
            MouvementStock.TypeMouvement.SORTIE_TRANSFERT,
            MouvementStock.TypeMouvement.AJUSTEMENT_NEGATIF));
        cbTypeSortie.setValue(MouvementStock.TypeMouvement.SORTIE_TRANSFERT);
        cbProduitSortie.setOnAction(e -> mettreAJourStockActuelSortie());

        // Inventaire filtre
        cbFiltreInv.setItems(FXCollections.observableArrayList(
            "Tous","Non comptés","Avec écart","Sans écart"));

        // Dates par défaut mouvements (30 derniers jours)
        dpMouvFin.setValue(LocalDate.now());
        dpMouvDebut.setValue(LocalDate.now().minusDays(30));
    }

    // ═══════════════════════════════════════════════════════════
    //  CONFIGURATION COLONNES
    // ═══════════════════════════════════════════════════════════
    private void configurerColonnesStock() {
        colSRef.setCellValueFactory(c    -> prop(str(c.getValue().get("reference"))));
        colSNom.setCellValueFactory(c    -> prop(str(c.getValue().get("designation"))));
        colSFamille.setCellValueFactory(c-> prop(str(c.getValue().get("famille"))));
        colSQte.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                BigDecimal q = bd(getTableRow().getItem().get("stock_actuel"));
                setText(q.toPlainString());
                setStyle(q.compareTo(BigDecimal.ZERO) == 0
                    ? "-fx-text-fill:#C62828; -fx-font-weight:bold;"
                    : "-fx-font-weight:bold; -fx-text-fill:#3D2010;");
            }
        });
        colSQte.setCellValueFactory(c    -> prop(str(c.getValue().get("stock_actuel"))));
        colSAlerte.setCellValueFactory(c -> prop(str(c.getValue().get("stock_alerte"))));
        colSCout.setCellValueFactory(c   -> {
            Object v = c.getValue().get("cout_moyen");
            return prop(v != null ? FormatUtil.fcfa(bd(v)) : "—");
        });
        colSValeur.setCellValueFactory(c -> {
            Object v = c.getValue().get("valeur_stock");
            return prop(v != null ? FormatUtil.fcfa(bd(v)) : "—");
        });
        colSEtat.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setGraphic(null); return; }
                String etat  = str(getTableRow().getItem().get("etat_stock"));
                String color = switch(etat) { case "OK" -> "#2E7D32"; case "ALERTE" -> "#E65100"; default -> "#C62828"; };
                Label lbl = new Label(etat);
                lbl.setStyle("-fx-background-radius:12; -fx-padding:3 10;"
                    + " -fx-font-size:11px; -fx-font-weight:bold;"
                    + " -fx-background-color:" + hexLight(color) + "; -fx-text-fill:" + color + ";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        });
        colSEtat.setCellValueFactory(c -> prop(str(c.getValue().get("etat_stock"))));

        // Bouton "Fiche"
        colSFiche.setCellFactory(col -> new TableCell<>() {
            private final Button b = new Button("📋 Fiche");
            { styleBtn(b, "#1565C0");
              b.setOnAction(e -> { if (!isEmpty()) ouvrirFicheStock(getTableView().getItems().get(getIndex())); }); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });
    }

    private void configurerColonnesMouvements() {
        colMDate.setCellValueFactory(c -> prop(c.getValue().getDateMouvement() != null ?
            c.getValue().getDateMouvement().format(DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")) : ""));
        colMRef.setCellValueFactory(c  -> prop(nvl(c.getValue().getProduitRef())));
        colMProd.setCellValueFactory(c -> prop(nvl(c.getValue().getProduitNom())));
        colMType.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setGraphic(null); return; }
                MouvementStock m = getTableRow().getItem();
                if (m == null) { setGraphic(null); return; }
                String col2 = m.getTypeMouvement().getCouleur();
                Label lbl = new Label(m.getTypeMouvement().getSigne() + " " + m.getTypeMouvement().getLibelle());
                lbl.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:" + col2 + ";");
                setGraphic(lbl);
            }
        });
        colMType.setCellValueFactory(c -> prop(c.getValue().getTypeMouvement().getLibelle()));
        colMQte.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                MouvementStock m = getTableRow().getItem();
                if (m == null) { setText(null); return; }
                String s = m.getTypeMouvement().getSigne() + " " + m.getQuantite().toPlainString();
                setText(s);
                setStyle("-fx-font-weight:bold; -fx-text-fill:" + m.getTypeMouvement().getCouleur() + ";");
            }
        });
        colMQte.setCellValueFactory(c -> prop(c.getValue().getQuantite().toPlainString()));
        colMAvant.setCellValueFactory(c -> prop(c.getValue().getQuantiteAvant() != null ?
            c.getValue().getQuantiteAvant().toPlainString() : ""));
        colMApres.setCellValueFactory(c -> prop(c.getValue().getQuantiteApres() != null ?
            c.getValue().getQuantiteApres().toPlainString() : ""));
        colMDoc.setCellValueFactory(c  -> prop(nvl2(c.getValue().getReferenceDoc())));
        colMAgent.setCellValueFactory(c-> prop(nvl2(c.getValue().getUtilisateurNom())));
    }

    private void configurerColonnesInventaire() {
        colIRef.setCellValueFactory(c    -> prop(nvl2(c.getValue().getProduitRef())));
        colINom.setCellValueFactory(c    -> prop(nvl2(c.getValue().getProduitNom())));
        colIFamille.setCellValueFactory(c-> prop(nvl2(c.getValue().getFamilleNom())));

        colITheor.setCellValueFactory(c  -> prop(c.getValue().getQuantiteTheorique().toPlainString()));
        colITheor.setStyle("-fx-alignment:CENTER-RIGHT;");

        // Colonne physique — éditable en double-clic
        colIPhys.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setGraphic(null); return; }
                LigneInventaire l = getTableRow().getItem();
                Label lbl;
                if (l.isComptee()) {
                    lbl = new Label(l.getQuantitePhysique().toPlainString());
                    lbl.setStyle("-fx-font-weight:bold; -fx-text-fill:#1565C0;");
                } else {
                    lbl = new Label("—  dbl-clic");
                    lbl.setStyle("-fx-text-fill:#C8B09A; -fx-font-style:italic;");
                }
                setGraphic(lbl);
                setOnMouseClicked(e -> {
                    if (e.getClickCount() == 2 && inventaireCourant != null
                            && inventaireCourant.getStatut() == Inventaire.Statut.EN_COURS)
                        saisirQuantitePhysique(l);
                });
            }
        });
        colIPhys.setCellValueFactory(c -> prop(
            c.getValue().isComptee() ? c.getValue().getQuantitePhysique().toPlainString() : ""));

        // Écart coloré
        colIEcart.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                LigneInventaire l = getTableRow().getItem();
                if (!l.isComptee()) { setText("—"); setStyle("-fx-text-fill:#C8B09A;"); return; }
                BigDecimal ecart = l.getEcart();
                setText(ecart.toPlainString());
                if (ecart.compareTo(BigDecimal.ZERO) < 0)
                    setStyle("-fx-text-fill:#C62828; -fx-font-weight:bold;");
                else if (ecart.compareTo(BigDecimal.ZERO) > 0)
                    setStyle("-fx-text-fill:#2E7D32; -fx-font-weight:bold;");
                else setStyle("-fx-text-fill:#7A6255;");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colIEcart.setCellValueFactory(c -> prop(""));

        colIValEcart.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                LigneInventaire l = getTableRow().getItem();
                if (!l.isComptee()) { setText("—"); setStyle(""); return; }
                BigDecimal val = l.getValeurEcart();
                setText(FormatUtil.fcfa(val));
                setStyle(val.compareTo(BigDecimal.ZERO) < 0
                    ? "-fx-text-fill:#C62828; -fx-font-weight:bold;"
                    : val.compareTo(BigDecimal.ZERO) > 0
                        ? "-fx-text-fill:#2E7D32; -fx-font-weight:bold;"
                        : "-fx-text-fill:#7A6255;");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colIValEcart.setCellValueFactory(c -> prop(""));

        // État saisie
        colIEtat.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setGraphic(null); return; }
                LigneInventaire l = getTableRow().getItem();
                String txt, col2;
                if (!l.isComptee())      { txt = "À compter"; col2 = "#7A6255"; }
                else if (l.isEnEcart()){ txt = "Écart";      col2 = "#E65100"; }
                else                    { txt = "OK";         col2 = "#2E7D32"; }
                Label lbl = new Label(txt);
                lbl.setStyle("-fx-background-radius:10; -fx-padding:2 8;"
                    + " -fx-font-size:10px; -fx-font-weight:bold;"
                    + " -fx-background-color:" + hexLight(col2) + "; -fx-text-fill:" + col2 + ";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        });
        colIEtat.setCellValueFactory(c -> prop(""));

        // Bouton saisie rapide
        colISaisie.setCellFactory(col -> new TableCell<>() {
            private final Button b = new Button("✏");
            { styleBtn(b, "#C8522A");
              b.setOnAction(e -> {
                  if (!isEmpty() && inventaireCourant != null
                          && inventaireCourant.getStatut() == Inventaire.Statut.EN_COURS)
                      saisirQuantitePhysique(getTableView().getItems().get(getIndex()));
              }); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });

        // Historique inventaires
        colHInvRef.setCellValueFactory(c    -> prop(c.getValue().getReference()));
        colHInvDate.setCellValueFactory(c   -> prop(c.getValue().getDateDebut() != null ?
            c.getValue().getDateDebut().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : ""));
        colHInvResp.setCellValueFactory(c   -> prop(nvl2(c.getValue().getResponsableNom())));
        colHInvNbAj.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                Inventaire inv = getTableRow().getItem();
                long ecarts = inv.getLignes().stream().filter(LigneInventaire::isEnEcart).count();
                setText(String.valueOf(ecarts));
            }
        });
        colHInvNbAj.setCellValueFactory(c -> prop(""));
        colHInvStatut.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setGraphic(null); return; }
                Inventaire inv = getTableRow().getItem();
                String col2 = inv.getStatut().getCouleur();
                Label lbl = new Label(inv.getStatut().getLibelle());
                lbl.setStyle("-fx-background-radius:12; -fx-padding:3 10;"
                    + " -fx-font-size:11px; -fx-font-weight:bold;"
                    + " -fx-background-color:" + hexLight(col2) + "; -fx-text-fill:" + col2 + ";");
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        });
        colHInvStatut.setCellValueFactory(c -> prop(""));
        colHInvAction.setCellFactory(col -> new TableCell<>() {
            private final Button bVoir   = new Button("👁 Voir");
            private final Button bPrint  = new Button("🖨");
            private final HBox   hb      = new HBox(4, bVoir, bPrint);
            { hb.setAlignment(Pos.CENTER);
              styleBtn(bVoir, "#1565C0"); styleBtn(bPrint, "#5C3319");
              bVoir.setOnAction(e -> { if (!isEmpty()) ouvrirDetailInventaire(getTableView().getItems().get(getIndex())); });
              bPrint.setOnAction(e -> { if (!isEmpty()) imprimerInventaire(getTableView().getItems().get(getIndex())); });
            }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : hb);
            }
        });
    }

    // ═══════════════════════════════════════════════════════════
    //  CHARGEMENT DONNÉES
    // ═══════════════════════════════════════════════════════════
    private void chargerStockAsync() {
        Task<List<Map<String,Object>>> task = new Task<>() {
            @Override protected List<Map<String,Object>> call() { return stockDAO.getStockComplet(); }
        };
        task.setOnSucceeded(e -> {
            toutLeStock = task.getValue();
            appliquerFiltresStock();
            mettreAJourKpi();
        });
        task.setOnFailed(e -> log.error("Chargement stock", task.getException()));
        new Thread(task, "LoadStock").start();
    }

    private void mettreAJourKpi() {
        Map<String,Object> val = stockDAO.getValorisation();
        long alertes  = toutLeStock.stream().filter(r -> "ALERTE".equals(r.get("etat_stock"))).count();
        long ruptures = toutLeStock.stream().filter(r -> "RUPTURE".equals(r.get("etat_stock"))).count();
        BigDecimal valeur = bd(val.getOrDefault("valeur_totale", BigDecimal.ZERO));
        int nbRef = ((Number) val.getOrDefault("nb_references", 0)).intValue();

        Platform.runLater(() -> {
            lblNbAlertes.setText(String.valueOf(alertes));
            lblNbRuptures.setText(String.valueOf(ruptures));
            lblValeurStock.setText(FormatUtil.fcfa(valeur));
            if (lblNbRef != null) lblNbRef.setText(nbRef + " réf.");
        });
    }

    private void appliquerFiltresStock() {
        String terme  = tfRechercheStock != null ? tfRechercheStock.getText().trim().toLowerCase() : "";
        String etat   = cbFiltreEtat != null ? cbFiltreEtat.getValue() : null;
        String famille= cbFiltreFamilleStock != null ? cbFiltreFamilleStock.getValue() : null;

        List<Map<String,Object>> filtres = toutLeStock.stream()
            .filter(r -> terme.isEmpty()
                || str(r.get("designation")).toLowerCase().contains(terme)
                || str(r.get("reference")).toLowerCase().contains(terme))
            .filter(r -> etat == null || "Tous".equals(etat) || etat.equals(str(r.get("etat_stock"))))
            .filter(r -> famille == null || "Toutes".equals(famille) || famille.equals(str(r.get("famille"))))
            .toList();
        tvStock.setItems(FXCollections.observableArrayList(filtres));
    }

    // ── Mouvements avec filtres avancés
    private void chargerMouvements() {
        String typeFiltre  = cbFiltreMouv.getValue();
        String famFiltre   = cbFiltreFamilleMouv.getValue();
        Produit prodFilter = cbFiltreProduitMouv.getValue();
        LocalDate deb      = dpMouvDebut.getValue();
        LocalDate fin      = dpMouvFin.getValue();

        Task<List<MouvementStock>> task = new Task<>() {
            @Override protected List<MouvementStock> call() {
                return stockDAO.findMouvementsFiltres(
                    prodFilter != null ? prodFilter.getId() : null,
                    (famFiltre != null && !"Toutes".equals(famFiltre)) ? famFiltre : null,
                    deb, fin,
                    (typeFiltre != null && !"Tous".equals(typeFiltre)) ? typeFiltre : null,
                    500);
            }
        };
        task.setOnSucceeded(e -> {
            List<MouvementStock> list = task.getValue();
            tvMouvements.setItems(FXCollections.observableArrayList(list));
            if (lblNbMouvements != null) lblNbMouvements.setText(list.size() + " mouvement(s)");

            BigDecimal totE = list.stream()
                .filter(m -> m.getTypeMouvement().isEntree())
                .map(MouvementStock::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totS = list.stream()
                .filter(m -> !m.getTypeMouvement().isEntree())
                .map(MouvementStock::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (lblTotalEntrees != null) lblTotalEntrees.setText("Entrées : +" + totE.toPlainString());
            if (lblTotalSorties != null) lblTotalSorties.setText("Sorties : −" + totS.toPlainString());
        });
        new Thread(task, "LoadMouvements").start();
    }

    // ═══════════════════════════════════════════════════════════
    //  ACTIONS FXML — NAVIGATION
    // ═══════════════════════════════════════════════════════════
    @FXML private void onMenuStock()       { chargerStockAsync();     afficherPanel(panelStock,      btnMenuStock); }
    @FXML private void onMenuMouvements()  { chargerMouvements();     afficherPanel(panelMouvements, btnMenuMouvements); }
    @FXML private void onMenuEntree()      {                           afficherPanel(panelEntree,     btnMenuEntree); }
    @FXML private void onMenuSortie()      {                           afficherPanel(panelSortie,     btnMenuSortie); }
    @FXML private void onMenuInventaire()  { chargerInventaire();      afficherPanel(panelInventaire, btnMenuInventaire); }

    @FXML private void onRechercheStock()    { appliquerFiltresStock(); }
    @FXML private void onFiltreEtat()        { appliquerFiltresStock(); }
    @FXML private void onFiltreFamilleStock(){ appliquerFiltresStock(); }
    @FXML private void onFiltrerMouvements() { chargerMouvements(); }
    @FXML private void onResetFiltresMouv()  {
        cbFiltreMouv.setValue(null); cbFiltreFamilleMouv.setValue(null);
        cbFiltreProduitMouv.setValue(null);
        dpMouvDebut.setValue(LocalDate.now().minusDays(30));
        dpMouvFin.setValue(LocalDate.now());
        chargerMouvements();
    }

    // ═══════════════════════════════════════════════════════════
    //  ENTRÉE MANUELLE
    // ═══════════════════════════════════════════════════════════
    private void mettreAJourStockActuelEntree() {
        Produit p = cbProduitEntree.getValue();
        if (p != null && p.getStockDisponible() != null && lblStockActuelEntree != null)
            lblStockActuelEntree.setText("Stock actuel : " + p.getStockDisponible().toPlainString()
                + " " + p.getUniteVente());
        else if (lblStockActuelEntree != null)
            lblStockActuelEntree.setText("Stock actuel : —");
    }

    @FXML private void onValiderEntree() {
        Produit p = cbProduitEntree.getValue();
        String qteStr = tfQteEntree.getText().trim();
        if (p == null || qteStr.isBlank()) {
            statut(lblStatutEntree, "⚠ Sélectionnez un article et saisissez la quantité.", false); return;
        }
        try {
            BigDecimal qte = new BigDecimal(qteStr);
            if (qte.compareTo(BigDecimal.ZERO) <= 0) {
                statut(lblStatutEntree, "⚠ La quantité doit être positive.", false); return;
            }
            MouvementStock mv = new MouvementStock();
            mv.setProduitId(p.getId());
            mv.setEntrepotId(1);
            mv.setTypeMouvement(cbTypeEntree.getValue());
            mv.setQuantite(qte);
            mv.setCoutUnitaire(tfCoutEntree.getText().isBlank() ? null : new BigDecimal(tfCoutEntree.getText().trim()));
            mv.setReferenceDoc(tfRefEntree.getText().trim());
            mv.setObservations(tfObsEntree.getText().trim());
            mv.setLibelle("Entrée manuelle — " + p.getDesignation());
            mv.setUtilisateurId(sm.getUtilisateurConnecte().getId());

            if (stockDAO.enregistrerMouvement(mv)) {
                statut(lblStatutEntree, "✅ Entrée de " + qte.toPlainString() + " "
                    + p.getUniteVente() + " pour « " + p.getDesignation() + " » enregistrée.", true);
                cbProduitEntree.setValue(null); tfQteEntree.clear(); tfCoutEntree.clear();
                tfRefEntree.clear(); tfObsEntree.clear();
                chargerStockAsync();
            } else statut(lblStatutEntree, "❌ Erreur lors de l'enregistrement en base.", false);
        } catch (NumberFormatException ex) { statut(lblStatutEntree, "⚠ Quantité ou prix invalide.", false); }
    }

    // ═══════════════════════════════════════════════════════════
    //  SORTIE MANUELLE
    // ═══════════════════════════════════════════════════════════
    private void mettreAJourStockActuelSortie() {
        Produit p = cbProduitSortie.getValue();
        if (p == null) { if (lblStockActuel != null) lblStockActuel.setText("Stock actuel : —"); return; }
        BigDecimal dispo = p.getStockDisponible() != null ? p.getStockDisponible() : BigDecimal.ZERO;
        if (lblStockActuel != null)
            lblStockActuel.setText("Stock actuel : " + dispo.toPlainString() + " " + p.getUniteVente());
        mettreAJourStockApres();
    }

    private void mettreAJourStockApres() {
        if (lblStockApres == null) return;
        Produit p = cbProduitSortie.getValue();
        String qteStr = tfQteSortie != null ? tfQteSortie.getText().trim() : "";
        if (p == null || qteStr.isBlank()) { lblStockApres.setText("Stock après : —"); return; }
        try {
            BigDecimal dispo = p.getStockDisponible() != null ? p.getStockDisponible() : BigDecimal.ZERO;
            BigDecimal qte   = new BigDecimal(qteStr);
            BigDecimal apres = dispo.subtract(qte);
            lblStockApres.setText("Stock après : " + apres.toPlainString());
            lblStockApres.setStyle(apres.compareTo(BigDecimal.ZERO) < 0
                ? "-fx-font-size:13px; -fx-font-weight:bold; -fx-text-fill:#C62828;"
                : "-fx-font-size:13px; -fx-font-weight:bold; -fx-text-fill:#2E7D32;");
        } catch (NumberFormatException e) { lblStockApres.setText("Stock après : —"); }
    }

    @FXML private void onQteSortieChange() { mettreAJourStockApres(); }

    @FXML private void onValiderSortie() {
        Produit p = cbProduitSortie.getValue();
        String qteStr = tfQteSortie.getText().trim();
        if (p == null || qteStr.isBlank()) {
            statut(lblStatutSortie, "⚠ Sélectionnez un article et saisissez la quantité.", false); return;
        }
        try {
            BigDecimal qte   = new BigDecimal(qteStr);
            BigDecimal dispo = p.getStockDisponible() != null ? p.getStockDisponible() : BigDecimal.ZERO;
            if (qte.compareTo(BigDecimal.ZERO) <= 0) {
                statut(lblStatutSortie, "⚠ La quantité doit être positive.", false); return;
            }
            if (cbTypeSortie.getValue() == MouvementStock.TypeMouvement.SORTIE_TRANSFERT
                    && qte.compareTo(dispo) > 0) {
                statut(lblStatutSortie, "⚠ Stock insuffisant. Disponible : "
                    + dispo.toPlainString() + " " + p.getUniteVente(), false); return;
            }
            MouvementStock mv = new MouvementStock();
            mv.setProduitId(p.getId()); mv.setEntrepotId(1);
            mv.setTypeMouvement(cbTypeSortie.getValue());
            mv.setQuantite(qte);
            mv.setReferenceDoc(tfRefSortie.getText().trim());
            mv.setObservations(tfObsSortie.getText().trim());
            mv.setLibelle("Sortie manuelle — " + p.getDesignation());
            mv.setUtilisateurId(sm.getUtilisateurConnecte().getId());

            if (stockDAO.enregistrerMouvement(mv)) {
                statut(lblStatutSortie, "✅ Sortie de " + qte.toPlainString() + " "
                    + p.getUniteVente() + " pour « " + p.getDesignation() + " » enregistrée.", true);
                cbProduitSortie.setValue(null); tfQteSortie.clear(); tfRefSortie.clear(); tfObsSortie.clear();
                if (lblStockActuel != null) lblStockActuel.setText("Stock actuel : —");
                if (lblStockApres  != null) lblStockApres.setText("Stock après : —");
                chargerStockAsync();
            } else statut(lblStatutSortie, "❌ Erreur lors de l'enregistrement.", false);
        } catch (NumberFormatException ex) { statut(lblStatutSortie, "⚠ Quantité invalide.", false); }
    }

    // ═══════════════════════════════════════════════════════════
    //  INVENTAIRE
    // ═══════════════════════════════════════════════════════════
    private void chargerInventaire() {
        chargerHistoriqueInventaire();
        if (inventaireCourant != null)
            afficherInventaireCourant(inventaireCourant);
        else {
            vbInventaireActif.setVisible(false); vbInventaireActif.setManaged(false);
            vbInventaireHistorique.setVisible(true); vbInventaireHistorique.setManaged(true);
        }
    }

    private void chargerHistoriqueInventaire() {
        List<Inventaire> historique = inventaireDAO.findAll();
        tvHistoInv.setItems(FXCollections.observableArrayList(historique));
        // Chercher s'il y a un inventaire EN_COURS
        historique.stream()
            .filter(i -> i.getStatut() == Inventaire.Statut.EN_COURS)
            .findFirst()
            .ifPresentOrElse(
                i -> {
                    inventaireCourant = inventaireDAO.findById(i.getId()).orElse(null);
                    if (inventaireCourant != null) afficherInventaireCourant(inventaireCourant);
                },
                () -> { inventaireCourant = null; }
            );
    }

    private void afficherInventaireCourant(Inventaire inv) {
        lblInvRef.setText("📋 " + inv.getReference());
        lblInvDate.setText("Débuté le " + (inv.getDateDebut() != null
            ? inv.getDateDebut().format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm")) : ""));
        lblInvStatut.setText(inv.getStatut().getLibelle());
        lblInvStatut.setStyle("-fx-font-weight:bold; -fx-text-fill:" + inv.getStatut().getCouleur() + ";");

        lignesInventaireAffichees = new ArrayList<>(inv.getLignes());
        tvInventaire.setItems(FXCollections.observableArrayList(lignesInventaireAffichees));

        long comptees = lignesInventaireAffichees.stream().filter(LigneInventaire::isComptee).count();
        long ecarts   = lignesInventaireAffichees.stream().filter(LigneInventaire::isEnEcart).count();
        BigDecimal ve = lignesInventaireAffichees.stream()
            .map(l -> l.getValeurEcart().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);

        lblInvNbLignes.setText(lignesInventaireAffichees.size() + " articles (" + comptees + " comptés)");
        lblInvNbEcarts.setText(ecarts + " écart(s)");
        lblInvValeurEcart.setText("Valeur : " + FormatUtil.fcfa(ve));

        vbInventaireActif.setVisible(true); vbInventaireActif.setManaged(true);
        vbInventaireHistorique.setVisible(true); vbInventaireHistorique.setManaged(true);
    }

    @FXML private void onNouvelInventaire() {
        if (inventaireCourant != null && inventaireCourant.getStatut() == Inventaire.Statut.EN_COURS) {
            if (!confirm("Un inventaire est déjà en cours (" + inventaireCourant.getReference()
                    + ").\nVoulez-vous l'abandonner et en créer un nouveau ?")) return;
            inventaireDAO.annuler(inventaireCourant.getId());
        }
        Inventaire inv = new Inventaire();
        inv.setReference(inventaireDAO.genererReference());
        inv.setEntrepotId(1);
        inv.setResponsableId(sm.getUtilisateurConnecte().getId());

        int id = inventaireDAO.creer(inv);
        if (id > 0) {
            inventaireCourant = inventaireDAO.findById(id).orElse(null);
            if (inventaireCourant != null) {
                afficherInventaireCourant(inventaireCourant);
                chargerHistoriqueInventaire();
                info("✅ Inventaire " + inventaireCourant.getReference()
                    + " créé avec " + inventaireCourant.getLignes().size() + " lignes.");
            }
        } else alerte("❌ Erreur lors de la création de l'inventaire.");
    }

    @FXML private void onValiderInventaire() {
        if (inventaireCourant == null) return;
        long nbComptees = inventaireCourant.getLignes().stream().filter(LigneInventaire::isComptee).count();
        if (nbComptees == 0) {
            alerte("Aucune ligne comptée. Saisissez d'abord les quantités physiques."); return;
        }
        long nbEcarts = inventaireCourant.getLignes().stream().filter(LigneInventaire::isEnEcart).count();
        String msg = String.format(
            "Valider l'inventaire %s ?\n\n• %d ligne(s) comptées\n• %d écart(s) détecté(s)\n\n"
            + "Les ajustements de stock seront générés automatiquement.",
            inventaireCourant.getReference(), nbComptees, nbEcarts);
        if (!confirm(msg)) return;

        InventaireDAO.ValidationResult res = inventaireDAO.valider(
            inventaireCourant.getId(), sm.getUtilisateurConnecte().getId());
        if (res.succes) {
            info(res.message);
            inventaireCourant = null;
            chargerInventaire();
            chargerStockAsync();
        } else alerte("❌ " + res.message);
    }

    @FXML private void onAnnulerInventaire() {
        if (inventaireCourant == null) return;
        if (!confirm("Annuler l'inventaire " + inventaireCourant.getReference()
                + " ?\nToutes les saisies seront perdues.")) return;
        if (inventaireDAO.annuler(inventaireCourant.getId())) {
            inventaireCourant = null;
            chargerInventaire();
            vbInventaireActif.setVisible(false); vbInventaireActif.setManaged(false);
        }
    }

    @FXML private void onFiltrerInventaire() {
        if (inventaireCourant == null) return;
        String filtre = cbFiltreInv.getValue();
        String terme  = tfSearchInv.getText().trim().toLowerCase();
        List<LigneInventaire> filtrees = inventaireCourant.getLignes().stream()
            .filter(l -> terme.isEmpty()
                || l.getProduitNom().toLowerCase().contains(terme)
                || l.getProduitRef().toLowerCase().contains(terme))
            .filter(l -> switch (filtre != null ? filtre : "Tous") {
                case "Non comptés"  -> !l.isComptee();
                case "Avec écart"   -> l.isEnEcart();
                case "Sans écart"   -> l.isComptee() && !l.isEnEcart();
                default -> true;
            })
            .toList();
        tvInventaire.setItems(FXCollections.observableArrayList(filtrees));
    }

    /** Saisie de la quantité physique — dialog simple */
    private void saisirQuantitePhysique(LigneInventaire ligne) {
        TextInputDialog dlg = new TextInputDialog(
            ligne.isComptee() ? ligne.getQuantitePhysique().toPlainString() : "");
        dlg.setTitle("Saisie inventaire");
        dlg.setHeaderText(ligne.getProduitRef() + " — " + ligne.getProduitNom());
        dlg.setContentText(String.format(
            "Quantité théorique : %s\nQuantité physique :",
            ligne.getQuantiteTheorique().toPlainString()));
        dlg.getDialogPane().getStylesheets().add(
            getClass().getResource("/sn/medinoise/caisse/css/medinoise.css").toExternalForm());
        dlg.showAndWait().ifPresent(s -> {
            try {
                BigDecimal qte = new BigDecimal(s.trim());
                if (qte.compareTo(BigDecimal.ZERO) < 0) {
                    alerte("La quantité ne peut pas être négative."); return;
                }
                if (inventaireDAO.mettreAJourLigne(ligne.getId(), qte, null)) {
                    ligne.setQuantitePhysique(qte);
                    tvInventaire.refresh();
                    // Mettre à jour les stats
                    if (inventaireCourant != null) afficherInventaireCourant(inventaireCourant);
                }
            } catch (NumberFormatException e) { alerte("Quantité invalide (format numérique requis)."); }
        });
    }

    // ═══════════════════════════════════════════════════════════
    //  FICHE STOCK INDIVIDUELLE
    // ═══════════════════════════════════════════════════════════
    private void ouvrirFicheStock(Map<String,Object> row) {
        int prodId   = ((Number) row.get("id")).intValue();
        String nom   = str(row.get("designation"));
        String ref   = str(row.get("reference"));
        String etat  = str(row.get("etat_stock"));
        BigDecimal qte   = bd(row.get("stock_actuel"));
        BigDecimal alerte= bd(row.get("stock_alerte"));
        BigDecimal valeur= bd(row.get("valeur_stock"));
        BigDecimal cout  = bd(row.get("cout_moyen"));

        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("📋 Fiche de Stock — " + nom);

        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color:#F5EEE4;");

        VBox root = new VBox(14);
        root.setPadding(new Insets(20));
        root.setStyle("-fx-background-color:#F5EEE4;");

        // ── En-tête article
        VBox header = card();
        String etatColor = switch(etat) { case "OK"->"#2E7D32"; case "ALERTE"->"#E65100"; default->"#C62828"; };
        Label lblEtat = new Label("● " + etat);
        lblEtat.setStyle("-fx-font-size:12px; -fx-font-weight:bold; -fx-text-fill:" + etatColor + ";");

        GridPane grdInfo = new GridPane();
        grdInfo.setHgap(20); grdInfo.setVgap(8);
        addKv(grdInfo, "Référence",     ref,                          0, 0);
        addKv(grdInfo, "Désignation",   nom,                          1, 0);
        addKv(grdInfo, "Famille",       str(row.get("famille")),      0, 1);
        addKv(grdInfo, "Catégorie",     str(row.get("categorie")),    1, 1);
        addKv(grdInfo, "Unité",         str(row.get("unite_vente")),  0, 2);

        // Cartes métriques
        HBox metriques = new HBox(12);
        metriques.getChildren().addAll(
            metriqueCard("STOCK ACTUEL",    qte.toPlainString(),         etatColor),
            metriqueCard("SEUIL ALERTE",    alerte.toPlainString(),      "#E65100"),
            metriqueCard("COÛT MOYEN",      FormatUtil.fcfa(cout),       "#1565C0"),
            metriqueCard("VALEUR STOCK",    FormatUtil.fcfa(valeur),     "#2E7D32")
        );

        header.getChildren().addAll(lblEtat, grdInfo, metriques);

        // ── Stats générales
        Map<String,Object> stats = stockDAO.getStatsProduit(prodId);
        VBox vStats = card();
        Label lblTitStats = sectionTitle("STATISTIQUES DE MOUVEMENT");
        GridPane gStats = new GridPane();
        gStats.setHgap(20); gStats.setVgap(8);
        addKv(gStats, "Nb mouvements",   str(stats.get("nb_mvt")),                  0, 0);
        addKv(gStats, "Total entrées",   bd(stats.get("total_entrees")).toPlainString(), 1, 0);
        addKv(gStats, "Total sorties",   bd(stats.get("total_sorties")).toPlainString(), 0, 1);
        Object dernMvt = stats.get("dernier_mvt");
        addKv(gStats, "Dernier mouvement", dernMvt != null ? dernMvt.toString().substring(0,10) : "—", 1, 1);
        vStats.getChildren().addAll(lblTitStats, gStats);

        // ── Graphique consommation 30j
        VBox vGraphe = card();
        vGraphe.getChildren().add(sectionTitle("CONSOMMATION 30 DERNIERS JOURS"));
        List<Map<String,Object>> conso = stockDAO.getConsommation30j(prodId);
        if (conso.isEmpty()) {
            vGraphe.getChildren().add(lbl("Aucune activité sur 30 jours.", "12px", "#C8B09A"));
        } else {
            BigDecimal maxVal = conso.stream()
                .map(r -> bd(r.get("sorties")).max(bd(r.get("entrees"))))
                .max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
            if (maxVal.compareTo(BigDecimal.ZERO) == 0) maxVal = BigDecimal.ONE;
            for (Map<String,Object> cr : conso) {
                BigDecimal sortie = bd(cr.get("sorties"));
                BigDecimal entree = bd(cr.get("entrees"));
                double pctS = sortie.divide(maxVal, 4, java.math.RoundingMode.HALF_UP).doubleValue();
                double pctE = entree.divide(maxVal, 4, java.math.RoundingMode.HALF_UP).doubleValue();
                HBox ligne = new HBox(6);
                ligne.setAlignment(Pos.CENTER_LEFT);
                Label lblJ = lbl(cr.get("jour").toString().substring(5), "10px", "#7A6255");
                lblJ.setPrefWidth(45);
                Region bS = new Region(); bS.setPrefHeight(8);
                bS.setPrefWidth(Math.max(1, pctS * 200));
                bS.setStyle("-fx-background-color:#C62828; -fx-background-radius:3;");
                Region bE = new Region(); bE.setPrefHeight(8);
                bE.setPrefWidth(Math.max(1, pctE * 200));
                bE.setStyle("-fx-background-color:#2E7D32; -fx-background-radius:3;");
                Label lblV = lbl("−" + sortie.toPlainString() + " / +" + entree.toPlainString(), "10px", "#5C3319");
                ligne.getChildren().addAll(lblJ, bS, bE, lblV);
                vGraphe.getChildren().add(ligne);
            }
            HBox legende = new HBox(16);
            legende.getChildren().addAll(
                lbl("■ Sorties", "10px bold", "#C62828"),
                lbl("■ Entrées", "10px bold", "#2E7D32"));
            vGraphe.getChildren().add(legende);
        }

        // ── 50 derniers mouvements
        VBox vMouvts = card();
        vMouvts.getChildren().add(sectionTitle("50 DERNIERS MOUVEMENTS"));
        List<MouvementStock> mouvements = stockDAO.findMouvements(prodId, 1, 50);
        TableView<MouvementStock> tvM = new TableView<>(FXCollections.observableArrayList(mouvements));
        tvM.setPrefHeight(200);
        addCol(tvM, "Date",      150, m -> m.getDateMouvement() != null ? m.getDateMouvement().format(DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")) : "");
        addCol(tvM, "Type",       140, m -> m.getTypeMouvement().getSigne() + " " + m.getTypeMouvement().getLibelle());
        addCol(tvM, "Qté",         70, m -> m.getQuantite().toPlainString());
        addCol(tvM, "Avant",       70, m -> m.getQuantiteAvant() != null ? m.getQuantiteAvant().toPlainString() : "");
        addCol(tvM, "Après",       70, m -> m.getQuantiteApres() != null ? m.getQuantiteApres().toPlainString() : "");
        addCol(tvM, "Référence",  130, m -> nvl2(m.getReferenceDoc()));
        addCol(tvM, "Agent",      130, m -> nvl2(m.getUtilisateurNom()));
        vMouvts.getChildren().add(tvM);
        VBox.setVgrow(tvM, Priority.ALWAYS);

        // Bouton fermer
        Button btnClose = new Button("✕  Fermer");
        btnClose.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white; -fx-font-weight:bold;"
            + " -fx-background-radius:10; -fx-padding:10 24; -fx-cursor:hand;");
        btnClose.setOnAction(e -> stage.close());

        root.getChildren().addAll(header, metriques.getParent() == null ? metriques : new HBox(),
            vStats, vGraphe, vMouvts, btnClose);
        // Re-inject metriques into correct parent
        header.getChildren().remove(metriques);
        root.getChildren().clear();
        root.getChildren().addAll(header, vStats, vGraphe, vMouvts, btnClose);
        // Re-add metriques after grdInfo in header
        header.getChildren().add(metriques);

        scroll.setContent(root);
        stage.setScene(new Scene(scroll, 760, 720));
        stage.show();
    }

    // ═══════════════════════════════════════════════════════════
    //  DETAIL / IMPRESSION INVENTAIRE
    // ═══════════════════════════════════════════════════════════
    private void ouvrirDetailInventaire(Inventaire inv) {
        inventaireDAO.findById(inv.getId()).ifPresent(full -> {
            Stage s = new Stage(); s.initModality(Modality.APPLICATION_MODAL);
            s.setTitle("Inventaire — " + full.getReference());
            StringBuilder sb = new StringBuilder();
            sb.append("═".repeat(60)).append("\n");
            sb.append("         FICHE D'INVENTAIRE — LA MÉDINOISE\n");
            sb.append("═".repeat(60)).append("\n");
            sb.append(String.format("Référence   : %s%n", full.getReference()));
            sb.append(String.format("Date début  : %s%n", full.getDateDebut() != null ?
                full.getDateDebut().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : ""));
            sb.append(String.format("Responsable : %s%n", nvl2(full.getResponsableNom())));
            sb.append(String.format("Statut      : %s%n", full.getStatut().getLibelle()));
            sb.append("─".repeat(60)).append("\n");
            sb.append(String.format("%-8s %-30s %8s %8s %8s%n","REF","ARTICLE","THÉOR.","PHYS.","ÉCART"));
            sb.append("─".repeat(60)).append("\n");
            BigDecimal totEcart = BigDecimal.ZERO;
            int nbEcarts = 0;
            for (LigneInventaire l : full.getLignes()) {
                String phys = l.isComptee() ? l.getQuantitePhysique().toPlainString() : "—";
                String ecart= l.isComptee() ? l.getEcart().toPlainString() : "—";
                sb.append(String.format("%-8s %-30s %8s %8s %8s%n",
                    l.getProduitRef(), tronq(l.getProduitNom(), 30),
                    l.getQuantiteTheorique().toPlainString(), phys, ecart));
                if (l.isEnEcart()) { totEcart = totEcart.add(l.getValeurEcart().abs()); nbEcarts++; }
            }
            sb.append("═".repeat(60)).append("\n");
            sb.append(String.format("Nb écarts : %d  |  Valeur écart total : %s%n", nbEcarts, FormatUtil.fcfa(totEcart)));

            TextArea ta = new TextArea(sb.toString());
            ta.setEditable(false);
            ta.setFont(javafx.scene.text.Font.font("Courier New", 11));
            Button close = new Button("Fermer");
            close.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white; -fx-padding:8 20; -fx-background-radius:8;");
            close.setOnAction(e -> s.close());
            VBox r = new VBox(10, ta, close); r.setPadding(new Insets(14));
            VBox.setVgrow(ta, Priority.ALWAYS);
            s.setScene(new Scene(r, 640, 560)); s.show();
        });
    }

    private void imprimerInventaire(Inventaire inv) {
        ouvrirDetailInventaire(inv); // Pour l'instant affichage texte (extensible vers PDF)
    }

    // ═══════════════════════════════════════════════════════════
    //  DÉCONNEXION
    // ═══════════════════════════════════════════════════════════
    @FXML private void onDeconnexion() {
        sm.deconnecter();
        try {
            FXMLLoader l = new FXMLLoader(
                getClass().getResource("/sn/medinoise/caisse/fxml/login.fxml"));
            Stage stage = (Stage) lblHeure.getScene().getWindow();
            stage.setScene(new Scene(l.load()));
            stage.setMaximized(false); stage.centerOnScreen();
        } catch (Exception e) { log.error("Déconnexion", e); }
    }

    // ═══════════════════════════════════════════════════════════
    //  UTILITAIRES UI
    // ═══════════════════════════════════════════════════════════
    private void afficherPanel(VBox panel, Button btn) {
        List.of(panelStock, panelMouvements, panelEntree, panelSortie, panelInventaire)
            .forEach(p -> { p.setVisible(false); p.setManaged(false); });
        List.of(btnMenuStock, btnMenuMouvements, btnMenuEntree, btnMenuSortie, btnMenuInventaire)
            .forEach(b -> b.getStyleClass().remove("menu-btn-actif"));
        panel.setVisible(true); panel.setManaged(true);
        if (btn != null) btn.getStyleClass().add("menu-btn-actif");
    }

    private VBox card() {
        VBox v = new VBox(10);
        v.setStyle("-fx-background-color:white; -fx-background-radius:12;"
            + " -fx-border-color:#EDE0D0; -fx-border-radius:12; -fx-border-width:1.5;"
            + " -fx-padding:16; -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.06),6,0,0,1);");
        return v;
    }

    private Label sectionTitle(String txt) {
        Label l = new Label(txt);
        l.setStyle("-fx-font-size:12px; -fx-font-weight:bold; -fx-text-fill:#7A6255;"
            + " -fx-padding:0 0 6 0; -fx-border-color:transparent transparent #EDE0D0 transparent;"
            + " -fx-border-width:0 0 1 0;");
        l.setMaxWidth(Double.MAX_VALUE);
        return l;
    }

    private VBox metriqueCard(String titre, String valeur, String couleur) {
        VBox v = new VBox(4);
        v.setAlignment(Pos.CENTER);
        v.setStyle("-fx-background-color:" + hexLight(couleur) + ";"
            + " -fx-background-radius:10; -fx-padding:12 16; -fx-min-width:140;");
        Label lt = new Label(titre);
        lt.setStyle("-fx-font-size:10px; -fx-font-weight:bold; -fx-text-fill:" + couleur + ";");
        Label lv = new Label(valeur);
        lv.setStyle("-fx-font-size:18px; -fx-font-weight:bold; -fx-text-fill:" + couleur + ";");
        v.getChildren().addAll(lt, lv);
        return v;
    }

    private void addKv(GridPane g, String k, String v, int col, int row) {
        Label lk = new Label(k + " :"); lk.setStyle("-fx-font-size:12px; -fx-text-fill:#7A6255; -fx-font-weight:bold;");
        Label lv = new Label(v != null ? v : "—"); lv.setStyle("-fx-font-size:12px; -fx-text-fill:#3D2010;");
        g.add(lk, col*2, row); g.add(lv, col*2+1, row);
    }

    private <T> void addCol(TableView<T> tv, String header, int w, java.util.function.Function<T,String> fn) {
        TableColumn<T,String> col = new TableColumn<>(header);
        col.setCellValueFactory(c -> prop(fn.apply(c.getValue())));
        col.setPrefWidth(w); tv.getColumns().add(col);
    }

    private void styleBtn(Button b, String col) {
        b.setStyle("-fx-background-color:" + col + "; -fx-text-fill:white;"
            + " -fx-background-radius:6; -fx-padding:5 10; -fx-cursor:hand;"
            + " -fx-font-size:11px; -fx-font-weight:bold;");
    }

    private void statut(Label lbl, String msg, boolean ok) {
        if (lbl == null) return;
        lbl.setText(msg);
        lbl.setStyle("-fx-font-size:13px; -fx-font-weight:bold; -fx-padding:8 14; -fx-background-radius:8;"
            + (ok ? " -fx-background-color:#E8F5E9; -fx-text-fill:#2E7D32;"
                  : " -fx-background-color:#FFEBEE; -fx-text-fill:#C62828;"));
    }

    private javafx.beans.property.SimpleStringProperty prop(String s) {
        return new javafx.beans.property.SimpleStringProperty(s != null ? s : "");
    }

    private Label lbl(String txt, String style, String color) {
        Label l = new Label(txt);
        boolean bold = style.contains("bold");
        String size  = style.replace("bold","").trim();
        l.setStyle("-fx-font-size:" + size + ";" + (bold?" -fx-font-weight:bold;":"") + " -fx-text-fill:"+color+";");
        return l;
    }

    private String hexLight(String hex) {
        try { Color c = Color.web(hex);
            return String.format("rgba(%d,%d,%d,0.12)",(int)(c.getRed()*255),(int)(c.getGreen()*255),(int)(c.getBlue()*255));
        } catch (Exception e) { return "rgba(200,82,42,0.12)"; }
    }

    private String str(Object o)  { return o != null ? o.toString() : ""; }
    private String nvl(String s)  { return s != null && !s.isBlank() ? s : "—"; }
    private String nvl2(String s) { return s != null ? s : ""; }
    private BigDecimal bd(Object o) {
        try { return o != null ? new BigDecimal(o.toString()) : BigDecimal.ZERO; }
        catch (Exception e) { return BigDecimal.ZERO; }
    }
    private String tronq(String s, int n) {
        return s != null && s.length() > n ? s.substring(0,n-1)+"…" : nvl2(s);
    }
    private boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, msg, ButtonType.OK, ButtonType.CANCEL);
        a.setHeaderText(null); return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }
    private void alerte(String msg) { new Alert(Alert.AlertType.WARNING, msg).showAndWait(); }
    private void info(String msg)   { new Alert(Alert.AlertType.INFORMATION, msg).showAndWait(); }
}
