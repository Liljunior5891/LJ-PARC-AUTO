package tg.parcauto.api.examen.structure;

/** Decoupage de l'annee scolaire, et nombre de periodes qu'il donne. */
public enum Decoupage {
    TRIMESTRE(3, "Trimestre"),
    SEMESTRE(2, "Semestre");

    private final int periodes;
    private final String libelle;

    Decoupage(int periodes, String libelle) {
        this.periodes = periodes;
        this.libelle = libelle;
    }

    public int getPeriodes() {
        return periodes;
    }

    public String getLibelle() {
        return libelle;
    }
}
