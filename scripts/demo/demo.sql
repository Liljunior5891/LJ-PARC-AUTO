-- Restaurant de demonstration : efface puis recree ses donnees, en une seule transaction.
-- Lance par demo.sh, qui fournit :creer, :mdp et les images (table temporaire demo_image).
-- Ne touche que l'entreprise marquee entreprise.demo.

create temp table demo_cible on commit drop as select id from entreprise where demo;

do $$
begin
    if not exists (select 1 from demo_cible) and current_setting('demo.creer') <> 'oui' then
        raise exception 'Aucune entreprise de demonstration : rien n''a ete modifie';
    end if;
end $$;

with n as (
    insert into entreprise (nom, pays, telephone, email, statut, demo, cree_le, cree_par, modifie_le, modifie_par, version)
    select 'Le Baobab Nova (démo)', 'Togo', '+228 00 00 00 00', 'contact@demo.nova', 'ACTIVE', true, now(), 'demo', now(), 'demo', 0
    where not exists (select 1 from demo_cible)
    returning id)
insert into demo_cible select id from n;

-- Les codes QR des tables gardent leur jeton d'une remise a zero a l'autre.
create temp table demo_jeton on commit drop as
select nom, jeton_qr from pdv_table where entreprise_id = (select id from demo_cible);

-- Effacement : plusieurs passages, car les tables dependent les unes des autres.
-- Le journal d'activite et les registres sont proteges par la base : ils restent.
do $$
declare
    e bigint := (select id from demo_cible);
    t text;
    restantes text[];
    bloquees text[];
begin
    select array_agg(c.table_name::text) into restantes
    from information_schema.columns c
    join information_schema.tables b on b.table_schema = c.table_schema and b.table_name = c.table_name
    where c.table_schema = 'public' and c.column_name = 'entreprise_id' and b.table_type = 'BASE TABLE'
      and c.table_name not in ('utilisateur', 'journal_activite', 'agc_journal_audit', 'agc_ecriture', 'agc_ligne_registre');
    loop
        bloquees := '{}';
        foreach t in array restantes loop
            begin
                execute format('delete from %I where entreprise_id = $1', t) using e;
            exception when foreign_key_violation then
                bloquees := bloquees || t;
            end;
        end loop;
        exit when cardinality(bloquees) = 0;
        if cardinality(bloquees) = cardinality(restantes) then
            raise exception 'Effacement impossible : %', bloquees;
        end if;
        restantes := bloquees;
    end loop;
end $$;

-- ---------------------------------------------------------------- Entreprise et comptes
insert into parametre_societe (entreprise_id, nom, adresse, ville, pays, telephone, email, taux_tva, format_documents,
                               modele_facture, cree_le, cree_par, modifie_le, modifie_par, version)
select id, 'Le Baobab Nova (démo)', 'Boulevard du Mono', 'Lomé', 'Togo', '+228 00 00 00 00', 'contact@demo.nova', 18, 'A4',
       'CLASSIQUE', now(), 'demo', now(), 'demo', 0
from demo_cible;
insert into entreprise_module (entreprise_id, module, actif, variante, active_le, cree_le, cree_par, modifie_le, modifie_par, version)
select id, 'POINT_DE_VENTE', true, 'RESTAURATION', now(), now(), 'demo', now(), 'demo', 0 from demo_cible;
insert into abo_abonnement (entreprise_id, essai, debut, fin, cree_le, cree_par, modifie_le, modifie_par, version)
select id, true, current_date, current_date + 3650, now(), 'demo', now(), 'demo', 0 from demo_cible;

create temp table demo_compte (email text, prenom text, nom text, role text) on commit drop;
insert into demo_compte values
    ('gerant@demo.nova', 'Afi', 'Mensah', 'GERANT'),
    ('caissier@demo.nova', 'Kossi', 'Agbeko', 'CAISSIER'),
    ('serveur@demo.nova', 'Yawa', 'Lawson', 'SERVEUR');

