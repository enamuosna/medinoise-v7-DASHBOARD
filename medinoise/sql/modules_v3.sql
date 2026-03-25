-- ================================================================
--  LA MÉDINOISE v3 — Modules Comptabilité, Stock, Demandes, Dashboard
-- ================================================================

-- ── Fournisseurs (compléter si absent)
ALTER TABLE fournisseurs ADD COLUMN IF NOT EXISTS actif BOOLEAN NOT NULL DEFAULT TRUE;

-- ── DEMANDES D'APPROVISIONNEMENT (Service Demandeur)
CREATE TABLE IF NOT EXISTS demandes_appro (
    id               SERIAL PRIMARY KEY,
    numero           VARCHAR(30) UNIQUE NOT NULL,
    demandeur_id     INTEGER NOT NULL REFERENCES utilisateurs(id),
    service          VARCHAR(100),
    date_demande     TIMESTAMP NOT NULL DEFAULT NOW(),
    date_besoin      DATE,
    statut           VARCHAR(30) NOT NULL DEFAULT 'EN_ATTENTE',
    -- EN_ATTENTE | APPROUVEE | REJETEE | EN_COMMANDE | LIVREE | ANNULEE
    priorite         VARCHAR(20) NOT NULL DEFAULT 'NORMALE', -- URGENTE | NORMALE | BASSE
    motif            TEXT,
    observations     TEXT,
    ordonnateur_id   INTEGER REFERENCES utilisateurs(id),
    date_traitement  TIMESTAMP
);

CREATE TABLE IF NOT EXISTS lignes_demande (
    id              SERIAL PRIMARY KEY,
    demande_id      INTEGER NOT NULL REFERENCES demandes_appro(id) ON DELETE CASCADE,
    produit_id      INTEGER NOT NULL REFERENCES produits(id),
    quantite_demandee   NUMERIC(12,3) NOT NULL,
    quantite_accordee   NUMERIC(12,3),
    unite           VARCHAR(20) NOT NULL DEFAULT 'KG',
    prix_unitaire_estime NUMERIC(10,2),
    observations    TEXT
);

-- ── BONS DE COMMANDE (Ordonnateur → Fournisseur)
DROP TABLE IF EXISTS lignes_commande CASCADE;
DROP TABLE IF EXISTS bons_commande CASCADE;

CREATE TABLE IF NOT EXISTS bons_commande (
    id                    SERIAL PRIMARY KEY,
    numero                VARCHAR(30) UNIQUE NOT NULL,
    fournisseur_id        INTEGER NOT NULL REFERENCES fournisseurs(id),
    demandeur_id          INTEGER REFERENCES utilisateurs(id),
    ordonnateur_id        INTEGER NOT NULL REFERENCES utilisateurs(id),
    date_commande         TIMESTAMP NOT NULL DEFAULT NOW(),
    date_livraison_prevue DATE,
    statut                VARCHAR(30) NOT NULL DEFAULT 'BROUILLON',
    -- BROUILLON | ENVOYE | PARTIELLEMENT_LIVRE | LIVRE | ANNULE
    montant_ht            NUMERIC(12,2) NOT NULL DEFAULT 0,
    montant_tva           NUMERIC(12,2) NOT NULL DEFAULT 0,
    montant_ttc           NUMERIC(12,2) NOT NULL DEFAULT 0,
    conditions_paiement   VARCHAR(100),
    lieu_livraison        VARCHAR(200),
    observations          TEXT,
    demande_id            INTEGER REFERENCES demandes_appro(id)
);

CREATE TABLE IF NOT EXISTS lignes_commande (
    id              SERIAL PRIMARY KEY,
    bc_id           INTEGER NOT NULL REFERENCES bons_commande(id) ON DELETE CASCADE,
    produit_id      INTEGER NOT NULL REFERENCES produits(id),
    designation     VARCHAR(200),
    quantite        NUMERIC(12,3) NOT NULL,
    quantite_livree NUMERIC(12,3) NOT NULL DEFAULT 0,
    prix_unitaire_ht NUMERIC(10,2) NOT NULL,
    tva_taux        NUMERIC(5,2) NOT NULL DEFAULT 18,
    montant_ht      NUMERIC(12,2) NOT NULL,
    montant_ttc     NUMERIC(12,2) NOT NULL,
    unite           VARCHAR(20) NOT NULL DEFAULT 'KG'
);

-- ── BONS DE RÉCEPTION (Comptable / Magasinier)
CREATE TABLE IF NOT EXISTS bons_reception (
    id              SERIAL PRIMARY KEY,
    numero          VARCHAR(30) UNIQUE NOT NULL,
    bc_id           INTEGER REFERENCES bons_commande(id),
    fournisseur_id  INTEGER NOT NULL REFERENCES fournisseurs(id),
    receptionnaire_id INTEGER NOT NULL REFERENCES utilisateurs(id),
    date_reception  TIMESTAMP NOT NULL DEFAULT NOW(),
    statut          VARCHAR(30) NOT NULL DEFAULT 'VALIDE', -- VALIDE | LITIGE | PARTIEL
    montant_total   NUMERIC(12,2) NOT NULL DEFAULT 0,
    numero_bl_fournisseur VARCHAR(50),
    observations    TEXT
);

