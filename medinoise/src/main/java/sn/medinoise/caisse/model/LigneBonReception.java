package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class LigneBonReception {
    private int id;
    private int brId;
    private int produitId;
    private String produitNom;
    private Integer lcId;                    // lien vers ligne_commande
    private BigDecimal quantiteRecue;
    private BigDecimal quantiteConforme;
    private BigDecimal prixUnitaireHt;
    private BigDecimal tvaTaux = BigDecimal.valueOf(18);
    private String observations;

    public BigDecimal getMontantHt() {
        if (quantiteConforme == null || prixUnitaireHt == null) return BigDecimal.ZERO;
        return quantiteConforme.multiply(prixUnitaireHt).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getMontantTtc() {
        BigDecimal ht = getMontantHt();
        BigDecimal coeff = BigDecimal.ONE.add(tvaTaux.divide(BigDecimal.valueOf(100)));
        return ht.multiply(coeff).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getEcart() {
        if (quantiteRecue == null || quantiteConforme == null) return BigDecimal.ZERO;
        return quantiteRecue.subtract(quantiteConforme);
    }

    public int getId()                          { return id; }
    public void setId(int id)                   { this.id = id; }
    public int getBrId()                        { return brId; }
    public void setBrId(int b)                  { this.brId = b; }
    public int getProduitId()                   { return produitId; }
    public void setProduitId(int p)             { this.produitId = p; }
    public String getProduitNom()               { return produitNom; }
    public void setProduitNom(String p)         { this.produitNom = p; }
    public Integer getLcId()                    { return lcId; }
    public void setLcId(Integer l)              { this.lcId = l; }
    public BigDecimal getQuantiteRecue()        { return quantiteRecue; }
    public void setQuantiteRecue(BigDecimal q)  { this.quantiteRecue = q; }
    public BigDecimal getQuantiteConforme()     { return quantiteConforme; }
    public void setQuantiteConforme(BigDecimal q){ this.quantiteConforme = q; }
    public BigDecimal getPrixUnitaireHt()       { return prixUnitaireHt; }
    public void setPrixUnitaireHt(BigDecimal p) { this.prixUnitaireHt = p; }
    public BigDecimal getTvaTaux()              { return tvaTaux; }
    public void setTvaTaux(BigDecimal t)        { this.tvaTaux = t; }
    public String getObservations()             { return observations; }
    public void setObservations(String o)       { this.observations = o; }
}
