-- Paiements en ligne de la Marketplace encaisses sur le compte PayGate de Nova, puis reverses
-- aux entreprises a leur demande. Commission globale reglee par le super-admin, figee sur la
-- commande au paiement. Une commande payee puis annulee est remboursee au client par Nova.
alter table plateforme_parametres add column marketplace_commission_taux numeric(5, 2) not null default 0;

alter table mkt_commande add column commission_taux numeric(5, 2);
alter table mkt_commande add column commission_montant numeric(16, 2);
alter table mkt_commande add column rembourse_le timestamptz;
alter table mkt_commande add column rembourse_par varchar(150);
alter table mkt_commande add column reference_remboursement varchar(100);

create table mkt_reversement (
    id            bigserial primary key,
    entreprise_id bigint        not null references entreprise (id),
    montant       numeric(16, 2) not null check (montant > 0),
    moyen         varchar(20)   not null,
    coordonnees   varchar(150)  not null,
    statut        varchar(20)   not null default 'DEMANDE',
    demande_le    timestamptz   not null default now(),
    demande_par   varchar(150),
    traite_le     timestamptz,
    traite_par    varchar(150),
    reference     varchar(100),
    motif         varchar(255)
);
create index ix_mkt_reversement_entreprise on mkt_reversement (entreprise_id, demande_le desc);
-- Une seule demande ouverte a la fois par entreprise.
create unique index ux_mkt_reversement_demande_ouverte on mkt_reversement (entreprise_id) where statut = 'DEMANDE';
