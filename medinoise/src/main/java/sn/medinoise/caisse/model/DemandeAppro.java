package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class DemandeAppro {
    private int id;
    private String numero;
    private int demandeurId;
    private String demandeurNom;
    private String service;
    private LocalDateTime dateDemande;
    private LocalDate dateBesoin;
    private Statut statut = Statut.EN_ATTENTE;
    private Priorite priorite = Priorite.NORMALE;
    private String motif;
    private String observations;
    private Integer ordinateurId;
    private String ordinateurNom;
    private LocalDateTime dateTraitement;
    private List<LigneDemande> lignes = new ArrayList<>();

    public enum Statut {
        EN_ATTENTE("En attente","#E65100"),
        APPROUVEE("Approuvée","#2E7D32"),
        REJETEE("Rejetée","#C62828"),
        EN_COMMANDE("En commande","#1565C0"),
        LIVREE("Livrée","#2E7D32"),
        ANNULEE("Annulée","#7A6255");
        private final String libelle; private final String couleur;
        Statut(String l,String c){libelle=l;couleur=c;}
        public String getLibelle(){return libelle;}
        public String getCouleur(){return couleur;}
    }

    public enum Priorite {
        URGENTE("🔴 Urgente"), NORMALE("🟡 Normale"), BASSE("🟢 Basse");
        private final String libelle;
        Priorite(String l){libelle=l;}
        public String getLibelle(){return libelle;}
    }

    public BigDecimal getMontantEstime() {
        return lignes.stream()
            .map(l -> l.getPrixUnitaireEstime() == null ? BigDecimal.ZERO
                : l.getQuantiteDemandee().multiply(l.getPrixUnitaireEstime()))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // Getters/Setters
    public int getId(){return id;} public void setId(int i){id=i;}
    public String getNumero(){return numero;} public void setNumero(String n){numero=n;}
    public int getDemandeurId(){return demandeurId;} public void setDemandeurId(int d){demandeurId=d;}
    public String getDemandeurNom(){return demandeurNom;} public void setDemandeurNom(String d){demandeurNom=d;}
    public String getService(){return service;} public void setService(String s){service=s;}
    public LocalDateTime getDateDemande(){return dateDemande;} public void setDateDemande(LocalDateTime d){dateDemande=d;}
    public LocalDate getDateBesoin(){return dateBesoin;} public void setDateBesoin(LocalDate d){dateBesoin=d;}
    public Statut getStatut(){return statut;} public void setStatut(Statut s){statut=s;}
    public Priorite getPriorite(){return priorite;} public void setPriorite(Priorite p){priorite=p;}
    public String getMotif(){return motif;} public void setMotif(String m){motif=m;}
    public String getObservations(){return observations;} public void setObservations(String o){observations=o;}
    public Integer getOrdinateurId(){return ordinateurId;} public void setOrdinateurId(Integer o){ordinateurId=o;}
    public String getOrdinateurNom(){return ordinateurNom;} public void setOrdinateurNom(String o){ordinateurNom=o;}
    public LocalDateTime getDateTraitement(){return dateTraitement;} public void setDateTraitement(LocalDateTime d){dateTraitement=d;}
    public List<LigneDemande> getLignes(){return lignes;} public void setLignes(List<LigneDemande> l){lignes=l;}
}