CREATE TABLE IF NOT EXISTS lignes_reception (
    id              SERIAL PRIMARY KEY,
    br_id           INTEGER NOT NULL REFERENCES bons_reception(id) ON DELETE CASCADE,
    produit_id      INTEGER NOT NULL REFERENCES produits(id),
    lc_id           INTEGER REFERENCES lignes_commande(id),
    quantite_recue  NUMERIC(12,3) NOT NULL,
    quantite_conforme NUMERIC(12,3) NOT NULL,
    prix_unitaire_ht NUMERIC(10,2) NOT NULL,
    tva_taux        NUMERIC(5,2) NOT NULL DEFAULT 18,
    montant_ht      NUMERIC(12,2) NOT NULL,
    montant_ttc     NUMERIC(12,2) NOT NULL,
    observations    TEXT
);

-- ── FICHES DE STOCK (Magasinier Fichiste)
-- mouvements_stock déjà existant, on l'enrichit
ALTER TABLE mouvements_stock ADD COLUMN IF NOT EXISTS bc_id   INTEGER REFERENCES bons_commande(id);
ALTER TABLE mouvements_stock ADD COLUMN IF NOT EXISTS br_id   INTEGER REFERENCES bons_reception(id);
ALTER TABLE mouvements_stock ADD COLUMN IF NOT EXISTS demande_id INTEGER REFERENCES demandes_appro(id);
ALTER TABLE mouvements_stock ADD COLUMN IF NOT EXISTS libelle  VARCHAR(200);

-- ── INVENTAIRES
CREATE TABLE IF NOT EXISTS inventaires (
    id              SERIAL PRIMARY KEY,
    reference       VARCHAR(30) UNIQUE NOT NULL,
    entrepot_id     INTEGER NOT NULL REFERENCES entrepots(id),
    responsable_id  INTEGER NOT NULL REFERENCES utilisateurs(id),
    date_debut      TIMESTAMP NOT NULL DEFAULT NOW(),
    date_fin        TIMESTAMP,
    statut          VARCHAR(20) NOT NULL DEFAULT 'EN_COURS', -- EN_COURS | VALIDE | ANNULE
    observations    TEXT
);

CREATE TABLE IF NOT EXISTS lignes_inventaire (
    id                  SERIAL PRIMARY KEY,
    inventaire_id       INTEGER NOT NULL REFERENCES inventaires(id) ON DELETE CASCADE,
    produit_id          INTEGER NOT NULL REFERENCES produits(id),
    quantite_theorique  NUMERIC(12,3) NOT NULL DEFAULT 0,
    quantite_physique   NUMERIC(12,3),
    ecart               NUMERIC(12,3) GENERATED ALWAYS AS (quantite_physique - quantite_theorique) STORED,
    observations        TEXT
);

-- ── ÉCRITURES COMPTABLES (Comptable des Matières)
CREATE TABLE IF NOT EXISTS ecritures_comptables (
    id              SERIAL PRIMARY KEY,
    numero          VARCHAR(30) UNIQUE NOT NULL,
    type_ecriture   VARCHAR(50) NOT NULL,
    -- ACHAT | RECEPTION | SORTIE | AJUSTEMENT | INVENTAIRE
    reference_doc   VARCHAR(50),
    date_ecriture   TIMESTAMP NOT NULL DEFAULT NOW(),
    comptable_id    INTEGER NOT NULL REFERENCES utilisateurs(id),
    description     TEXT NOT NULL,
    montant_debit   NUMERIC(12,2) NOT NULL DEFAULT 0,
    montant_credit  NUMERIC(12,2) NOT NULL DEFAULT 0,
    valide          BOOLEAN NOT NULL DEFAULT FALSE,
    observations    TEXT
);

-- ── DONNÉES INITIALES FOURNISSEURS
INSERT INTO fournisseurs (code, nom, adresse, telephone, email) VALUES
    ('F001','Grands Moulins de Dakar','Zone Industrielle, Dakar','33 889 00 00','contact@gmd.sn'),
    ('F002','Soprochim Sénégal','Dakar, Sénégal','33 832 00 00','info@soprochim.sn'),
    ('F003','SONACOS','Diourbel, Sénégal','33 971 11 11','sonacos@sonacos.sn'),
    ('F004','Castel Frères','Dakar, Sénégal','33 849 00 00','castel@castel.sn'),
    ('F005','Marché Sandaga','Dakar, Sénégal','77 000 00 00',NULL)
ON CONFLICT (code) DO NOTHING;

