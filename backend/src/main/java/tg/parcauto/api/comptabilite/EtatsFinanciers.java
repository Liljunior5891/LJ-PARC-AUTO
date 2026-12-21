package tg.parcauto.api.comptabilite;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bilan et compte de resultat SYSCOHADA (systeme normal, rubriques principales)
 * calcules a partir des soldes des comptes (debit - credit).
 */
public final class EtatsFinanciers {

    private EtatsFinanciers() {
    }

    /** Ligne d'un etat ; {@code total} pour les soldes intermediaires (marge, valeur ajoutee...). */
    public record Ligne(String code, String libelle, BigDecimal montant, boolean total) {
    }

    public record Bilan(List<Ligne> actif, List<Ligne> passif, BigDecimal totalActif, BigDecimal totalPassif, BigDecimal resultat) {
    }

    // ------------------------------------------------------------- compte de resultat

    private record Rubrique(String code, String libelle, boolean produit, String... prefixes) {
    }

    private static final List<Rubrique> PRODUITS_CHARGES = List.of(
            new Rubrique("TA", "Ventes de marchandises", true, "701"),
            new Rubrique("RA", "Achats de marchandises", false, "601"),
            new Rubrique("RB", "Variation de stocks de marchandises", false, "6031"),
            new Rubrique("TB", "Ventes de produits fabriques", true, "702", "703", "704"),
            new Rubrique("TC", "Travaux, services vendus", true, "705", "706"),
            new Rubrique("TD", "Produits accessoires", true, "707"),
            new Rubrique("TE", "Production stockee ou destockage", true, "73"),
            new Rubrique("TF", "Production immobilisee", true, "72"),
            new Rubrique("TG", "Subventions d'exploitation", true, "71"),
            new Rubrique("TH", "Autres produits", true, "75"),
            new Rubrique("TI", "Transferts de charges d'exploitation", true, "781"),
            new Rubrique("RC", "Achats de matieres premieres et fournitures liees", false, "602"),
            new Rubrique("RD", "Variation de stocks de matieres premieres", false, "6032"),
            new Rubrique("RE", "Autres achats", false, "604", "605", "608"),
            new Rubrique("RF", "Variation de stocks d'autres approvisionnements", false, "6033"),
            new Rubrique("RG", "Transports", false, "61"),
            new Rubrique("RH", "Services exterieurs", false, "62", "63"),
            new Rubrique("RI", "Impots et taxes", false, "64"),
            new Rubrique("RJ", "Autres charges", false, "65"),
            new Rubrique("RK", "Charges de personnel", false, "66"),
            new Rubrique("TJ", "Reprises d'amortissements, provisions et depreciations", true, "791", "798", "799"),
            new Rubrique("RL", "Dotations aux amortissements, provisions et depreciations", false, "681", "691"),
            new Rubrique("TK", "Revenus financiers et assimiles", true, "77"),
            new Rubrique("TL", "Reprises de provisions et depreciations financieres", true, "797"),
            new Rubrique("TM", "Transferts de charges financieres", true, "787"),
            new Rubrique("RM", "Frais financiers et charges assimilees", false, "67"),
            new Rubrique("RN", "Dotations aux provisions et depreciations financieres", false, "697"),
            new Rubrique("TN", "Produits des cessions d'immobilisations", true, "82"),
            new Rubrique("TO", "Autres produits HAO", true, "84", "86", "88"),
            new Rubrique("RO", "Valeurs comptables des cessions d'immobilisations", false, "81"),
            new Rubrique("RP", "Autres charges HAO", false, "83", "85"),
            new Rubrique("RQ", "Participation des travailleurs", false, "87"),
            new Rubrique("RS", "Impots sur le resultat", false, "89"));

