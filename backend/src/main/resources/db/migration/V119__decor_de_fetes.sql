-- Decor de fete de la plateforme. Une fete sans ligne garde ses reglages par defaut : active, sans decalage.
create table plateforme_fete (
    code        varchar(30) primary key,
    active      boolean     not null default true,
    -- Fetes musulmanes : jours d'ecart entre le calendrier calcule et la date annoncee au pays.
    decalage    smallint    not null default 0 check (decalage between -3 and 3),
    modifie_le  timestamptz,
    modifie_par varchar(150)
);
