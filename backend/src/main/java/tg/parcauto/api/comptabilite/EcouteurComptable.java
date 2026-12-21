package tg.parcauto.api.comptabilite;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostCommitDeleteEventListener;
import org.hibernate.event.spi.PostCommitInsertEventListener;
import org.hibernate.event.spi.PostCommitUpdateEventListener;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Comptabilise en direct : une fois la transaction d'une operation validee,
 * son ecriture est passee a part, sur un fil unique (les operations d'une
 * meme source se suivent dans l'ordre). Une erreur ici ne touche jamais la
 * vente ou la depense : elle est journalisee, et « Rattraper » la repare.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EcouteurComptable implements PostCommitInsertEventListener, PostCommitUpdateEventListener,
        PostCommitDeleteEventListener {

    private final EntityManagerFactory emf;
    private final SourcesComptables sources;
    private final MoteurComptable moteur;
    private final ModuleService modules;
    private final ExecutorService fil = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "comptabilite");
        t.setDaemon(true);
        return t;
    });

    @PostConstruct
    void inscrire() {
        EventListenerRegistry registre = emf.unwrap(SessionFactoryImplementor.class).getServiceRegistry()
                .getService(EventListenerRegistry.class);
        registre.appendListeners(EventType.POST_COMMIT_INSERT, this);
        registre.appendListeners(EventType.POST_COMMIT_UPDATE, this);
        registre.appendListeners(EventType.POST_COMMIT_DELETE, this);
    }

    @PreDestroy
    void arreter() {
        fil.shutdown();
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return sources.deClasse(persister.getMappedClass()) != null;
    }

    @Override
    public void onPostInsert(PostInsertEvent e) {
        signaler(e.getEntity(), e.getId());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent e) {
        signaler(e.getEntity(), e.getId());
    }

    @Override
    public void onPostDelete(PostDeleteEvent e) {
        signaler(e.getEntity(), e.getId());
    }

    @Override
    public void onPostInsertCommitFailed(PostInsertEvent e) {
    }

    @Override
    public void onPostUpdateCommitFailed(PostUpdateEvent e) {
    }

    @Override
    public void onPostDeleteCommitFailed(PostDeleteEvent e) {
    }

    private void signaler(Object entite, Object id) {
        SourcesComptables.Source<?> source = sources.deClasse(Hibernate.getClass(entite));
        if (source == null || !(entite instanceof BaseEntity b) || b.getEntrepriseId() == null || !(id instanceof Long cle)) {
            return;
        }
        Long entreprise = b.getEntrepriseId();
        fil.execute(() -> {
            try {
                if (modules.estActif(entreprise, ModuleApplicatif.COMPTABILITE)) {
                    ContexteEntreprise.pourEntreprise(entreprise, () -> moteur.synchroniser(source.type(), cle));
                }
            } catch (RuntimeException ex) {
                log.warn("Comptabilite : ecriture de {} {} non passee (entreprise {}) : {}", source.type(), cle, entreprise,
                        ex.getMessage());
            }
        });
    }
}
