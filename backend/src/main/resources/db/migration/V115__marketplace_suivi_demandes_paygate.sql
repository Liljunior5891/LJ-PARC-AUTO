-- Chaque demande PayGate d'une commande en ligne est suivie jusqu'a son etat final : un paiement
-- valide apres un delai d'attente, ou une seconde demande payee (double paiement, commande deja
-- reglee en caisse), n'est jamais perdu ; ces derniers deviennent des paiements a rembourser.
create table mkt_paiement_paygate (
    reference               varchar(30)    primary key,
    entreprise_id           bigint         not null references entreprise (id),
    commande_id             bigint         not null references mkt_commande (id),
    montant                 numeric(16, 2) not null,
    etat                    varchar(20)    not null default 'EN_COURS',
    cree_le                 timestamptz    not null default now(),
    a_rembourser            boolean        not null default false,
    rembourse_le            timestamptz,
    rembourse_par           varchar(150),
    reference_remboursement varchar(100)
);
create index ix_mkt_paiement_paygate_suivi on mkt_paiement_paygate (etat, cree_le);
create index ix_mkt_paiement_paygate_commande on mkt_paiement_paygate (commande_id);

insert into mkt_paiement_paygate (reference, entreprise_id, commande_id, montant, etat, cree_le)
select reference_paiement, entreprise_id, id, total,
       case statut_paiement when 'PAYEE' then 'PAYE' when 'ECHOUEE' then 'EXPIRE' else 'EN_COURS' end, date_commande
from mkt_commande
where reference_paiement like 'MKT%';
