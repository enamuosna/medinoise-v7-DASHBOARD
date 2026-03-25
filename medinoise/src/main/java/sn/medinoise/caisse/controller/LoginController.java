package sn.medinoise.caisse.controller;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sn.medinoise.caisse.dao.CaisseDAO;
import sn.medinoise.caisse.dao.UtilisateurDAO;
import sn.medinoise.caisse.model.Caisse;
import sn.medinoise.caisse.model.SessionCaisse;
import sn.medinoise.caisse.model.Utilisateur;
import sn.medinoise.caisse.session.SessionManager;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * Contrôleur de connexion — routage multi-rôles
 * ─────────────────────────────────────────────────────────────────────
 *  CAISSIER                  → caisse.fxml      (sélection caisse requise)
 *  RESPONSABLE_CAISSE        → caisse.fxml      (sélection caisse requise)
 *  ORDONNATEUR_MATIERES      → comptabilite.fxml
 *  COMPTABLE_MATIERES        → comptabilite.fxml
 *  MAGASINIER_FICHISTE       → magasin.fxml
 *  SERVICE_DEMANDEUR         → demande.fxml
 *  ADMIN                     → dashboard.fxml   (vue consolidée)
 */
public class LoginController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(LoginController.class);

    @FXML private TextField     tfMatricule;
    @FXML private PasswordField pfMotDePasse;
    @FXML private ComboBox<Caisse> cbCaisse;
    @FXML private VBox          vbCaisseZone;
    @FXML private Label         lblErreur;
    @FXML private Label         lblRoleInfo;

    private final UtilisateurDAO utilisateurDAO = new UtilisateurDAO();
    private final CaisseDAO      caisseDAO      = new CaisseDAO();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        List<Caisse> caisses = caisseDAO.findActives();
        cbCaisse.setItems(FXCollections.observableArrayList(caisses));
        if (!caisses.isEmpty()) cbCaisse.setValue(caisses.get(0));
        tfMatricule.requestFocus();
        // Masquer la zone caisse par défaut
        if (vbCaisseZone != null) {
            vbCaisseZone.setVisible(false);
            vbCaisseZone.setManaged(false);
        }
    }

    @FXML
    private void onConnexion() {
        String matricule = tfMatricule.getText().trim();
        String mdp       = pfMotDePasse.getText();
        if (matricule.isEmpty() || mdp.isEmpty()) {
            afficherErreur("Veuillez renseigner votre matricule et mot de passe.");
            return;
        }
        Optional<Utilisateur> optUser = utilisateurDAO.authentifier(matricule, mdp);
        if (optUser.isEmpty()) {
            afficherErreur("Matricule ou mot de passe incorrect.");
            pfMotDePasse.clear();
            pfMotDePasse.requestFocus();
            return;
        }
        Utilisateur user = optUser.get();
        if (!user.isActif()) {
            afficherErreur("Ce compte est désactivé. Contactez l'administrateur.");
            return;
        }

        SessionManager sm = SessionManager.getInstance();
        sm.setUtilisateurConnecte(user);

        switch (user.getRole()) {
            case CAISSIER, RESPONSABLE_CAISSE -> routerVersCaisse(user, sm);
            case ADMIN                        -> routerVersDashboard();
            case ORDONNATEUR_MATIERES,
                 COMPTABLE_MATIERES           -> routerVersComptabilite();
            case MAGASINIER_FICHISTE          -> routerVersMagasin();
            case SERVICE_DEMANDEUR            -> routerVersDemande();
            default -> afficherErreur("Rôle non reconnu : " + user.getRole().name());
        }
    }

    // ─────────────────────────────────────────────────────────
    //  ROUTAGES
    // ─────────────────────────────────────────────────────────
    private void routerVersCaisse(Utilisateur user, SessionManager sm) {
        // Afficher la zone caisse si elle était masquée
        if (vbCaisseZone != null && !vbCaisseZone.isVisible()) {
            vbCaisseZone.setVisible(true);
            vbCaisseZone.setManaged(true);
            if (lblRoleInfo != null)
                lblRoleInfo.setText("✓ " + user.getRole().getLibelle()
                    + " — choisissez votre caisse et reconnectez-vous");
            masquerErreur();
            return;
        }
        Caisse caisse = cbCaisse.getValue();
        if (caisse == null) { afficherErreur("Veuillez sélectionner une caisse."); return; }

        Optional<SessionCaisse> sessExist = caisseDAO.findSessionOuverte(caisse.getId());
        int sessionId;
        if (sessExist.isPresent()) {
            sessionId = sessExist.get().getId();
        } else {
            BigDecimal fond = demanderFond();
            sessionId = caisseDAO.ouvrirSession(caisse.getId(), user.getId(), fond);
            if (sessionId < 0) { afficherErreur("Impossible d'ouvrir une session caisse."); return; }
        }
        sm.setCaisseCourante(caisse);
        SessionCaisse sess = new SessionCaisse();
        sess.setId(sessionId); sess.setCaisseId(caisse.getId()); sess.setUtilisateurId(user.getId());
        sm.setSessionCaisse(sess);
        ouvrir("/sn/medinoise/caisse/fxml/caisse.fxml", "La Médinoise — " + caisse.getNom(), true);
    }

    private void routerVersDashboard() {
        ouvrir("/sn/medinoise/caisse/fxml/dashboard.fxml",
            "La Médinoise — Tableau de Bord", true);
    }

    private void routerVersComptabilite() {
        ouvrir("/sn/medinoise/caisse/fxml/comptabilite.fxml",
            "La Médinoise — Comptabilité des Matières", true);
    }

    private void routerVersMagasin() {
        ouvrir("/sn/medinoise/caisse/fxml/magasin.fxml",
            "La Médinoise — Magasin / Stock", true);
    }

    private void routerVersDemande() {
        ouvrir("/sn/medinoise/caisse/fxml/demande.fxml",
            "La Médinoise — Demande d'Approvisionnement", true);
    }

    private void ouvrir(String fxmlPath, String titre, boolean maximize) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlPath));
            Scene scene = new Scene(loader.load());
            Stage stage = (Stage) tfMatricule.getScene().getWindow();
            stage.setScene(scene);
            stage.setTitle(titre);
            if (maximize) stage.setMaximized(true);
        } catch (IOException e) {
            log.error("Ouverture {} : {}", fxmlPath, e.getMessage(), e);
            afficherErreur("Erreur technique : " + e.getMessage());
        }
    }

    private BigDecimal demanderFond() {
        TextInputDialog dlg = new TextInputDialog("0");
        dlg.setTitle("Ouverture de caisse");
        dlg.setHeaderText("Fond de caisse initial");
        dlg.setContentText("Montant en FCFA :");
        dlg.getDialogPane().getStylesheets().add(
            getClass().getResource("/sn/medinoise/caisse/css/medinoise.css").toExternalForm());
        return dlg.showAndWait().map(s -> {
            try { return new BigDecimal(s.trim()); }
            catch (Exception e) { return BigDecimal.ZERO; }
        }).orElse(BigDecimal.ZERO);
    }

    private void afficherErreur(String msg) {
        lblErreur.setText("⚠  " + msg);
        lblErreur.setVisible(true);
        lblErreur.setManaged(true);
    }

    private void masquerErreur() {
        lblErreur.setVisible(false);
        lblErreur.setManaged(false);
    }
}
