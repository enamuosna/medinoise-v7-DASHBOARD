package sn.medinoise.caisse.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Ligne d'inventaire : un produit avec sa quantité théorique et physique */
public class LigneInventaire {
    private int id;
    private int inventaireId;
    private int produitId;
    private String produitRef;
    private String produitNom;
    private String familleNom;
    private String categorieNom;
    private BigDecimal quantiteTheorique = BigDecimal.ZERO;
    private BigDecimal quantitePhysique;          // null = non comptée
    private BigDecimal coutMoyen = BigDecimal.ZERO;
    private String observations;

    public BigDecimal getEcart() {
        if (quantitePhysique == null) return BigDecimal.ZERO;
        return quantitePhysique.subtract(quantiteTheorique);
    }

    public BigDecimal getValeurEcart() {
        return getEcart().multiply(coutMoyen).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean isComptee() { return quantitePhysique != null; }

    public boolean isEnEcart() {
        return isComptee() && getEcart().compareTo(BigDecimal.ZERO) != 0;
    }

    public int getId()                              { return id; }
    public void setId(int i)                        { id = i; }
    public int getInventaireId()                    { return inventaireId; }
    public void setInventaireId(int i)              { inventaireId = i; }
    public int getProduitId()                       { return produitId; }
    public void setProduitId(int p)                 { produitId = p; }
    public String getProduitRef()                   { return produitRef; }
    public void setProduitRef(String r)             { produitRef = r; }
    public String getProduitNom()                   { return produitNom; }
    public void setProduitNom(String n)             { produitNom = n; }
    public String getFamilleNom()                   { return familleNom; }
    public void setFamilleNom(String f)             { familleNom = f; }
    public String getCategorieNom()                 { return categorieNom; }
    public void setCategorieNom(String c)           { categorieNom = c; }
    public BigDecimal getQuantiteTheorique()        { return quantiteTheorique; }
    public void setQuantiteTheorique(BigDecimal q)  { quantiteTheorique = q; }
    public BigDecimal getQuantitePhysique()         { return quantitePhysique; }
    public void setQuantitePhysique(BigDecimal q)   { quantitePhysique = q; }
    public BigDecimal getCoutMoyen()                { return coutMoyen; }
    public void setCoutMoyen(BigDecimal c)          { coutMoyen = c; }
    public String getObservations()                 { return observations; }
    public void setObservations(String o)           { observations = o; }
}
