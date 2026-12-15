package tg.parcauto.api.parc.document;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Stockage local des justificatifs. Remplacable par un stockage objet (S3, MinIO) en production. */
@Slf4j
@Service
public class StockageFichierService {

    private static final Set<String> EXTENSIONS_AUTORISEES =
            Set.of("pdf", "jpg", "jpeg", "png", "webp", "doc", "docx", "xls", "xlsx");

    private final Path racine;

    public StockageFichierService(@Value("${parcauto.storage.documents-dir}") String dossier) throws IOException {
        this.racine = Paths.get(dossier).toAbsolutePath().normalize();
        Files.createDirectories(this.racine);
        log.info("Stockage des documents : {}", this.racine);
    }

    /** Enregistre le fichier et retourne son chemin relatif au dossier racine. */
    public String enregistrer(MultipartFile fichier, String sousDossier) {
        return enregistrer(fichier, sousDossier, EXTENSIONS_AUTORISEES);
    }

    /** Variante avec sa propre liste d'extensions (medias des examens : audio, video). */
    public String enregistrer(MultipartFile fichier, String sousDossier, Set<String> extensionsAutorisees) {
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Fichier vide");
        }
        try (InputStream in = fichier.getInputStream()) {
            return ecrire(in, fichier.getOriginalFilename(), sousDossier, extensionsAutorisees);
        } catch (IOException e) {
            throw new BusinessException("Impossible d'enregistrer le fichier : " + e.getMessage());
        }
    }

    /** Variante pour un contenu deja en memoire (kit de salle : medias et fichiers recus en JSON). */
    public String enregistrer(byte[] contenu, String nom, String sousDossier, Set<String> extensionsAutorisees) {
        if (contenu == null || contenu.length == 0) {
            throw new BusinessException("Fichier vide");
        }
        return ecrire(new java.io.ByteArrayInputStream(contenu), nom, sousDossier, extensionsAutorisees);
    }

    private String ecrire(InputStream in, String nom, String sousDossier, Set<String> extensionsAutorisees) {
        String nomOriginal = Path.of(nom == null ? "fichier" : nom).getFileName().toString();
        String extension = extension(nomOriginal);
        if (!extensionsAutorisees.contains(extension)) {
            throw new BusinessException("Extension de fichier non autorisee : " + extension);
        }
        try {
            Path dossier = racine.resolve(sousDossier).normalize();
            if (!dossier.startsWith(racine)) {
                throw new BusinessException("Chemin de stockage invalide");
            }
            Files.createDirectories(dossier);
            String nomStocke = UUID.randomUUID() + "." + extension;
            Files.copy(in, dossier.resolve(nomStocke), StandardCopyOption.REPLACE_EXISTING);
            return racine.relativize(dossier.resolve(nomStocke)).toString().replace('\\', '/');
        } catch (IOException e) {
            throw new BusinessException("Impossible d'enregistrer le fichier : " + e.getMessage());
        }
    }

    public Resource charger(String cheminRelatif) {
        try {
            Path fichier = racine.resolve(cheminRelatif).normalize();
            if (!fichier.startsWith(racine)) {
                throw new BusinessException("Chemin de fichier invalide");
            }
            Resource resource = new UrlResource(fichier.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new ResourceNotFoundException("Fichier introuvable : " + cheminRelatif);
            }
            return resource;
        } catch (IOException e) {
            throw new ResourceNotFoundException("Fichier illisible : " + cheminRelatif);
        }
    }

    public void supprimer(String cheminRelatif) {
        if (cheminRelatif == null) {
            return;
        }
        try {
            Path fichier = racine.resolve(cheminRelatif).normalize();
            if (fichier.startsWith(racine)) {
                Files.deleteIfExists(fichier);
            }
        } catch (IOException e) {
            log.warn("Suppression du fichier {} impossible : {}", cheminRelatif, e.getMessage());
        }
    }

    private String extension(String nom) {
        int point = nom.lastIndexOf('.');
        return point < 0 ? "" : nom.substring(point + 1).toLowerCase(Locale.ROOT);
    }
}