-- ── VUES UTILITAIRES
CREATE OR REPLACE VIEW v_stock_complet AS
SELECT p.id, p.reference, p.designation, f.libelle AS famille,
       c.libelle AS categorie, p.prix_vente_ttc, p.unite_vente,
       COALESCE(s.quantite,0) AS stock_actuel,
       p.stock_alerte,
       COALESCE(s.cout_moyen,0) AS cout_moyen,
       COALESCE(s.quantite,0) * COALESCE(s.cout_moyen,0) AS valeur_stock,
       CASE WHEN COALESCE(s.quantite,0) = 0 THEN 'RUPTURE'
            WHEN COALESCE(s.quantite,0) <= p.stock_alerte THEN 'ALERTE'
            ELSE 'OK' END AS etat_stock
FROM produits p
LEFT JOIN categories c ON c.id = p.categorie_id
LEFT JOIN familles f ON f.id = c.famille_id
LEFT JOIN stocks s ON s.produit_id = p.id AND s.entrepot_id = 1
WHERE p.actif = TRUE;

CREATE OR REPLACE VIEW v_bc_resume AS
SELECT bc.id, bc.numero, bc.date_commande, bc.statut,
       fo.nom AS fournisseur, bc.montant_ttc,
       u1.nom || ' ' || u1.prenom AS ordonnateur,
       u2.nom || ' ' || u2.prenom AS demandeur,
       bc.date_livraison_prevue,
       COUNT(lc.id) AS nb_lignes
FROM bons_commande bc
JOIN fournisseurs fo ON fo.id = bc.fournisseur_id
JOIN utilisateurs u1 ON u1.id = bc.ordonnateur_id
LEFT JOIN utilisateurs u2 ON u2.id = bc.demandeur_id
LEFT JOIN lignes_commande lc ON lc.bc_id = bc.id
GROUP BY bc.id, bc.numero, bc.date_commande, bc.statut, fo.nom,
         bc.montant_ttc, u1.nom, u1.prenom, u2.nom, u2.prenom, bc.date_livraison_prevue;

CREATE OR REPLACE VIEW v_demandes_resume AS
SELECT da.id, da.numero, da.date_demande, da.statut, da.priorite,
       u.nom || ' ' || u.prenom AS demandeur, da.service,
       da.date_besoin,
       COUNT(ld.id) AS nb_articles,
       SUM(ld.quantite_demandee * COALESCE(ld.prix_unitaire_estime,0)) AS montant_estime
FROM demandes_appro da
JOIN utilisateurs u ON u.id = da.demandeur_id
LEFT JOIN lignes_demande ld ON ld.demande_id = da.id
GROUP BY da.id, da.numero, da.date_demande, da.statut, da.priorite,
         u.nom, u.prenom, da.service, da.date_besoin;

COMMIT;

-- ================================================================
--  MODULE MAGASINIER FICHISTE — Tables complémentaires
-- ================================================================

-- Table inventaires (si pas déjà créée)
CREATE TABLE IF NOT EXISTS inventaires (
    id              SERIAL PRIMARY KEY,
    reference       VARCHAR(30) UNIQUE NOT NULL,
    entrepot_id     INTEGER NOT NULL REFERENCES entrepots(id),
    responsable_id  INTEGER NOT NULL REFERENCES utilisateurs(id),
    date_debut      TIMESTAMP NOT NULL DEFAULT NOW(),
    date_fin        TIMESTAMP,
    statut          VARCHAR(20) NOT NULL DEFAULT 'EN_COURS',
    observations    TEXT
);

CREATE TABLE IF NOT EXISTS lignes_inventaire (
    id                  SERIAL PRIMARY KEY,
    inventaire_id       INTEGER NOT NULL REFERENCES inventaires(id) ON DELETE CASCADE,
    produit_id          INTEGER NOT NULL REFERENCES produits(id),
    quantite_theorique  NUMERIC(12,3) NOT NULL DEFAULT 0,
    quantite_physique   NUMERIC(12,3),
    observations        TEXT
);

-- Vue résumé inventaire
CREATE OR REPLACE VIEW v_inventaire_ecarts AS
SELECT li.id, li.inventaire_id, p.reference, p.designation,
       li.quantite_theorique,
       li.quantite_physique,
       COALESCE(li.quantite_physique,0) - li.quantite_theorique AS ecart,
       COALESCE(s.cout_moyen,0) AS cout_moyen,
       (COALESCE(li.quantite_physique,0) - li.quantite_theorique) * COALESCE(s.cout_moyen,0) AS valeur_ecart,
       f.libelle AS famille, c.libelle AS categorie
FROM lignes_inventaire li
JOIN produits p ON p.id = li.produit_id
LEFT JOIN stocks s ON s.produit_id = p.id AND s.entrepot_id = 1
LEFT JOIN categories c ON c.id = p.categorie_id
LEFT JOIN familles f ON f.id = c.famille_id;

-- Enrichir mouvements_stock avec libelle si absent
ALTER TABLE mouvements_stock ADD COLUMN IF NOT EXISTS libelle VARCHAR(200);
