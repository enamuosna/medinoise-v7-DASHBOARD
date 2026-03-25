package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class BonCommande {
    private int id;
    private String numero;
    private int fournisseurId;
    private String fournisseurNom;
    private int demandeurId;
    private String demandeurNom;
    private int ordinateurId;
    private String ordinateurNom;
    private LocalDateTime dateCommande;
    private LocalDate dateLivraisonPrevue;
    private Statut statut = Statut.BROUILLON;
    private BigDecimal montantHt   = BigDecimal.ZERO;
    private BigDecimal montantTva  = BigDecimal.ZERO;
    private BigDecimal montantTtc  = BigDecimal.ZERO;
    private String conditionsPaiement;
    private String lieuLivraison;
    private String observations;
    private Integer demandeId;
    private List<LigneCommande> lignes = new ArrayList<>();

    public enum Statut {
        BROUILLON("Brouillon","#7A6255"),
        ENVOYE("Envoyé","#1565C0"),
        PARTIELLEMENT_LIVRE("Partiel.","#E65100"),
        LIVRE("Livré","#2E7D32"),
        ANNULE("Annulé","#C62828");
        private final String libelle; private final String couleur;
        Statut(String l,String c){libelle=l;couleur=c;}
        public String getLibelle(){return libelle;}
        public String getCouleur(){return couleur;}
    }

    public void recalculer() {
        montantHt=BigDecimal.ZERO; montantTva=BigDecimal.ZERO; montantTtc=BigDecimal.ZERO;
        for(LigneCommande l:lignes){
            montantHt=montantHt.add(l.getMontantHt());
            montantTva=montantTva.add(l.getMontantTva());
            montantTtc=montantTtc.add(l.getMontantTtc());
        }
    }

    // Getters/Setters
    public int getId(){return id;} public void setId(int i){id=i;}
    public String getNumero(){return numero;} public void setNumero(String n){numero=n;}
    public int getFournisseurId(){return fournisseurId;} public void setFournisseurId(int f){fournisseurId=f;}
    public String getFournisseurNom(){return fournisseurNom;} public void setFournisseurNom(String f){fournisseurNom=f;}
    public int getDemandeurId(){return demandeurId;} public void setDemandeurId(int d){demandeurId=d;}
    public String getDemandeurNom(){return demandeurNom;} public void setDemandeurNom(String d){demandeurNom=d;}
    public int getOrdinateurId(){return ordinateurId;} public void setOrdinateurId(int o){ordinateurId=o;}
    public String getOrdinateurNom(){return ordinateurNom;} public void setOrdinateurNom(String o){ordinateurNom=o;}
    public LocalDateTime getDateCommande(){return dateCommande;} public void setDateCommande(LocalDateTime d){dateCommande=d;}
    public LocalDate getDateLivraisonPrevue(){return dateLivraisonPrevue;} public void setDateLivraisonPrevue(LocalDate d){dateLivraisonPrevue=d;}
    public Statut getStatut(){return statut;} public void setStatut(Statut s){statut=s;}
    public BigDecimal getMontantHt(){return montantHt;} public void setMontantHt(BigDecimal m){montantHt=m;}
    public BigDecimal getMontantTva(){return montantTva;} public void setMontantTva(BigDecimal m){montantTva=m;}
    public BigDecimal getMontantTtc(){return montantTtc;} public void setMontantTtc(BigDecimal m){montantTtc=m;}
    public String getConditionsPaiement(){return conditionsPaiement;} public void setConditionsPaiement(String c){conditionsPaiement=c;}
    public String getLieuLivraison(){return lieuLivraison;} public void setLieuLivraison(String l){lieuLivraison=l;}
    public String getObservations(){return observations;} public void setObservations(String o){observations=o;}
    public Integer getDemandeId(){return demandeId;} public void setDemandeId(Integer d){demandeId=d;}
    public List<LigneCommande> getLignes(){return lignes;} public void setLignes(List<LigneCommande> l){lignes=l;}
}
