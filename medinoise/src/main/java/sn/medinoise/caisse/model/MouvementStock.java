package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class MouvementStock {
    private int id;
    private int produitId;
    private String produitNom;
    private String produitRef;
    private int entrepotId;
    private String entrepotNom;
    private TypeMouvement typeMouvement;
    private BigDecimal quantite;
    private BigDecimal quantiteAvant;
    private BigDecimal quantiteApres;
    private BigDecimal coutUnitaire;
    private String referenceDoc;
    private int utilisateurId;
    private String utilisateurNom;
    private LocalDateTime dateMouvement;
    private String libelle;
    private String observations;

    public enum TypeMouvement {
        ENTREE_ACHAT("Entrée Achat","#2E7D32","+"),
        ENTREE_RETOUR("Retour Fournisseur","#1565C0","+"),
        SORTIE_VENTE("Sortie Vente","#C62828","−"),
        SORTIE_TRANSFERT("Sortie Transfert","#E65100","−"),
        AJUSTEMENT_POSITIF("Ajustement +","#00897B","+"),
        AJUSTEMENT_NEGATIF("Ajustement −","#F57C00","−"),
        TRANSFERT_INTERNE("Transfert Int.","#7B1FA2","↔");
        private final String libelle,couleur,signe;
        TypeMouvement(String l,String c,String s){libelle=l;couleur=c;signe=s;}
        public String getLibelle(){return libelle;}
        public String getCouleur(){return couleur;}
        public String getSigne(){return signe;}
        public boolean isEntree(){return signe.equals("+");}
    }

    public int getId(){return id;} public void setId(int i){id=i;}
    public int getProduitId(){return produitId;} public void setProduitId(int p){produitId=p;}
    public String getProduitNom(){return produitNom;} public void setProduitNom(String p){produitNom=p;}
    public String getProduitRef(){return produitRef;} public void setProduitRef(String p){produitRef=p;}
    public int getEntrepotId(){return entrepotId;} public void setEntrepotId(int e){entrepotId=e;}
    public String getEntrepotNom(){return entrepotNom;} public void setEntrepotNom(String e){entrepotNom=e;}
    public TypeMouvement getTypeMouvement(){return typeMouvement;} public void setTypeMouvement(TypeMouvement t){typeMouvement=t;}
    public BigDecimal getQuantite(){return quantite;} public void setQuantite(BigDecimal q){quantite=q;}
    public BigDecimal getQuantiteAvant(){return quantiteAvant;} public void setQuantiteAvant(BigDecimal q){quantiteAvant=q;}
    public BigDecimal getQuantiteApres(){return quantiteApres;} public void setQuantiteApres(BigDecimal q){quantiteApres=q;}
    public BigDecimal getCoutUnitaire(){return coutUnitaire;} public void setCoutUnitaire(BigDecimal c){coutUnitaire=c;}
    public String getReferenceDoc(){return referenceDoc;} public void setReferenceDoc(String r){referenceDoc=r;}
    public int getUtilisateurId(){return utilisateurId;} public void setUtilisateurId(int u){utilisateurId=u;}
    public String getUtilisateurNom(){return utilisateurNom;} public void setUtilisateurNom(String u){utilisateurNom=u;}
    public LocalDateTime getDateMouvement(){return dateMouvement;} public void setDateMouvement(LocalDateTime d){dateMouvement=d;}
    public String getLibelle(){return libelle;} public void setLibelle(String l){libelle=l;}
    public String getObservations(){return observations;} public void setObservations(String o){observations=o;}
}
