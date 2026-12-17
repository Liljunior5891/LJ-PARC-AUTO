-- Circuit des especes : la recette comptee a la fermeture d'une caisse attend d'etre versee au coffre ou a l'entreprise.
alter table pdv_session_caisse add column recette_a_verser numeric(16, 2);

-- Caisses fermees depuis la mise en route du circuit, dont la recette etait restee sans suite.
update pdv_session_caisse s
set recette_a_verser = s.montant_compte - s.fond_initial
from pdv_reglage r
where r.entreprise_id = s.entreprise_id
  and r.circuit_caisse_actif
  and s.statut = 'FERMEE'
  and s.montant_compte > s.fond_initial
  and s.fermee_le >= coalesce((select min(m.envoyee_le) from pdv_remise_caisse m where m.entreprise_id = s.entreprise_id),
                              r.cree_le);

create index idx_pdv_session_recette on pdv_session_caisse (entreprise_id) where recette_a_verser is not null;