delete from utilisateur where entreprise_id = (select id from demo_cible) and email not in (select email from demo_compte);
-- Une de ces adresses deja prise par une autre entreprise fait echouer l'insertion : rien n'est modifie.
update utilisateur u
set nom = c.nom, prenom = c.prenom, mot_de_passe = (select hache from demo_mdp), telephone = null, actif = true,
    pin_hash = null, totp_secret = null, totp_actif = false, totp_dernier_pas = null, mot_de_passe_a_changer = false,
    version_jetons = version_jetons + 1, version = coalesce(version, 0) + 1, modifie_le = now(), modifie_par = 'demo'
from demo_compte c
where c.email = u.email and u.entreprise_id = (select id from demo_cible);
insert into utilisateur (entreprise_id, email, mot_de_passe, nom, prenom, actif, cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, c.email, (select hache from demo_mdp), c.nom, c.prenom, true, now(), 'demo', now(), 'demo', 0
from demo_compte c, demo_cible d
where not exists (select 1 from utilisateur u where u.email = c.email and u.entreprise_id = d.id);
delete from utilisateur_role where utilisateur_id in (select id from utilisateur where entreprise_id = (select id from demo_cible));
delete from utilisateur_code_secours where utilisateur_id in (select id from utilisateur where entreprise_id = (select id from demo_cible));
insert into utilisateur_role (utilisateur_id, role)
select u.id, c.role from utilisateur u join demo_compte c on c.email = u.email where u.entreprise_id = (select id from demo_cible);

-- ---------------------------------------------------------------- Carte
create temp table demo_categorie (ordre int, nom text, couleur text, icone text, poste text) on commit drop;
insert into demo_categorie values
    (1, 'Entrées', '#15803d', '🥗', 'CUISINE'), (2, 'Plats', '#c2410c', '🍲', 'CUISINE'),
    (3, 'Grillades', '#9a3412', '🍗', 'CUISINE'), (4, 'Accompagnements', '#a16207', '🍟', 'CUISINE'),
    (5, 'Boissons', '#0369a1', '🥤', 'BAR'), (6, 'Desserts', '#be185d', '🍰', 'CUISINE');
insert into pdv_categorie (entreprise_id, nom, couleur, icone, ordre, poste, actif, cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, c.nom, c.couleur, c.icone, c.ordre, c.poste, true, now(), 'Afi Mensah', now(), 'Afi Mensah', 0
from demo_categorie c, demo_cible d order by c.ordre;

-- poids : frequence dans les ventes ; stock : ce qui reste en rayon ce matin.
create temp table demo_produit (n int, categorie text, nom text, image text, prix int, achat int, unite text, stock int, poids int) on commit drop;
insert into demo_produit values
    (1, 'Entrées', 'Salade de tomates', 'salade-tomates', 1000, 350, 'portion', 30, 3),
    (2, 'Entrées', 'Salade d''avocat', 'salade-avocat', 1500, 600, 'portion', 25, 4),
    (3, 'Entrées', 'Nems croustillants', 'nems', 1500, 550, 'portion', 40, 3),
    (4, 'Entrées', 'Samoussas', 'samoussas', 1200, 450, 'portion', 45, 4),
    (5, 'Entrées', 'Soupe de légumes', 'soupe-legumes', 1300, 450, 'portion', 20, 2),
    (6, 'Plats', 'Fufu, sauce aux légumes', 'fufu', 2500, 950, 'portion', 40, 9),
    (7, 'Plats', 'Akoumé, sauce feuilles', 'akoume', 2000, 700, 'portion', 45, 8),
    (8, 'Plats', 'Ayimolou complet', 'ayimolou', 1500, 550, 'portion', 50, 9),
    (9, 'Plats', 'Riz gras au poulet', 'riz-gras', 2500, 1000, 'portion', 45, 9),
    (10, 'Plats', 'Couscous aux pois chiches', 'couscous', 3000, 1200, 'portion', 25, 3),
    (11, 'Plats', 'Spaghetti bolognaise', 'spaghetti', 3000, 1100, 'portion', 30, 4),
    (12, 'Plats', 'Pizza margherita', 'pizza', 4500, 1700, 'pièce', 25, 4),
    (13, 'Plats', 'Cheeseburger', 'cheeseburger', 3500, 1400, 'pièce', 30, 5),
    (14, 'Grillades', 'Poulet braisé', 'poulet-braise', 4000, 1800, 'portion', 35, 10),
    (15, 'Grillades', 'Poisson braisé', 'poisson-braise', 5000, 2300, 'portion', 30, 9),
    (16, 'Grillades', 'Brochettes de poulet', 'brochettes-poulet', 2500, 1000, 'portion', 50, 7),
    (17, 'Grillades', 'Brochettes de crevettes', 'brochettes-crevettes', 6000, 2900, 'portion', 20, 3),
    (18, 'Grillades', 'Steak grillé et frites', 'steak-frites', 6500, 3000, 'portion', 20, 3),
    (19, 'Accompagnements', 'Alloco', 'alloco', 1000, 350, 'portion', 60, 9),
    (20, 'Accompagnements', 'Frites', 'frites', 1000, 350, 'portion', 60, 7),
    (21, 'Accompagnements', 'Riz blanc', 'riz-blanc', 500, 150, 'portion', 80, 5),
    (22, 'Accompagnements', 'Salade verte', 'salade-verte', 800, 250, 'portion', 30, 2),
    (23, 'Boissons', 'Bissap', 'bissap', 700, 200, 'verre', 70, 9),
    (24, 'Boissons', 'Jus de gingembre', 'jus-gingembre', 700, 200, 'verre', 60, 6),
    (25, 'Boissons', 'Jus d''orange pressé', 'jus-orange', 1200, 450, 'verre', 40, 5),
    (26, 'Boissons', 'Jus d''ananas', 'jus-ananas', 1200, 450, 'verre', 45, 5),
    (27, 'Boissons', 'Eau de coco', 'eau-coco', 1000, 400, 'pièce', 30, 3),
    (28, 'Boissons', 'Eau minérale', 'eau', 500, 200, 'verre', 120, 10),
    (29, 'Desserts', 'Salade de fruits', 'salade-fruits', 1500, 550, 'portion', 25, 5),
    (30, 'Desserts', 'Ananas frais', 'ananas', 800, 250, 'portion', 35, 5),
    (31, 'Desserts', 'Coupe de glace', 'glace', 1800, 700, 'coupe', 30, 4),
    (32, 'Desserts', 'Gâteau au chocolat', 'gateau-chocolat', 2000, 800, 'part', 8, 4),
    (33, 'Desserts', 'Botokoin (beignets)', 'botokoin', 500, 150, 'portion', 60, 6);

do $$
declare manque text;
begin
    select string_agg(p.nom, ', ') into manque from demo_produit p left join demo_image i on i.nom = p.image where i.nom is null;
    if manque is not null then raise exception 'Produit sans image : %', manque; end if;
end $$;

insert into pdv_article (entreprise_id, code, nom, categorie_id, prix_vente, prix_achat, unite, suivi_stock, stock_actuel,
                         seuil_alerte, actif, image, cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, 'ART-' || extract(year from now()) || '-' || lpad(p.n::text, 4, '0'), p.nom, c.id, p.prix, p.achat, p.unite, true, p.stock,
       10, true, i.donnees, now(), 'Afi Mensah', now(), 'Afi Mensah', 0
from demo_cible d cross join demo_produit p
join pdv_categorie c on c.entreprise_id = d.id and c.nom = p.categorie
join demo_image i on i.nom = p.image
order by p.n;
create temp table demo_article on commit drop as
select a.id, p.*, c.poste from demo_produit p
join pdv_article a on a.nom = p.nom and a.entreprise_id = (select id from demo_cible)
join pdv_categorie c on c.id = a.categorie_id;

-- ---------------------------------------------------------------- Salle, cuisine, caisse
insert into pdv_salle (entreprise_id, nom, ordre, actif, cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, s.nom, s.ordre, true, now(), 'Afi Mensah', now(), 'Afi Mensah', 0
from demo_cible d, (values ('Salle climatisée', 1), ('Terrasse', 2)) s(nom, ordre);
insert into pdv_table (entreprise_id, salle_id, nom, places, forme, pos_x, pos_y, largeur, hauteur, actif, jeton_qr,
                       cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, s.id, t.nom, t.places, t.forme, t.x, t.y, t.l, 12, true,
       coalesce(j.jeton_qr, replace(gen_random_uuid()::text, '-', '')), now(), 'Afi Mensah', now(), 'Afi Mensah', 0
from demo_cible d
cross join (values ('Salle climatisée', 'T1', 4, 'CARREE', 8, 8, 12), ('Salle climatisée', 'T2', 4, 'CARREE', 30, 8, 12),
                   ('Salle climatisée', 'T3', 6, 'RECTANGLE', 52, 8, 16), ('Salle climatisée', 'T4', 2, 'RONDE', 8, 34, 12),
                   ('Salle climatisée', 'T5', 2, 'RONDE', 30, 34, 12), ('Salle climatisée', 'T6', 8, 'RECTANGLE', 52, 34, 16),
                   ('Terrasse', 'P1', 4, 'RONDE', 10, 10, 12), ('Terrasse', 'P2', 4, 'RONDE', 35, 10, 12),
                   ('Terrasse', 'P3', 4, 'RONDE', 60, 10, 12), ('Terrasse', 'P4', 6, 'RECTANGLE', 10, 36, 16)) t(salle, nom, places, forme, x, y, l)
join pdv_salle s on s.entreprise_id = d.id and s.nom = t.salle
left join demo_jeton j on j.nom = t.nom;
insert into pdv_reglage_restauration (entreprise_id, qr_actif, qr_validation, message_accueil, delai_alerte_minutes, cree_le, cree_par, modifie_le, modifie_par, version)
select id, true, true, 'Bienvenue au Baobab Nova ! Commandez depuis votre table.', 20, now(), 'Afi Mensah', now(), 'Afi Mensah', 0 from demo_cible;
insert into pdv_ecran_preparation (entreprise_id, nom, actif, afficher_ecran, cree_le, cree_par, modifie_le, modifie_par, version)
select d.id, e.nom, true, true, now(), 'Afi Mensah', now(), 'Afi Mensah', 0 from demo_cible d, (values ('Cuisine'), ('Bar')) e(nom);
insert into pdv_ecran_categorie (ecran_id, categorie_id)
select e.id, c.id from pdv_ecran_preparation e
join pdv_categorie c on c.entreprise_id = e.entreprise_id and upper(e.nom) = c.poste
where e.entreprise_id = (select id from demo_cible);
insert into pdv_caisse (entreprise_id, nom, actif, cree_le, cree_par, modifie_le, modifie_par, version)
select id, 'Caisse principale', true, now(), 'Afi Mensah', now(), 'Afi Mensah', 0 from demo_cible;
insert into pdv_caisse_utilisateur (caisse_id, utilisateur_id)
select c.id, u.id from pdv_caisse c join utilisateur u on u.entreprise_id = c.entreprise_id and u.email in ('caissier@demo.nova', 'serveur@demo.nova')
where c.entreprise_id = (select id from demo_cible);

-- ---------------------------------------------------------------- Un mois de ventes
-- Toujours les trente jours qui finissent hier. Tirage fixe : la demo est la meme chaque matin.
select setseed(0.42);
do $$
declare
    e bigint := (select id from demo_cible);
    caisse bigint := (select id from pdv_caisse where entreprise_id = e);
    gerant bigint := (select id from utilisateur where entreprise_id = e and email = 'gerant@demo.nova');
    caissier bigint := (select id from utilisateur where entreprise_id = e and email = 'caissier@demo.nova');
    serveur bigint := (select id from utilisateur where entreprise_id = e and email = 'serveur@demo.nova');
    jour date;
    an int;
    nb int; n_cai int := 0; n_vente int := 0; annee_vue int := 0;
    ses bigint; vte bigint; cmd bigint; lcm bigint; tbl record; art record;
    quand timestamptz; pers int; tot numeric; mode text; recu numeric; especes numeric; r float8; manque numeric; sur_place boolean;
    fond constant numeric := 50000;
begin
    create temp table demo_ligne (vente bigint, ligne_commande bigint, article bigint, quantite int, quand timestamptz, numero text, semaine int) on commit drop;
    create temp table demo_panier (article bigint primary key, quantite int) on commit drop;
    for jour in select generate_series(current_date - 30, current_date - 1, interval '1 day')::date loop
        an := extract(year from jour);
        if an <> annee_vue then n_cai := 0; n_vente := 0; annee_vue := an; end if;
        n_cai := n_cai + 1;
        insert into pdv_session_caisse (entreprise_id, numero, caisse_id, caissier_id, caissier_nom, statut, ouverte_le, fond_initial,
                                        cree_le, cree_par, modifie_le, modifie_par, version)
        values (e, 'CAI-' || an || '-' || lpad(n_cai::text, 4, '0'), caisse, caissier, 'Kossi Agbeko', 'OUVERTE', jour + time '08:00', fond,
                jour + time '08:00', 'Afi Mensah', jour + time '08:00', 'Afi Mensah', 0) returning id into ses;
        especes := 0;
        -- Plus de monde du vendredi au dimanche ; un creneau par vente, de 11 h a 22 h.
        nb := case when extract(isodow from jour) >= 5 then 30 else 20 end + floor(random() * 6)::int;
        for i in 1 .. nb loop
            quand := jour + time '11:00' + (i * interval '11 hours' / nb) + random() * interval '10 minutes';
            pers := 1 + floor(random() * 4)::int;
            sur_place := random() < 0.75;
            delete from demo_panier;
            for k in 1 .. pers loop
                for art in
                    select (select a.id from demo_article a where a.categorie = any (x.cats) order by -ln(1 - random()) / a.poids limit 1) as id
                    from (values (array['Plats', 'Grillades'], 1.0), (array['Boissons'], 0.9), (array['Accompagnements'], 0.45),
                                 (array['Entrées'], 0.2), (array['Desserts'], 0.25)) x(cats, chance)
                    where random() < x.chance
                loop
                    insert into demo_panier values (art.id, 1) on conflict (article) do update set quantite = demo_panier.quantite + 1;
                end loop;
            end loop;
            select sum(p.quantite * a.prix) into tot from demo_panier p join demo_article a on a.id = p.article;
            r := random();
            mode := case when r < 0.7 then 'ESPECES' when r < 0.95 then 'MOBILE_MONEY' else 'CARTE' end;
            recu := case when mode = 'ESPECES' then ceil(tot / 5000) * 5000 end;
            n_vente := n_vente + 1;
            select id, nom into tbl from pdv_table where entreprise_id = e and places >= pers order by random() limit 1;
            insert into pdv_commande (entreprise_id, numero, table_id, libelle, serveur_id, serveur_nom, couverts, statut, ouverte_le, fermee_le,
                                      envois, session_id, en_ligne, cree_le, cree_par, modifie_le, modifie_par, version)
            values (e, 'CMD-' || an || '-' || lpad(n_vente::text, 4, '0'), case when sur_place then tbl.id end,
                    case when not sur_place then 'Comptoir ' || to_char(quand - interval '15 minutes', 'HH24:MI') end,
                    case when sur_place then serveur else caissier end, case when sur_place then 'Yawa Lawson' else 'Kossi Agbeko' end,
                    case when sur_place then pers end, 'ENCAISSEE', quand - case when sur_place then interval '50 minutes' else interval '15 minutes' end,
                    quand, 1, ses, false, quand, 'Kossi Agbeko', quand, 'Kossi Agbeko', 1) returning id into cmd;
            insert into pdv_vente (entreprise_id, numero, session_id, date_vente, caissier_nom, total_brut, remise, total, mode_paiement,
                                   montant_recu, monnaie_rendue, statut, commande_id, table_nom, montant_paye, reste_du,
                                   cree_le, cree_par, modifie_le, modifie_par, version)
            values (e, 'COM-' || an || '-' || lpad(n_vente::text, 4, '0'), ses, quand, 'Kossi Agbeko', tot, 0, tot, mode, recu, recu - tot, 'VALIDEE',
                    cmd, case when sur_place then tbl.nom end, tot, 0, quand, 'Kossi Agbeko', quand, 'Kossi Agbeko', 0) returning id into vte;
            for art in select a.*, p.quantite from demo_panier p join demo_article a on a.id = p.article order by a.n loop
                insert into pdv_ligne_commande (entreprise_id, commande_id, article_id, libelle, prix_unitaire, prix_achat, quantite, poste, statut,
                                                envoi, envoyee_le, prete_le, servie_le, vente_id, origine, stock_sorti,
                                                cree_le, cree_par, modifie_le, modifie_par, version)
                values (e, cmd, art.id, art.nom, art.prix, art.achat, art.quantite, art.poste, 'SERVIE', 1, quand - interval '14 minutes',
                        quand - interval '6 minutes', quand - interval '4 minutes', vte, 'SERVEUR', true,
                        quand, 'Kossi Agbeko', quand, 'Kossi Agbeko', 1) returning id into lcm;
                insert into pdv_ligne_vente (entreprise_id, vente_id, article_id, libelle, prix_unitaire, quantite, remise, total, prix_achat,
                                             quantite_base, quantite_livree, quantite_base_livree, cree_le, cree_par, modifie_le, modifie_par, version)
                values (e, vte, art.id, art.nom, art.prix, art.quantite, 0, art.prix * art.quantite, art.achat,
                        art.quantite, art.quantite, art.quantite, quand, 'Kossi Agbeko', quand, 'Kossi Agbeko', 0);
                insert into demo_ligne values (vte, lcm, art.id, art.quantite, quand,
                        'CMD-' || an || '-' || lpad(n_vente::text, 4, '0') || case when sur_place then ' - ' || tbl.nom else '' end,
                        (jour - (current_date - 30)) / 7);
            end loop;
            if mode = 'ESPECES' then especes := especes + tot; end if;
        end loop;
        manque := case when random() < 0.12 then -500 else 0 end;
        update pdv_session_caisse
        set statut = 'FERMEE', fermee_le = jour + time '23:15', montant_theorique = fond + especes, montant_compte = fond + especes + manque,
            ecart = manque, justification_ecart = case when manque <> 0 then 'Erreur de monnaie' end,
            fermee_par_id = gerant, fermee_par_nom = 'Afi Mensah', modifie_le = jour + time '23:15', version = 1
        where id = ses;
    end loop;
    -- La caisse du jour est ouverte : le caissier peut vendre tout de suite.
    an := extract(year from current_date);
    if an <> annee_vue then n_cai := 0; n_vente := 0; end if;
    n_cai := n_cai + 1;
    insert into pdv_session_caisse (entreprise_id, numero, caisse_id, caissier_id, caissier_nom, statut, ouverte_le, fond_initial,
                                    cree_le, cree_par, modifie_le, modifie_par, version)
    values (e, 'CAI-' || an || '-' || lpad(n_cai::text, 4, '0'), caisse, caissier, 'Kossi Agbeko', 'OUVERTE', now(), fond, now(), 'Afi Mensah', now(), 'Afi Mensah', 0);
    insert into compteur_numero (entreprise_id, prefixe, annee, valeur)
    values (e, 'CAI', an, n_cai), (e, 'CMD', an, n_vente), (e, 'COM', an, n_vente), (e, 'ART', an, 33);
end $$;

-- Stock : un arrivage par semaine, egal aux ventes de la semaine, plus le stock restant au dernier.
insert into pdv_lot_stock (entreprise_id, article_id, date_entree, origine, reference, cout_unitaire, quantite_initiale, quantite_restante,
                           cree_le, cree_par, modifie_le, modifie_par, version)
select (select id from demo_cible), q.id, q.arrivee, 'ENTREE', 'Arrivage de la semaine', q.achat,
       q.vendu + q.reste, q.reste, q.arrivee, 'Afi Mensah', q.arrivee, 'Afi Mensah', 0
from (select a.id, a.achat, (current_date - 30 + s.semaine * 7) + time '07:00' as arrivee,
             coalesce((select sum(l.quantite) from demo_ligne l where l.article = a.id and l.semaine = s.semaine), 0) as vendu,
             case when s.semaine = 4 then a.stock else 0 end as reste
      from demo_article a cross join generate_series(0, 4) s(semaine)) q
where q.vendu + q.reste > 0;
insert into pdv_sortie_lot (entreprise_id, article_id, lot_id, source, source_id, quantite, cout_unitaire, a_couvrir, date_sortie,
                            cree_le, cree_par, modifie_le, modifie_par, version)
select o.entreprise_id, l.article, o.id, 'LIGNE_COMMANDE', l.ligne_commande, l.quantite, o.cout_unitaire, false, l.quand,
       l.quand, 'Kossi Agbeko', l.quand, 'Kossi Agbeko', 0
from demo_ligne l
join pdv_lot_stock o on o.entreprise_id = (select id from demo_cible) and o.article_id = l.article
     and o.date_entree = (current_date - 30 + l.semaine * 7) + time '07:00';
insert into pdv_mouvement_stock (entreprise_id, article_id, type, quantite, stock_apres, cout_unitaire, date_mouvement, motif,
                                 cree_le, cree_par, modifie_le, modifie_par, version)
select (select id from demo_cible), m.article, m.type, m.quantite, sum(m.quantite) over (partition by m.article order by m.quand, m.type),
       m.cout, m.quand, m.motif, m.quand, m.auteur, m.quand, m.auteur, 0
from (select article_id as article, 'ENTREE' as type, quantite_initiale as quantite, cout_unitaire as cout, date_entree as quand,
             'Arrivage de la semaine' as motif, 'Afi Mensah' as auteur
      from pdv_lot_stock where entreprise_id = (select id from demo_cible)
      union all
      select article, 'VENTE', -quantite, null, quand, 'Commande ' || numero, 'Kossi Agbeko' from demo_ligne) m
order by m.quand;

-- ---------------------------------------------------------------- Controles : au moindre ecart, tout est annule
do $$
declare e bigint := (select id from demo_cible);
begin
    if exists (select 1 from pdv_article a where a.entreprise_id = e and (a.image is null
            or a.stock_actuel <> (select sum(quantite_restante) from pdv_lot_stock where article_id = a.id)
            or a.stock_actuel <> (select sum(quantite) from pdv_mouvement_stock where article_id = a.id)))
       or exists (select 1 from pdv_mouvement_stock where entreprise_id = e and stock_apres < 0)
       or exists (select 1 from pdv_vente v where v.entreprise_id = e
                  and v.total <> (select sum(total) from pdv_ligne_vente where vente_id = v.id))
       or exists (select 1 from utilisateur u join utilisateur_role r on r.utilisateur_id = u.id
                  where u.entreprise_id = e and r.role not in ('GERANT', 'CAISSIER', 'SERVEUR')) then
        raise exception 'Donnees de demonstration incoherentes';
    end if;
end $$;

select 'Démo prête : entreprise ' || d.id || ', ' || (select count(*) from pdv_article where entreprise_id = d.id) || ' produits, '
       || (select count(*) from pdv_vente where entreprise_id = d.id) || ' ventes, '
       || (select to_char(sum(total), 'FM999G999G999') from pdv_vente where entreprise_id = d.id) || ' F' from demo_cible d;