    /** Compte de resultat de la periode : rubriques et soldes intermediaires de gestion. */
    public static List<Ligne> resultat(Map<String, BigDecimal> soldes) {
        Map<String, BigDecimal> r = new LinkedHashMap<>();
        BigDecimal nonClasses = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> s : soldes.entrySet()) {
            char classe = s.getKey().charAt(0);
            if (classe < '6' || classe > '8') {
                continue;
            }
            Rubrique rub = rubrique(s.getKey());
            if (rub == null) {
                // Compte hors rubrique (603x sans detail, 69x...) : range en autres charges ou autres produits.
                rub = parCode(classe == '7' ? "TH" : "RJ");
            }
            BigDecimal montant = rub.produit() ? s.getValue().negate() : s.getValue();
            r.merge(rub.code(), montant, BigDecimal::add);
        }
        List<Ligne> lignes = new ArrayList<>();
        java.util.function.Function<String, BigDecimal> v = c -> r.getOrDefault(c, BigDecimal.ZERO);
        java.util.function.Consumer<String> rub = c -> {
            Rubrique x = parCode(c);
            BigDecimal m = v.apply(c);
            lignes.add(new Ligne(c, x.libelle(), x.produit() ? m : m.negate(), false));
        };
        rub.accept("TA");
        rub.accept("RA");
        rub.accept("RB");
        BigDecimal xa = v.apply("TA").subtract(v.apply("RA")).subtract(v.apply("RB"));
        lignes.add(new Ligne("XA", "Marge commerciale", xa, true));
        for (String c : List.of("TB", "TC", "TD")) {
            rub.accept(c);
        }
        BigDecimal xb = v.apply("TA").add(v.apply("TB")).add(v.apply("TC")).add(v.apply("TD"));
        lignes.add(new Ligne("XB", "Chiffre d'affaires", xb, true));
        BigDecimal produits = xb;
        for (String c : List.of("TE", "TF", "TG", "TH", "TI")) {
            rub.accept(c);
            produits = produits.add(v.apply(c));
        }
        BigDecimal consommations = BigDecimal.ZERO;
        for (String c : List.of("RA", "RB", "RC", "RD", "RE", "RF", "RG", "RH", "RI", "RJ")) {
            if (!c.equals("RA") && !c.equals("RB")) {
                rub.accept(c);
            }
            consommations = consommations.add(v.apply(c));
        }
        BigDecimal xc = produits.subtract(consommations);
        lignes.add(new Ligne("XC", "Valeur ajoutee", xc, true));
        rub.accept("RK");
        BigDecimal xd = xc.subtract(v.apply("RK"));
        lignes.add(new Ligne("XD", "Excedent brut d'exploitation", xd, true));
        rub.accept("TJ");
        rub.accept("RL");
        BigDecimal xe = xd.add(v.apply("TJ")).subtract(v.apply("RL"));
        lignes.add(new Ligne("XE", "Resultat d'exploitation", xe, true));
        for (String c : List.of("TK", "TL", "TM", "RM", "RN")) {
            rub.accept(c);
        }
        BigDecimal xf = v.apply("TK").add(v.apply("TL")).add(v.apply("TM")).subtract(v.apply("RM")).subtract(v.apply("RN"));
        lignes.add(new Ligne("XF", "Resultat financier", xf, true));
        BigDecimal xg = xe.add(xf);
        lignes.add(new Ligne("XG", "Resultat des activites ordinaires", xg, true));
        for (String c : List.of("TN", "TO", "RO", "RP")) {
            rub.accept(c);
        }
        BigDecimal xh = v.apply("TN").add(v.apply("TO")).subtract(v.apply("RO")).subtract(v.apply("RP"));
        lignes.add(new Ligne("XH", "Resultat hors activites ordinaires", xh, true));
        rub.accept("RQ");
        rub.accept("RS");
        BigDecimal xi = xg.add(xh).subtract(v.apply("RQ")).subtract(v.apply("RS"));
        lignes.add(new Ligne("XI", "Resultat net", xi, true));
        return lignes;
    }

    /** Resultat net : produits - charges des classes 6 a 8. */
    public static BigDecimal resultatNet(Map<String, BigDecimal> soldes) {
        BigDecimal r = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> s : soldes.entrySet()) {
            char classe = s.getKey().charAt(0);
            if (classe >= '6' && classe <= '8') {
                r = r.subtract(s.getValue());
            }
        }
        return r;
    }

    private static Rubrique parCode(String code) {
        return PRODUITS_CHARGES.stream().filter(r -> r.code().equals(code)).findFirst().orElseThrow();
    }

    private static Rubrique rubrique(String compte) {
        Rubrique meilleure = null;
        int longueur = 0;
        for (Rubrique r : PRODUITS_CHARGES) {
            for (String p : r.prefixes()) {
                if (compte.startsWith(p) && p.length() > longueur) {
                    meilleure = r;
                    longueur = p.length();
                }
            }
        }
        return meilleure;
    }

    // ------------------------------------------------------------- bilan

    /** Bilan a une date : soldes cumules de tous les comptes ; le resultat non affecte figure au passif. */
    public static Bilan bilan(Map<String, BigDecimal> soldes) {
        Map<String, BigDecimal> actif = new LinkedHashMap<>();
        Map<String, BigDecimal> passif = new LinkedHashMap<>();
        for (String r : List.of("AD|Immobilisations incorporelles", "AI|Immobilisations corporelles", "AQ|Immobilisations financieres",
                "BB|Stocks et encours", "BH|Fournisseurs, avances versees", "BI|Clients", "BJ|Autres creances", "BS|Tresorerie - Actif")) {
            actif.put(r, BigDecimal.ZERO);
        }
        for (String r : List.of("CA|Capital", "CD|Reserves et report a nouveau", "CJ|Resultat net de l'exercice", "CL|Autres capitaux propres",
                "DA|Emprunts et dettes financieres", "DJ|Fournisseurs d'exploitation", "DK|Dettes fiscales et sociales",
                "DM|Autres dettes", "DT|Tresorerie - Passif")) {
            passif.put(r, BigDecimal.ZERO);
        }
        for (Map.Entry<String, BigDecimal> e : soldes.entrySet()) {
            String c = e.getKey();
            BigDecimal s = e.getValue();
            char classe = c.charAt(0);
            switch (classe) {
                case '1' -> passif.merge(c.startsWith("101") || c.startsWith("102") || c.startsWith("103") || c.startsWith("104")
                        || c.startsWith("109") ? "CA|Capital"
                        : c.startsWith("11") || c.startsWith("12") || c.startsWith("105") || c.startsWith("106") ? "CD|Reserves et report a nouveau"
                        : c.startsWith("13") ? "CJ|Resultat net de l'exercice"
                        : c.startsWith("14") || c.startsWith("15") ? "CL|Autres capitaux propres"
                        : "DA|Emprunts et dettes financieres", s.negate(), BigDecimal::add);
                case '2' -> {
                    char sous = c.startsWith("28") || c.startsWith("29") ? (c.length() > 2 ? c.charAt(2) : '4') : c.charAt(1);
                    String r = sous == '1' ? "AD|Immobilisations incorporelles"
                            : sous >= '5' ? "AQ|Immobilisations financieres" : "AI|Immobilisations corporelles";
                    actif.merge(r, s, BigDecimal::add);
                }
                case '3' -> actif.merge("BB|Stocks et encours", s, BigDecimal::add);
                case '4' -> {
                    if (s.signum() >= 0) {
                        actif.merge(c.startsWith("40") ? "BH|Fournisseurs, avances versees"
                                : c.startsWith("41") ? "BI|Clients" : "BJ|Autres creances", s, BigDecimal::add);
                    } else {
                        passif.merge(c.startsWith("40") ? "DJ|Fournisseurs d'exploitation"
                                : c.startsWith("42") || c.startsWith("43") || c.startsWith("44") ? "DK|Dettes fiscales et sociales"
                                : "DM|Autres dettes", s.negate(), BigDecimal::add);
                    }
                }
                case '5' -> {
                    if (s.signum() >= 0) {
                        actif.merge("BS|Tresorerie - Actif", s, BigDecimal::add);
                    } else {
                        passif.merge("DT|Tresorerie - Passif", s.negate(), BigDecimal::add);
                    }
                }
                default -> {
                }
            }
        }
        BigDecimal resultat = resultatNet(soldes);
        passif.merge("CJ|Resultat net de l'exercice", resultat, BigDecimal::add);
        List<Ligne> a = lignes(actif);
        List<Ligne> p = lignes(passif);
        BigDecimal ta = a.stream().map(Ligne::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tp = p.stream().map(Ligne::montant).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Bilan(a, p, ta, tp, resultat);
    }

    private static List<Ligne> lignes(Map<String, BigDecimal> m) {
        List<Ligne> l = new ArrayList<>();
        m.forEach((k, v) -> l.add(new Ligne(k.substring(0, 2), k.substring(3), v, false)));
        return l;
    }
}
