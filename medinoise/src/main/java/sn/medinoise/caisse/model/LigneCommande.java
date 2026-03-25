package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class LigneCommande {
    private int id;
    private int bcId;
    private int produitId;
    private String designation;
    private BigDecimal quantite       = BigDecimal.ZERO;
    private BigDecimal quantiteLivree = BigDecimal.ZERO;
    private BigDecimal prixUnitaireHt = BigDecimal.ZERO;
    private BigDecimal tvaTaux        = new BigDecimal("18");
    private String unite              = "KG";

    public BigDecimal getMontantHt() {
        return prixUnitaireHt.multiply(quantite).setScale(2, RoundingMode.HALF_UP);
    }
    public BigDecimal getMontantTva() {
        return getMontantHt().multiply(tvaTaux).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
    public BigDecimal getMontantTtc() {
        return getMontantHt().add(getMontantTva());
    }
    public BigDecimal getQuantiteRestante() {
        return quantite.subtract(quantiteLivree).max(BigDecimal.ZERO);
    }

    public int getId(){return id;} public void setId(int i){id=i;}
    public int getBcId(){return bcId;} public void setBcId(int b){bcId=b;}
    public int getProduitId(){return produitId;} public void setProduitId(int p){produitId=p;}
    public String getDesignation(){return designation;} public void setDesignation(String d){designation=d;}
    public BigDecimal getQuantite(){return quantite;} public void setQuantite(BigDecimal q){quantite=q;}
    public BigDecimal getQuantiteLivree(){return quantiteLivree;} public void setQuantiteLivree(BigDecimal q){quantiteLivree=q;}
    public BigDecimal getPrixUnitaireHt(){return prixUnitaireHt;} public void setPrixUnitaireHt(BigDecimal p){prixUnitaireHt=p;}
    public BigDecimal getTvaTaux(){return tvaTaux;} public void setTvaTaux(BigDecimal t){tvaTaux=t;}
    public String getUnite(){return unite;} public void setUnite(String u){unite=u;}
}
