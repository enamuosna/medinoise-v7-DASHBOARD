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
import sn.medinoise.caisse.dao.DemandeApproDAO;
import sn.medinoise.caisse.dao.ProduitDAO;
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
 * Service Demandeur — La Médinoise
 * ─────────────────────────────────────────────────────────────────
 * • Tableau de bord KPI : mes demandes par statut
 * • Formulaire de nouvelle demande (multi-articles)
 * • Historique avec recherche / filtre / tri
 * • Détail demande : timeline de statut animée
 * • Duplication d'une demande précédente
 * • Annulation d'une demande EN_ATTENTE
 * • Catalogue produits disponibles
 */
public class DemandeController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(DemandeController.class);

    // ── Topbar
    @FXML private Label lblHeure, lblUser, lblRole;

    // ── KPI sidebar
    @FXML private Label lblKpiTotal, lblKpiAttente, lblKpiApprouvee,
                        lblKpiRejetee, lblKpiCommande, lblKpiLivree;

    // ── Menu
    @FXML private Button btnMenuNouvelle, btnMenuHistorique, btnMenuSuivi, btnMenuCatalogue;

    // ── Panels
    @FXML private VBox panelNouvelle, panelHistorique, panelSuivi, panelCatalogue;

    // ── PANEL NOUVELLE DEMANDE ────────────────────────────────
    @FXML private TextField    tfService, tfMotif;
    @FXML private DatePicker   dpDateBesoin;
    @FXML private ComboBox<DemandeAppro.Priorite> cbPriorite;
    @FXML private TextArea     taObservations;
    // Ajout article
    @FXML private ComboBox<Produit> cbArticle;
    @FXML private TextField    tfQteArticle, tfPrixEstime, tfObsLigne;
    @FXML private ComboBox<String>  cbUnite;
    // Table lignes
    @FXML private TableView<LigneDemande> tvLignesDemande;
    @FXML private TableColumn<LigneDemande,String>  colLDProd, colLDQte, colLDUnite, colLDPrix, colLDTotal, colLDObs;
    @FXML private TableColumn<LigneDemande,Void>    colLDSup;
    @FXML private Label lblTotalEstime, lblStatutSoumis;
    @FXML private Label lblNbArticles;

    // ── PANEL HISTORIQUE ──────────────────────────────────────
    @FXML private TextField    tfRecherche;
    @FXML private ComboBox<String> cbFiltreStatut, cbFiltrePriorite;
    @FXML private DatePicker   dpFiltreDebut, dpFiltreFin;
    @FXML private TableView<DemandeAppro> tvHistorique;
    @FXML private TableColumn<DemandeAppro,String>
            colHNum, colHDate, colHService, colHPriorite,
            colHNbArt, colHMontant, colHDateBesoin, colHStatut;
    @FXML private TableColumn<DemandeAppro,Void> colHActions;
    @FXML private Label lblNbResultats;

    // ── PANEL SUIVI ───────────────────────────────────────────
    @FXML private ComboBox<DemandeAppro> cbSuiviDemande;
    @FXML private VBox  vbSuiviDetail;
    @FXML private Label lblSuiviNum, lblSuiviStatut, lblSuiviDate, lblSuiviService;
    @FXML private Label lblSuiviPriorite, lblSuiviMotif, lblSuiviOrdo, lblSuiviMontant;
    @FXML private VBox  vbTimeline;
    @FXML private TableView<LigneDemande> tvSuiviLignes;
    @FXML private TableColumn<LigneDemande,String>
            colSLProd, colSLQteDem, colSLQteAcc, colSLUnite, colSLPrix, colSLObs;

    // ── PANEL CATALOGUE ───────────────────────────────────────
    @FXML private TextField tfRechercheCatalogue;
    @FXML private ComboBox<String> cbFiltreFamilleCatalogue;
    @FXML private TableView<Produit> tvCatalogue;
    @FXML private TableColumn<Produit,String>
            colCRef, colCNom, colCFamille, colCCat, colCPrix, colCUnite, colCStock;
    @FXML private TableColumn<Produit,Void> colCAction;

    // ── DAO & Services
    private final DemandeApproDAO demandeDAO = new DemandeApproDAO();
    private final ProduitDAO      produitDAO = new ProduitDAO();
    private final SessionManager  sm         = SessionManager.getInstance();

    // ── État
    private final List<LigneDemande> lignesEnCours = new ArrayList<>();
    private List<Produit>            tousLesProduits = new ArrayList<>();
    private List<DemandeAppro>       mesDemandesCache = new ArrayList<>();

    // ═══════════════════════════════════════════════════════════
    //  INIT
    // ═══════════════════════════════════════════════════════════
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurerHorloge();
        configurerUser();
        tousLesProduits = produitDAO.findActifs();
        configurerComboboxes();
        configurerColonnesLignes();
        configurerColonnesHistorique();
        configurerColonnesSuivi();
        configurerColonnesCatalogue();
        chargerDonnees();
        afficherPanel(panelNouvelle, btnMenuNouvelle);
    }

    private void configurerHorloge() {
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(1), e ->
            lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))));
        t.setCycleCount(Animation.INDEFINITE); t.play();
        lblHeure.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
    }

    private void configurerUser() {
        if (sm.getUtilisateurConnecte() != null) {
            lblUser.setText(sm.getUtilisateurConnecte().getNomComplet());
            lblRole.setText(sm.getUtilisateurConnecte().getRole().getLibelle());
        }
    }

    private void configurerComboboxes() {
        cbPriorite.setItems(FXCollections.observableArrayList(DemandeAppro.Priorite.values()));
        cbPriorite.setValue(DemandeAppro.Priorite.NORMALE);
        cbArticle.setItems(FXCollections.observableArrayList(tousLesProduits));
        cbUnite.setItems(FXCollections.observableArrayList(
            "KG","L","PIECE","SAC","CARTON","BOITE","PALETTE","TONNE","LITRE","G"));
        cbUnite.setValue("KG");

        // Filtres historique
        cbFiltreStatut.setItems(FXCollections.observableArrayList(
            "TOUS","EN_ATTENTE","APPROUVEE","REJETEE","EN_COMMANDE","LIVREE","ANNULEE"));
        cbFiltrePriorite.setItems(FXCollections.observableArrayList("TOUTES","URGENTE","NORMALE","BASSE"));
        dpFiltreDebut.setValue(LocalDate.now().minusMonths(3));
        dpFiltreFin.setValue(LocalDate.now());

        // Catalogue
        cbFiltreFamilleCatalogue.setItems(FXCollections.observableArrayList(
            "Toutes","Pains & Baguettes","Pâtisseries","Viennoiseries","Boissons","Traiteur","Divers"));

        // Auto-remplir prix estimé depuis prix achat
        cbArticle.setOnAction(e -> {
            Produit p = cbArticle.getValue();
            if (p != null && p.getPrixAchatHt() != null)
                tfPrixEstime.setText(p.getPrixAchatHt().toPlainString());
        });
    }

    // ═══════════════════════════════════════════════════════════
    //  CONFIGURATION COLONNES
    // ═══════════════════════════════════════════════════════════
    private void configurerColonnesLignes() {
        colLDProd.setCellValueFactory(c  -> prop(c.getValue().getProduitNom()));
        colLDQte.setCellValueFactory(c   -> prop(c.getValue().getQuantiteDemandee().toPlainString()));
        colLDQte.setStyle("-fx-alignment:CENTER;");
        colLDUnite.setCellValueFactory(c -> prop(c.getValue().getUnite()));
        colLDUnite.setStyle("-fx-alignment:CENTER;");
        colLDPrix.setCellValueFactory(c  -> prop(c.getValue().getPrixUnitaireEstime() != null ?
            FormatUtil.fcfa(c.getValue().getPrixUnitaireEstime()) : "—"));
        colLDPrix.setStyle("-fx-alignment:CENTER-RIGHT;");
        colLDTotal.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || getTableRow()==null || getTableRow().getItem()==null) { setText(null); return; }
                LigneDemande l = getTableRow().getItem();
                if (l.getPrixUnitaireEstime() == null) { setText("—"); return; }
                setText(FormatUtil.fcfa(l.getQuantiteDemandee().multiply(l.getPrixUnitaireEstime())));
                setStyle("-fx-font-weight:bold; -fx-text-fill:#C8522A; -fx-alignment:CENTER-RIGHT;");
            }
        });
        colLDTotal.setCellValueFactory(c -> prop(""));
        colLDObs.setCellValueFactory(c   -> prop(nvl2(c.getValue().getObservations())));
        colLDSup.setCellFactory(col -> new TableCell<>() {
            private final Button b = new Button("✕");
            { b.setStyle("-fx-background-color:transparent; -fx-text-fill:#C62828;"
                + " -fx-cursor:hand; -fx-font-size:14px; -fx-font-weight:bold;");
              b.setOnAction(e -> { lignesEnCours.remove(getIndex()); rafraichirLignes(); }); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });
    }

    private void configurerColonnesHistorique() {
        colHNum.setCellValueFactory(c      -> prop(c.getValue().getNumero()));
        colHDate.setCellValueFactory(c     -> prop(c.getValue().getDateDemande() != null ?
            c.getValue().getDateDemande().format(DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")) : ""));
        colHService.setCellValueFactory(c  -> prop(nvl2(c.getValue().getService())));
        colHPriorite.setCellFactory(col    -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                DemandeAppro.Priorite p = getTableRow().getItem().getPriorite();
                String col2 = switch(p) { case URGENTE->"#C62828"; case BASSE->"#388E3C"; default->"#E65100"; };
                Label lbl = new Label(p.getLibelle());
                lbl.setStyle("-fx-font-size:11px; -fx-font-weight:bold; -fx-text-fill:"+col2+";");
                setGraphic(lbl);
            }
        });
        colHPriorite.setCellValueFactory(c -> prop(c.getValue().getPriorite().getLibelle()));
        colHNbArt.setCellValueFactory(c    -> prop(String.valueOf(c.getValue().getLignes().size())));
        colHNbArt.setStyle("-fx-alignment:CENTER;");
        colHMontant.setCellValueFactory(c  -> prop(FormatUtil.fcfa(c.getValue().getMontantEstime())));
        colHMontant.setStyle("-fx-alignment:CENTER-RIGHT;");
        colHDateBesoin.setCellValueFactory(c -> prop(c.getValue().getDateBesoin() != null ?
            c.getValue().getDateBesoin().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "—"));
        colHStatut.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                DemandeAppro d = getTableRow().getItem();
                Label lbl = badgeLbl(d.getStatut().getLibelle(), d.getStatut().getCouleur());
                setGraphic(lbl); setAlignment(Pos.CENTER);
            }
        });
        colHStatut.setCellValueFactory(c -> prop(""));
        colHActions.setCellFactory(col -> new TableCell<>() {
            private final Button bDetail = btnSmall("👁 Détail", "#1565C0");
            private final Button bDuplic = btnSmall("⧉ Dupliquer", "#5C3319");
            private final Button bAnnul  = btnSmall("✗ Annuler", "#C62828");
            private final HBox   hb      = new HBox(4, bDetail, bDuplic, bAnnul);
            {
                hb.setAlignment(Pos.CENTER);
                bDetail.setOnAction(e -> { if (!isEmpty()) ouvrirDetailDemande(getTableView().getItems().get(getIndex())); });
                bDuplic.setOnAction(e -> { if (!isEmpty()) dupliquerDemande(getTableView().getItems().get(getIndex())); });
                bAnnul.setOnAction(e  -> { if (!isEmpty()) annulerDemande(getTableView().getItems().get(getIndex())); });
            }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getIndex()>=getTableView().getItems().size()){setGraphic(null);return;}
                DemandeAppro d = getTableView().getItems().get(getIndex());
                bAnnul.setVisible(d.getStatut() == DemandeAppro.Statut.EN_ATTENTE);
                bAnnul.setManaged(d.getStatut() == DemandeAppro.Statut.EN_ATTENTE);
                setGraphic(hb);
            }
        });
    }

    private void configurerColonnesSuivi() {
        colSLProd.setCellValueFactory(c    -> prop(nvl2(c.getValue().getProduitNom())));
        colSLQteDem.setCellValueFactory(c  -> prop(c.getValue().getQuantiteDemandee().toPlainString()));
        colSLQteDem.setStyle("-fx-alignment:CENTER;");
        colSLQteAcc.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setText(null);return;}
                LigneDemande l = getTableRow().getItem();
                if (l.getQuantiteAccordee() == null) { setText("En attente"); setStyle("-fx-text-fill:#7A6255;"); return; }
                int cmp = l.getQuantiteAccordee().compareTo(l.getQuantiteDemandee());
                setText(l.getQuantiteAccordee().toPlainString());
                setStyle(cmp >= 0 ? "-fx-text-fill:#2E7D32; -fx-font-weight:bold;"
                                  : "-fx-text-fill:#E65100; -fx-font-weight:bold;");
                setAlignment(Pos.CENTER);
            }
        });
        colSLQteAcc.setCellValueFactory(c  -> prop(""));
        colSLUnite.setCellValueFactory(c   -> prop(nvl2(c.getValue().getUnite())));
        colSLUnite.setStyle("-fx-alignment:CENTER;");
        colSLPrix.setCellValueFactory(c    -> prop(c.getValue().getPrixUnitaireEstime() != null ?
            FormatUtil.fcfa(c.getValue().getPrixUnitaireEstime()) : "—"));
        colSLObs.setCellValueFactory(c     -> prop(nvl2(c.getValue().getObservations())));
    }

    private void configurerColonnesCatalogue() {
        colCRef.setCellValueFactory(c    -> prop(c.getValue().getReference()));
        colCNom.setCellValueFactory(c    -> prop(c.getValue().getDesignation()));
        colCFamille.setCellValueFactory(c-> prop(nvl2(c.getValue().getFamilleLibelle())));
        colCCat.setCellValueFactory(c    -> prop(nvl2(c.getValue().getCategorieLibelle())));
        colCPrix.setCellValueFactory(c   -> prop(FormatUtil.fcfa(c.getValue().getPrixVenteTtc())));
        colCPrix.setStyle("-fx-alignment:CENTER-RIGHT;");
        colCUnite.setCellValueFactory(c  -> prop(nvl2(c.getValue().getUniteVente())));
        colCUnite.setStyle("-fx-alignment:CENTER;");
        colCStock.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty||getTableRow()==null||getTableRow().getItem()==null){setGraphic(null);return;}
                Produit p = getTableRow().getItem();
                BigDecimal q = p.getStockDisponible() != null ? p.getStockDisponible() : BigDecimal.ZERO;
                String col2 = q.compareTo(BigDecimal.valueOf(p.getStockAlerte())) <= 0
                    ? (q.compareTo(BigDecimal.ZERO)==0 ? "#C62828" : "#E65100") : "#2E7D32";
                Label lbl = new Label(q.toPlainString() + " " + p.getUniteVente());
                lbl.setStyle("-fx-font-weight:bold; -fx-text-fill:"+col2+";");
                setGraphic(lbl); setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colCStock.setCellValueFactory(c  -> prop(""));
        colCAction.setCellFactory(col -> new TableCell<>() {
            private final Button b = new Button("+ Ajouter à la demande");
            { b.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white;"
                + " -fx-background-radius:6; -fx-padding:4 10; -fx-cursor:hand;"
                + " -fx-font-size:11px; -fx-font-weight:bold;");
              b.setOnAction(e -> {
                  if (!isEmpty()) {
                      ajouterProduitDepuisCatalogue(getTableView().getItems().get(getIndex()));
                  }
              }); }
            @Override protected void updateItem(Void v, boolean empty) {
                super.updateItem(v, empty); setGraphic(empty ? null : b);
            }
        });
    }

    // ═══════════════════════════════════════════════════════════
    //  CHARGEMENT DONNÉES
    // ═══════════════════════════════════════════════════════════
    private void chargerDonnees() {
        mesDemandesCache = demandeDAO.findByDemandeur(sm.getUtilisateurConnecte().getId());
        mettreAJourKpi();
        chargerHistorique();
        chargerSuivi();
        chargerCatalogue();
    }

    private void mettreAJourKpi() {
        Map<String,Long> stats = demandeDAO.getStatsParStatut(sm.getUtilisateurConnecte().getId());
        long total = stats.values().stream().mapToLong(Long::longValue).sum();
        lblKpiTotal.setText(String.valueOf(total));
        lblKpiAttente.setText(String.valueOf(stats.getOrDefault("EN_ATTENTE", 0L)));
        lblKpiApprouvee.setText(String.valueOf(stats.getOrDefault("APPROUVEE", 0L)));
        lblKpiRejetee.setText(String.valueOf(stats.getOrDefault("REJETEE", 0L)));
        lblKpiCommande.setText(String.valueOf(stats.getOrDefault("EN_COMMANDE", 0L)));
        lblKpiLivree.setText(String.valueOf(stats.getOrDefault("LIVREE", 0L)));
    }

    private void chargerHistorique() {
        String terme    = tfRecherche != null ? tfRecherche.getText().trim() : "";
        String statut   = cbFiltreStatut != null ? cbFiltreStatut.getValue() : null;

        List<DemandeAppro> list = demandeDAO.rechercherParDemandeur(
            sm.getUtilisateurConnecte().getId(), terme, statut);

        // Filtre priorité local
        String prio = cbFiltrePriorite != null ? cbFiltrePriorite.getValue() : null;
        if (prio != null && !"TOUTES".equals(prio))
            list = list.stream().filter(d -> prio.equals(d.getPriorite().name())).toList();

        // Filtre dates
        LocalDate deb = dpFiltreDebut != null ? dpFiltreDebut.getValue() : null;
        LocalDate fin = dpFiltreFin   != null ? dpFiltreFin.getValue()   : null;
        if (deb != null) list = list.stream()
            .filter(d -> d.getDateDemande() == null || !d.getDateDemande().toLocalDate().isBefore(deb)).toList();
        if (fin != null) list = list.stream()
            .filter(d -> d.getDateDemande() == null || !d.getDateDemande().toLocalDate().isAfter(fin)).toList();

        tvHistorique.setItems(FXCollections.observableArrayList(list));
        if (lblNbResultats != null) lblNbResultats.setText(list.size() + " résultat(s)");
    }

    private void chargerSuivi() {
        List<DemandeAppro> actives = mesDemandesCache.stream()
            .filter(d -> d.getStatut() != DemandeAppro.Statut.ANNULEE)
            .toList();
        if (cbSuiviDemande != null) {
            cbSuiviDemande.setItems(FXCollections.observableArrayList(actives));
            cbSuiviDemande.setConverter(new javafx.util.StringConverter<>() {
                @Override public String toString(DemandeAppro d) {
                    return d == null ? "" : d.getNumero() + " — " + d.getStatut().getLibelle()
                        + (d.getService() != null ? " (" + d.getService() + ")" : "");
                }
                @Override public DemandeAppro fromString(String s) { return null; }
            });
            if (!actives.isEmpty()) {
                cbSuiviDemande.setValue(actives.get(0));
                afficherSuiviDemande(actives.get(0));
            }
        }
    }

    private void chargerCatalogue() {
        tvCatalogue.setItems(FXCollections.observableArrayList(tousLesProduits));
    }

    // ═══════════════════════════════════════════════════════════
    //  ACTIONS — NOUVELLE DEMANDE
    // ═══════════════════════════════════════════════════════════
    @FXML private void onAjouterLigne() {
        Produit p = cbArticle.getValue();
        String qteStr = tfQteArticle.getText().trim();
        if (p == null || qteStr.isBlank()) {
            statut(lblStatutSoumis, "⚠ Sélectionnez un article et saisissez la quantité.", false); return;
        }
        // Vérifier doublon
        boolean doublon = lignesEnCours.stream().anyMatch(l -> l.getProduitId() == p.getId());
        if (doublon) {
            statut(lblStatutSoumis, "⚠ « " + p.getDesignation() + " » est déjà dans la liste.", false); return;
        }
        try {
            LigneDemande l = new LigneDemande();
            l.setProduitId(p.getId()); l.setProduitNom(p.getDesignation());
            l.setQuantiteDemandee(new BigDecimal(qteStr));
            l.setUnite(cbUnite.getValue());
            if (!tfPrixEstime.getText().isBlank())
                l.setPrixUnitaireEstime(new BigDecimal(tfPrixEstime.getText().trim()));
            l.setObservations(tfObsLigne != null ? tfObsLigne.getText().trim() : null);
            lignesEnCours.add(l);
            rafraichirLignes();
            cbArticle.setValue(null); tfQteArticle.clear(); tfPrixEstime.clear();
            if (tfObsLigne != null) tfObsLigne.clear();
            lblStatutSoumis.setText("");
        } catch (NumberFormatException e) {
            statut(lblStatutSoumis, "⚠ Quantité ou prix invalide.", false);
        }
    }

    private void rafraichirLignes() {
        tvLignesDemande.setItems(FXCollections.observableArrayList(lignesEnCours));
        BigDecimal total = lignesEnCours.stream()
            .map(l -> l.getPrixUnitaireEstime() == null ? BigDecimal.ZERO :
                l.getQuantiteDemandee().multiply(l.getPrixUnitaireEstime()))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        lblTotalEstime.setText(FormatUtil.fcfa(total));
        if (lblNbArticles != null) lblNbArticles.setText(lignesEnCours.size() + " article(s)");
    }

    @FXML private void onSoumettre() {
        if (lignesEnCours.isEmpty()) {
            statut(lblStatutSoumis, "⚠ Ajoutez au moins un article avant de soumettre.", false); return;
        }
        // Validation
        String service = tfService.getText().trim();
        if (service.isBlank()) {
            statut(lblStatutSoumis, "⚠ Le champ « Service » est obligatoire.", false); return;
        }
        // Confirmation
        BigDecimal montant = lignesEnCours.stream()
            .map(l -> l.getPrixUnitaireEstime() == null ? BigDecimal.ZERO :
                l.getQuantiteDemandee().multiply(l.getPrixUnitaireEstime()))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!confirm(String.format(
            "Soumettre la demande ?\n\n• Service : %s\n• %d article(s)\n• Montant estimé : %s\n• Priorité : %s",
            service, lignesEnCours.size(), FormatUtil.fcfa(montant), cbPriorite.getValue().getLibelle())))
            return;

        DemandeAppro da = new DemandeAppro();
        da.setNumero(demandeDAO.genererNumero());
        da.setDemandeurId(sm.getUtilisateurConnecte().getId());
        da.setService(service);
        da.setDateBesoin(dpDateBesoin.getValue());
        da.setPriorite(cbPriorite.getValue());
        da.setMotif(tfMotif.getText().trim());
        da.setObservations(taObservations.getText().trim());
        da.setStatut(DemandeAppro.Statut.EN_ATTENTE);
        da.setLignes(new ArrayList<>(lignesEnCours));

        int id = demandeDAO.sauvegarder(da);
        if (id > 0) {
            statut(lblStatutSoumis, "✅ Demande " + da.getNumero() + " soumise avec succès !", true);
            viderFormulaire();
            chargerDonnees();
        } else {
            statut(lblStatutSoumis, "❌ Erreur lors de la soumission. Contactez l'administrateur.", false);
        }
    }

    @FXML private void onEffacer() { viderFormulaire(); lblStatutSoumis.setText(""); }

    private void viderFormulaire() {
        lignesEnCours.clear(); rafraichirLignes();
        tfService.clear(); tfMotif.clear(); taObservations.clear();
        dpDateBesoin.setValue(null); cbPriorite.setValue(DemandeAppro.Priorite.NORMALE);
    }

    // ═══════════════════════════════════════════════════════════
    //  ACTIONS — HISTORIQUE
    // ═══════════════════════════════════════════════════════════
    @FXML private void onFiltrerHistorique()  { chargerHistorique(); }
    @FXML private void onRechercheHistorique(){ chargerHistorique(); }
    @FXML private void onResetFiltres() {
        tfRecherche.clear(); cbFiltreStatut.setValue(null); cbFiltrePriorite.setValue(null);
        dpFiltreDebut.setValue(LocalDate.now().minusMonths(3)); dpFiltreFin.setValue(LocalDate.now());
        chargerHistorique();
    }

    /** Ouvre la fiche de détail avec timeline animée */
    private void ouvrirDetailDemande(DemandeAppro d) {
        demandeDAO.findById(d.getId()).ifPresent(full -> {
            Stage stage = new Stage();
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.setTitle("Demande — " + full.getNumero());

            ScrollPane scroll = new ScrollPane();
            scroll.setFitToWidth(true);
            scroll.setStyle("-fx-background-color:#F5EEE4;");

            VBox root = new VBox(14);
            root.setPadding(new Insets(22));
            root.setStyle("-fx-background-color:#F5EEE4;");

            // ── En-tête
            VBox hdr = card();
            HBox row1 = new HBox(12);
            row1.setAlignment(Pos.CENTER_LEFT);
            Label lblNum = lbl(full.getNumero(), "20px bold", "#3D2010");
            Label stat = badgeLbl(full.getStatut().getLibelle(), full.getStatut().getCouleur());
            Label prio = badgeLbl(full.getPriorite().getLibelle(),
                switch(full.getPriorite()){case URGENTE->"#C62828";case BASSE->"#388E3C";default->"#E65100";});
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            row1.getChildren().addAll(lblNum, stat, prio, sp);

            GridPane g = new GridPane(); g.setHgap(24); g.setVgap(8);
            kv(g,"Date soumission",  full.getDateDemande() != null ?
                full.getDateDemande().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "—", 0, 0);
            kv(g,"Service",         nvl2(full.getService()), 1, 0);
            kv(g,"Date besoin",     full.getDateBesoin() != null ?
                full.getDateBesoin().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "—", 0, 1);
            kv(g,"Motif",           nvl(full.getMotif()), 1, 1);
            kv(g,"Ordonnateur",     full.getOrdinateurNom() != null ? full.getOrdinateurNom() : "—", 0, 2);
            kv(g,"Montant estimé",  FormatUtil.fcfa(full.getMontantEstime()), 1, 2);
            if (full.getObservations() != null && !full.getObservations().isBlank())
                kv(g,"Observations", full.getObservations(), 0, 3, 4);

            hdr.getChildren().addAll(row1, g);

            // ── Timeline
            VBox tlCard = card();
            tlCard.getChildren().add(sectTitle("SUIVI DE LA DEMANDE"));
            tlCard.getChildren().add(construireTimeline(full));

            // ── Articles
            VBox artCard = card();
            artCard.getChildren().add(sectTitle("ARTICLES DEMANDÉS"));
            TableView<LigneDemande> tv = new TableView<>(FXCollections.observableArrayList(full.getLignes()));
            tv.setPrefHeight(180);
            addColTV(tv, "Article",      230, l -> l.getProduitNom());
            addColTV(tv, "Qté demandée", 100, l -> l.getQuantiteDemandee().toPlainString());
            addColTV(tv, "Qté accordée", 100, l -> l.getQuantiteAccordee() != null ?
                l.getQuantiteAccordee().toPlainString() : "—");
            addColTV(tv, "Unité",        80,  l -> l.getUnite());
            addColTV(tv, "Prix est.(F)", 110, l -> l.getPrixUnitaireEstime() != null ?
                FormatUtil.fcfa(l.getPrixUnitaireEstime()) : "—");
            addColTV(tv, "Observations", 170, l -> nvl2(l.getObservations()));
            artCard.getChildren().add(tv);

            // ── Total
            HBox totRow = new HBox();
            Region sp2 = new Region(); HBox.setHgrow(sp2, Priority.ALWAYS);
            Label totLbl = lbl("TOTAL ESTIMÉ : " + FormatUtil.fcfa(full.getMontantEstime()), "15px bold", "#C8522A");
            totRow.getChildren().addAll(sp2, totLbl);
            artCard.getChildren().add(totRow);

            // Boutons
            Button bDup  = new Button("⧉ Dupliquer cette demande");
            Button bClose= new Button("Fermer");
            bDup.setStyle("-fx-background-color:#5C3319; -fx-text-fill:white; -fx-background-radius:10;"
                + " -fx-padding:10 20; -fx-cursor:hand; -fx-font-weight:bold;");
            bClose.setStyle("-fx-background-color:#C8522A; -fx-text-fill:white; -fx-background-radius:10;"
                + " -fx-padding:10 20; -fx-cursor:hand; -fx-font-weight:bold;");
            bDup.setOnAction(e -> { stage.close(); dupliquerDemande(full); });
            bClose.setOnAction(e -> stage.close());
            HBox btns = new HBox(12, sp3(), bDup, bClose);

            root.getChildren().addAll(hdr, tlCard, artCard, btns);
            scroll.setContent(root);
            stage.setScene(new Scene(scroll, 720, 640));
            stage.show();
        });
    }

    /** Timeline animée montrant le parcours de la demande */
    private VBox construireTimeline(DemandeAppro d) {
        List<DemandeAppro.Statut> etapes = List.of(
            DemandeAppro.Statut.EN_ATTENTE,
            DemandeAppro.Statut.APPROUVEE,
            DemandeAppro.Statut.EN_COMMANDE,
            DemandeAppro.Statut.LIVREE
        );
        boolean rejete = d.getStatut() == DemandeAppro.Statut.REJETEE;
        boolean annule = d.getStatut() == DemandeAppro.Statut.ANNULEE;

        VBox tl = new VBox(0);
        tl.setAlignment(Pos.CENTER_LEFT);

        for (int i = 0; i < etapes.size(); i++) {
            DemandeAppro.Statut e = etapes.get(i);
            boolean active = d.getStatut().ordinal() >= e.ordinal() && !rejete && !annule;
            boolean current= d.getStatut() == e;

            HBox step = new HBox(12);
            step.setAlignment(Pos.CENTER_LEFT);
            step.setPadding(new Insets(4, 0, 4, 0));

            // Cercle indicateur
            Label cercle = new Label(active ? "●" : "○");
            cercle.setStyle("-fx-font-size:20px; -fx-min-width:28; -fx-text-fill:"
                + (active ? e.getCouleur() : "#D4B896") + ";"
                + (current ? " -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.3),8,0,0,0);" : ""));

            VBox info = new VBox(2);
            Label lblE = lbl(e.getLibelle(), "13px" + (current?" bold":""), active ? e.getCouleur() : "#C8B09A");
            info.getChildren().add(lblE);
            if (current && d.getDateTraitement() != null)
                info.getChildren().add(lbl(d.getDateTraitement().format(
                    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), "11px", "#7A6255"));
            if (current && d.getOrdinateurNom() != null)
                info.getChildren().add(lbl("Par : " + d.getOrdinateurNom(), "11px", "#7A6255"));

            step.getChildren().addAll(cercle, info);
            tl.getChildren().add(step);

            // Ligne de connexion
            if (i < etapes.size()-1) {
                Label ligne = new Label("│");
                ligne.setStyle("-fx-font-size:16px; -fx-text-fill:"
                    + (active ? "#EDE0D0" : "#EDE0D0") + "; -fx-padding:0 0 0 9;");
                tl.getChildren().add(ligne);
            }
        }

        // Cas REJETÉ ou ANNULÉ
        if (rejete || annule) {
            HBox stepFin = new HBox(12);
            stepFin.setAlignment(Pos.CENTER_LEFT);
            stepFin.setPadding(new Insets(4, 0, 4, 0));
            String col2 = rejete ? "#C62828" : "#7A6255";
            Label cercle = lbl("✕", "20px bold", col2);
            cercle.setMinWidth(28);
            Label lblFin = lbl(d.getStatut().getLibelle(), "13px bold", col2);
            stepFin.getChildren().addAll(cercle, lblFin);
            if (d.getDateTraitement() != null) {
                Label dt = lbl(d.getDateTraitement().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                    "11px", "#7A6255");
                VBox v = new VBox(2, lblFin, dt);
                stepFin.getChildren().set(1, v);
            }
            tl.getChildren().add(stepFin);
        }
        return tl;
    }

    /** Dupliquer une demande : pré-remplir le formulaire */
    private void dupliquerDemande(DemandeAppro source) {
        demandeDAO.findById(source.getId()).ifPresent(full -> {
            lignesEnCours.clear();
            lignesEnCours.addAll(full.getLignes());
            rafraichirLignes();
            tfService.setText(nvl2(full.getService()));
            tfMotif.setText(nvl2(full.getMotif()) + " (duplicata de " + full.getNumero() + ")");
            cbPriorite.setValue(full.getPriorite());
            taObservations.setText(nvl2(full.getObservations()));
            dpDateBesoin.setValue(null);
            afficherPanel(panelNouvelle, btnMenuNouvelle);
            statut(lblStatutSoumis, "ℹ Formulaire pré-rempli depuis " + full.getNumero()
                + " — modifiez et soumettez.", true);
        });
    }

    /** Annuler une demande EN_ATTENTE */
    private void annulerDemande(DemandeAppro d) {
        if (d.getStatut() != DemandeAppro.Statut.EN_ATTENTE) return;
        if (!confirm("Annuler la demande " + d.getNumero() + " ?\n\nCette action est irréversible.")) return;
        if (demandeDAO.annuler(d.getId())) {
            info("✅ Demande " + d.getNumero() + " annulée.");
            chargerDonnees();
        } else {
            alerte("❌ Impossible d'annuler cette demande.");
        }
    }

    // ═══════════════════════════════════════════════════════════
    //  ACTIONS — SUIVI
    // ═══════════════════════════════════════════════════════════
    @FXML private void onSuiviDemandeChange() {
        DemandeAppro d = cbSuiviDemande.getValue();
        if (d != null) {
            demandeDAO.findById(d.getId()).ifPresent(this::afficherSuiviDemande);
        }
    }

    private void afficherSuiviDemande(DemandeAppro d) {
        if (vbSuiviDetail == null) return;
        vbSuiviDetail.setVisible(true); vbSuiviDetail.setManaged(true);

        lblSuiviNum.setText(d.getNumero());
        lblSuiviStatut.setText(d.getStatut().getLibelle());
        lblSuiviStatut.setStyle("-fx-font-weight:bold; -fx-text-fill:" + d.getStatut().getCouleur() + ";");
        lblSuiviDate.setText(d.getDateDemande() != null ?
            d.getDateDemande().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "—");
        lblSuiviService.setText(nvl(d.getService()));
        lblSuiviPriorite.setText(d.getPriorite().getLibelle());
        lblSuiviMotif.setText(nvl(d.getMotif()));
        lblSuiviOrdo.setText(d.getOrdinateurNom() != null ? d.getOrdinateurNom() : "En attente de traitement");
        lblSuiviMontant.setText(FormatUtil.fcfa(d.getMontantEstime()));

        // Timeline
        if (vbTimeline != null) {
            vbTimeline.getChildren().clear();
            vbTimeline.getChildren().add(construireTimeline(d));
        }

        // Lignes
        if (tvSuiviLignes != null)
            tvSuiviLignes.setItems(FXCollections.observableArrayList(d.getLignes()));
    }

    // ═══════════════════════════════════════════════════════════
    //  ACTIONS — CATALOGUE
    // ═══════════════════════════════════════════════════════════
    @FXML private void onRechercherCatalogue() { filtrerCatalogue(); }
    @FXML private void onFiltrerFamilleCatalogue() { filtrerCatalogue(); }

    private void filtrerCatalogue() {
        String terme   = tfRechercheCatalogue != null ? tfRechercheCatalogue.getText().trim().toLowerCase() : "";
        String famille = cbFiltreFamilleCatalogue != null ? cbFiltreFamilleCatalogue.getValue() : null;
        List<Produit> filtres = tousLesProduits.stream()
            .filter(p -> terme.isEmpty()
                || p.getDesignation().toLowerCase().contains(terme)
                || p.getReference().toLowerCase().contains(terme))
            .filter(p -> famille == null || "Toutes".equals(famille)
                || famille.equals(p.getFamilleLibelle()))
            .toList();
        tvCatalogue.setItems(FXCollections.observableArrayList(filtres));
    }

    private void ajouterProduitDepuisCatalogue(Produit p) {
        boolean doublon = lignesEnCours.stream().anyMatch(l -> l.getProduitId() == p.getId());
        if (doublon) {
            alerte("« " + p.getDesignation() + " » est déjà dans votre demande en cours."); return;
        }
        // Aller dans le formulaire
        cbArticle.setValue(p);
        afficherPanel(panelNouvelle, btnMenuNouvelle);
        cbArticle.requestFocus();
        statut(lblStatutSoumis, "ℹ « " + p.getDesignation() + " » sélectionné — complétez la quantité.", true);
    }

    // ═══════════════════════════════════════════════════════════
    //  NAVIGATION
    // ═══════════════════════════════════════════════════════════
    @FXML private void onMenuNouvelle()    { afficherPanel(panelNouvelle,    btnMenuNouvelle); }
    @FXML private void onMenuHistorique() { chargerHistorique(); afficherPanel(panelHistorique, btnMenuHistorique); }
    @FXML private void onMenuSuivi()      { chargerSuivi();      afficherPanel(panelSuivi,      btnMenuSuivi); }
    @FXML private void onMenuCatalogue()  { filtrerCatalogue();  afficherPanel(panelCatalogue,   btnMenuCatalogue); }

    @FXML private void onDeconnexion() {
        sm.deconnecter();
        try {
            FXMLLoader l = new FXMLLoader(
                getClass().getResource("/sn/medinoise/caisse/fxml/login.fxml"));
            Stage stage = (Stage) lblHeure.getScene().getWindow();
            stage.setScene(new Scene(l.load())); stage.setMaximized(false); stage.centerOnScreen();
        } catch (Exception e) { log.error("Déconnexion", e); }
    }

    // ═══════════════════════════════════════════════════════════
    //  UTILITAIRES UI
    // ═══════════════════════════════════════════════════════════
    private void afficherPanel(VBox panel, Button btn) {
        List.of(panelNouvelle, panelHistorique, panelSuivi, panelCatalogue)
            .forEach(p -> { p.setVisible(false); p.setManaged(false); });
        List.of(btnMenuNouvelle, btnMenuHistorique, btnMenuSuivi, btnMenuCatalogue)
            .forEach(b -> b.getStyleClass().remove("menu-btn-actif"));
        panel.setVisible(true); panel.setManaged(true);
        if (btn != null) btn.getStyleClass().add("menu-btn-actif");
    }

    private VBox card() {
        VBox v = new VBox(10);
        v.setStyle("-fx-background-color:white; -fx-background-radius:14;"
            + " -fx-border-color:#EDE0D0; -fx-border-radius:14; -fx-border-width:1.5;"
            + " -fx-padding:18; -fx-effect:dropshadow(gaussian,rgba(0,0,0,0.06),8,0,0,1);");
        return v;
    }

    private Label sectTitle(String txt) {
        Label l = new Label(txt);
        l.setStyle("-fx-font-size:12px; -fx-font-weight:bold; -fx-text-fill:#7A6255;"
            + " -fx-padding:0 0 6 0; -fx-border-color:transparent transparent #EDE0D0 transparent;"
            + " -fx-border-width:0 0 1 0;");
        l.setMaxWidth(Double.MAX_VALUE); return l;
    }

    private Label badgeLbl(String txt, String col) {
        Label l = new Label(txt);
        String light;
        try { Color c = Color.web(col);
            light = String.format("rgba(%d,%d,%d,0.13)",(int)(c.getRed()*255),(int)(c.getGreen()*255),(int)(c.getBlue()*255));
        } catch (Exception e) { light = "rgba(200,82,42,0.13)"; }
        l.setStyle("-fx-background-radius:12; -fx-padding:3 12; -fx-font-size:11px;"
            + " -fx-font-weight:bold; -fx-background-color:" + light + "; -fx-text-fill:" + col + ";");
        return l;
    }

    private Label lbl(String txt, String style, String col) {
        Label l = new Label(txt);
        boolean bold = style.contains("bold");
        String sz = style.replace("bold","").trim();
        l.setStyle("-fx-font-size:"+sz+";"+(bold?" -fx-font-weight:bold;":"")+" -fx-text-fill:"+col+";");
        return l;
    }

    private Button btnSmall(String txt, String col) {
        Button b = new Button(txt);
        b.setStyle("-fx-background-color:"+col+"; -fx-text-fill:white; -fx-background-radius:6;"
            + " -fx-padding:4 10; -fx-cursor:hand; -fx-font-size:11px; -fx-font-weight:bold;");
        return b;
    }

    private void kv(GridPane g, String k, String v, int col, int row) {
        Label lk = lbl(k + " :", "11px bold", "#7A6255");
        Label lv = lbl(v != null ? v : "—", "12px", "#3D2010");
        g.add(lk, col*2, row); g.add(lv, col*2+1, row);
    }

    private void kv(GridPane g, String k, String v, int col, int row, int colspan) {
        Label lk = lbl(k + " :", "11px bold", "#7A6255");
        Label lv = lbl(v != null ? v : "—", "12px", "#3D2010");
        lv.setWrapText(true);
        g.add(lk, col*2, row); g.add(lv, col*2+1, row);
        GridPane.setColumnSpan(lv, colspan);
    }

    private <T> void addColTV(TableView<T> tv, String h, int w, java.util.function.Function<T,String> fn) {
        TableColumn<T,String> c = new TableColumn<>(h);
        c.setCellValueFactory(cell -> prop(fn.apply(cell.getValue())));
        c.setPrefWidth(w); tv.getColumns().add(c);
    }

    private void statut(Label lbl, String msg, boolean ok) {
        if (lbl == null) return;
        lbl.setText(msg);
        lbl.setStyle("-fx-font-size:13px; -fx-font-weight:bold; -fx-padding:8 14; -fx-background-radius:8;"
            + (ok ? " -fx-background-color:#E8F5E9; -fx-text-fill:#2E7D32;"
                  : " -fx-background-color:#FFEBEE; -fx-text-fill:#C62828;"));
    }

    private Region sp3() { Region r = new Region(); HBox.setHgrow(r, Priority.ALWAYS); return r; }

    private javafx.beans.property.SimpleStringProperty prop(String s) {
        return new javafx.beans.property.SimpleStringProperty(s != null ? s : "");
    }

    private String nvl(String s)  { return s != null && !s.isBlank() ? s : "—"; }
    private String nvl2(String s) { return s != null ? s : ""; }

    private boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, msg, ButtonType.OK, ButtonType.CANCEL);
        a.setHeaderText(null); return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }
    private void alerte(String msg) { new Alert(Alert.AlertType.WARNING, msg).showAndWait(); }
    private void info(String msg)   { new Alert(Alert.AlertType.INFORMATION, msg).showAndWait(); }
}
