package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Fiche d'inventaire physique — Magasinier Fichiste */
public class Inventaire {
    private int id;
    private String reference;
    private int entrepotId;
    private String entrepotNom;
    private int responsableId;
    private String responsableNom;
    private LocalDateTime dateDebut;
    private LocalDateTime dateFin;
    private Statut statut = Statut.EN_COURS;
    private String observations;
    private List<LigneInventaire> lignes = new ArrayList<>();

    public enum Statut {
        EN_COURS("En cours", "#E65100"),
        VALIDE("Validé",    "#2E7D32"),
        ANNULE("Annulé",    "#7A6255");
        private final String libelle, couleur;
        Statut(String l, String c) { libelle = l; couleur = c; }
        public String getLibelle() { return libelle; }
        public String getCouleur() { return couleur; }
    }

    /** Nombre d'écarts non nuls */
    public long getNbEcarts() {
        return lignes.stream()
            .filter(l -> l.getEcart().compareTo(BigDecimal.ZERO) != 0)
            .count();
    }

    /** Valeur totale des écarts (abs) */
    public BigDecimal getValeurEcarts() {
        return lignes.stream()
            .map(l -> l.getValeurEcart().abs())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public int getId()                            { return id; }
    public void setId(int i)                      { id = i; }
    public String getReference()                  { return reference; }
    public void setReference(String r)            { reference = r; }
    public int getEntrepotId()                    { return entrepotId; }
    public void setEntrepotId(int e)              { entrepotId = e; }
    public String getEntrepotNom()                { return entrepotNom; }
    public void setEntrepotNom(String e)          { entrepotNom = e; }
    public int getResponsableId()                 { return responsableId; }
    public void setResponsableId(int r)           { responsableId = r; }
    public String getResponsableNom()             { return responsableNom; }
    public void setResponsableNom(String r)       { responsableNom = r; }
    public LocalDateTime getDateDebut()           { return dateDebut; }
    public void setDateDebut(LocalDateTime d)     { dateDebut = d; }
    public LocalDateTime getDateFin()             { return dateFin; }
    public void setDateFin(LocalDateTime d)       { dateFin = d; }
    public Statut getStatut()                     { return statut; }
    public void setStatut(Statut s)               { statut = s; }
    public String getObservations()               { return observations; }
    public void setObservations(String o)         { observations = o; }
    public List<LigneInventaire> getLignes()      { return lignes; }
    public void setLignes(List<LigneInventaire> l){ lignes = l; }
}
