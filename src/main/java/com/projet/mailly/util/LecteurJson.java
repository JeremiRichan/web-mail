package com.projet.mailly.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lecture d'un objet JSON plat {"cle": valeur, ...}.
 * Valeurs acceptees : chaine, nombre, true, false, null.
 */
public final class LecteurJson {

    private static final int LONGUEUR_MAX = 64_000;

    private final String texte;
    private int position;

    private LecteurJson(String texte) {
        this.texte = texte;
    }

    public static Map<String, Object> lireObjet(String texte) {
        if (texte == null || texte.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("JSON absent ou trop long");
        }
        LecteurJson lecteur = new LecteurJson(texte);
        Map<String, Object> objet = lecteur.objet();
        lecteur.ignorerEspaces();
        if (lecteur.position != texte.length()) {
            throw new IllegalArgumentException("Caracteres en trop apres l'objet JSON");
        }
        return objet;
    }

    private Map<String, Object> objet() {
        Map<String, Object> resultat = new LinkedHashMap<>();
        attendre('{');
        ignorerEspaces();
        if (regarder() == '}') {
            position++;
            return resultat;
        }
        while (true) {
            ignorerEspaces();
            String cle = chaine();
            ignorerEspaces();
            attendre(':');
            ignorerEspaces();
            resultat.put(cle, valeur());
            ignorerEspaces();
            char suivant = lire();
            if (suivant == '}') {
                return resultat;
            }
            if (suivant != ',') {
                throw new IllegalArgumentException("Virgule ou accolade attendue");
            }
        }
    }

    private Object valeur() {
        char caractere = regarder();
        if (caractere == '"') {
            return chaine();
        }
        if (texte.startsWith("true", position)) {
            position += 4;
            return Boolean.TRUE;
        }
        if (texte.startsWith("false", position)) {
            position += 5;
            return Boolean.FALSE;
        }
        if (texte.startsWith("null", position)) {
            position += 4;
            return null;
        }
        if (caractere == '-' || Character.isDigit(caractere)) {
            return nombre();
        }
        throw new IllegalArgumentException("Valeur JSON non prise en charge");
    }

    private Number nombre() {
        int debut = position;
        while (position < texte.length() && "+-0123456789.eE".indexOf(texte.charAt(position)) >= 0) {
            position++;
        }
        String brut = texte.substring(debut, position);
        if (brut.contains(".") || brut.contains("e") || brut.contains("E")) {
            return Double.parseDouble(brut);
        }
        return Long.parseLong(brut);
    }

    private String chaine() {
        attendre('"');
        StringBuilder sortie = new StringBuilder();
        while (true) {
            char caractere = lire();
            if (caractere == '"') {
                return sortie.toString();
            }
            if (caractere != '\\') {
                sortie.append(caractere);
                continue;
            }
            char echappe = lire();
            switch (echappe) {
                case '"', '\\', '/' -> sortie.append(echappe);
                case 'n' -> sortie.append('\n');
                case 'r' -> sortie.append('\r');
                case 't' -> sortie.append('\t');
                case 'b' -> sortie.append('\b');
                case 'f' -> sortie.append('\f');
                case 'u' -> {
                    if (position + 4 > texte.length()) {
                        throw new IllegalArgumentException("Sequence \\u incomplete");
                    }
                    sortie.append((char) Integer.parseInt(texte.substring(position, position + 4), 16));
                    position += 4;
                }
                default -> throw new IllegalArgumentException("Echappement invalide");
            }
        }
    }

    private void ignorerEspaces() {
        while (position < texte.length() && Character.isWhitespace(texte.charAt(position))) {
            position++;
        }
    }

    private char regarder() {
        if (position >= texte.length()) {
            throw new IllegalArgumentException("Fin de JSON inattendue");
        }
        return texte.charAt(position);
    }

    private char lire() {
        char caractere = regarder();
        position++;
        return caractere;
    }

    private void attendre(char attendu) {
        if (lire() != attendu) {
            throw new IllegalArgumentException("Caractere attendu : " + attendu);
        }
    }
}
