package sn.medinoise.caisse.model;

public class Fournisseur {
    private int id;
    private String code;
    private String nom;
    private String adresse;
    private String telephone;
    private String email;
    private String ninea;
    private String rc;
    private boolean actif = true;

    public Fournisseur(){}
    public Fournisseur(int id, String code, String nom){this.id=id;this.code=code;this.nom=nom;}
    @Override public String toString(){return code + " — " + nom;}

    public int getId(){return id;} public void setId(int i){id=i;}
    public String getCode(){return code;} public void setCode(String c){code=c;}
    public String getNom(){return nom;} public void setNom(String n){nom=n;}
    public String getAdresse(){return adresse;} public void setAdresse(String a){adresse=a;}
    public String getTelephone(){return telephone;} public void setTelephone(String t){telephone=t;}
    public String getEmail(){return email;} public void setEmail(String e){email=e;}
    public String getNinea(){return ninea;} public void setNinea(String n){ninea=n;}
    public String getRc(){return rc;} public void setRc(String r){rc=r;}
    public boolean isActif(){return actif;} public void setActif(boolean a){actif=a;}
}
