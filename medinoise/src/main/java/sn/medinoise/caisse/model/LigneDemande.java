package sn.medinoise.caisse.model;

import java.math.BigDecimal;

public class LigneDemande {
    private int id;
    private int demandeId;
    private int produitId;
    private String produitNom;
    private BigDecimal quantiteDemandee = BigDecimal.ZERO;
    private BigDecimal quantiteAccordee;
    private String unite = "KG";
    private BigDecimal prixUnitaireEstime;
    private String observations;

    public int getId(){return id;} public void setId(int i){id=i;}
    public int getDemandeId(){return demandeId;} public void setDemandeId(int d){demandeId=d;}
    public int getProduitId(){return produitId;} public void setProduitId(int p){produitId=p;}
    public String getProduitNom(){return produitNom;} public void setProduitNom(String p){produitNom=p;}
    public BigDecimal getQuantiteDemandee(){return quantiteDemandee;} public void setQuantiteDemandee(BigDecimal q){quantiteDemandee=q;}
    public BigDecimal getQuantiteAccordee(){return quantiteAccordee;} public void setQuantiteAccordee(BigDecimal q){quantiteAccordee=q;}
    public String getUnite(){return unite;} public void setUnite(String u){unite=u;}
    public BigDecimal getPrixUnitaireEstime(){return prixUnitaireEstime;} public void setPrixUnitaireEstime(BigDecimal p){prixUnitaireEstime=p;}
    public String getObservations(){return observations;} public void setObservations(String o){observations=o;}
}
