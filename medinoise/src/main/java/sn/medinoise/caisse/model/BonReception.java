package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Bon de Réception — réception physique d'une livraison fournisseur */
public class BonReception {
    private int id;
    private String numero;
    private Integer bcId;
    private String bcNumero;
    private int fournisseurId;
    private String fournisseurNom;
    private int receptionnaireId;
    private String receptionnaireNom;
    private LocalDateTime dateReception;
    private Statut statut = Statut.VALIDE;
    private BigDecimal montantTotal = BigDecimal.ZERO;
    private String numeroBLFournisseur;
    private String observations;
    private List<LigneBonReception> lignes = new ArrayList<>();

    public enum Statut {
        VALIDE("Validé", "#2E7D32"),
        LITIGE("Litige", "#C62828"),
        PARTIEL("Partiel", "#E65100");

        private final String libelle, couleur;
        Statut(String l, String c) { libelle = l; couleur = c; }
        public String getLibelle() { return libelle; }
        public String getCouleur() { return couleur; }
    }

    public void recalculer() {
        montantTotal = lignes.stream()
            .map(LigneBonReception::getMontantTtc)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // Getters / Setters
    public int getId()                              { return id; }
    public void setId(int id)                       { this.id = id; }
    public String getNumero()                       { return numero; }
    public void setNumero(String n)                 { this.numero = n; }
    public Integer getBcId()                        { return bcId; }
    public void setBcId(Integer b)                  { this.bcId = b; }
    public String getBcNumero()                     { return bcNumero; }
    public void setBcNumero(String b)               { this.bcNumero = b; }
    public int getFournisseurId()                   { return fournisseurId; }
    public void setFournisseurId(int f)             { this.fournisseurId = f; }
    public String getFournisseurNom()               { return fournisseurNom; }
    public void setFournisseurNom(String f)         { this.fournisseurNom = f; }
    public int getReceptionnaireId()                { return receptionnaireId; }
    public void setReceptionnaireId(int r)          { this.receptionnaireId = r; }
    public String getReceptionnaireNom()            { return receptionnaireNom; }
    public void setReceptionnaireNom(String r)      { this.receptionnaireNom = r; }
    public LocalDateTime getDateReception()         { return dateReception; }
    public void setDateReception(LocalDateTime d)   { this.dateReception = d; }
    public Statut getStatut()                       { return statut; }
    public void setStatut(Statut s)                 { this.statut = s; }
    public BigDecimal getMontantTotal()             { return montantTotal; }
    public void setMontantTotal(BigDecimal m)       { this.montantTotal = m; }
    public String getNumeroBLFournisseur()          { return numeroBLFournisseur; }
    public void setNumeroBLFournisseur(String n)    { this.numeroBLFournisseur = n; }
    public String getObservations()                 { return observations; }
    public void setObservations(String o)           { this.observations = o; }
    public List<LigneBonReception> getLignes()      { return lignes; }
    public void setLignes(List<LigneBonReception> l){ this.lignes = l; }
}
