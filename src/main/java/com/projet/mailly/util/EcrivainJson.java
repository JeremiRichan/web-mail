package com.projet.mailly.util;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Construction d'objets JSON sans bibliotheque externe. */
public final class EcrivainJson {

    private final Map<String, Object> champs = new LinkedHashMap<>();

    public EcrivainJson ajouter(String cle, Object valeur) {
        champs.put(cle, valeur);
        return this;
    }

    @Override
    public String toString() {
        StringBuilder sortie = new StringBuilder();
        ecrireValeur(sortie, champs);
        return sortie.toString();
    }

    public static String erreur(String message) {
        return new EcrivainJson().ajouter("erreur", message).toString();
    }

    private static void ecrireValeur(StringBuilder sortie, Object valeur) {
        if (valeur == null) {
            sortie.append("null");
        } else if (valeur instanceof EcrivainJson objet) {
            ecrireValeur(sortie, objet.champs);
        } else if (valeur instanceof Map<?, ?> table) {
            sortie.append('{');
            Iterator<? extends Map.Entry<?, ?>> iterateur = table.entrySet().iterator();
            while (iterateur.hasNext()) {
                Map.Entry<?, ?> entree = iterateur.next();
                ecrireChaine(sortie, String.valueOf(entree.getKey()));
                sortie.append(':');
                ecrireValeur(sortie, entree.getValue());
                if (iterateur.hasNext()) {
                    sortie.append(',');
                }
            }
            sortie.append('}');
        } else if (valeur instanceof List<?> liste) {
            sortie.append('[');
            for (int i = 0; i < liste.size(); i++) {
                if (i > 0) {
                    sortie.append(',');
                }
                ecrireValeur(sortie, liste.get(i));
            }
            sortie.append(']');
        } else if (valeur instanceof Number || valeur instanceof Boolean) {
            sortie.append(valeur);
        } else if (valeur instanceof LocalDateTime dateLocale) {
            // La connexion MySQL travaille en UTC (time_zone='+00:00') : le navigateur convertit en heure locale
            ecrireChaine(sortie, dateLocale.atZone(ZoneOffset.UTC).toInstant().toString());
        } else if (valeur instanceof Date date) {
            ecrireChaine(sortie, date.toInstant().toString());
        } else {
            ecrireChaine(sortie, valeur.toString());
        }
    }

    private static void ecrireChaine(StringBuilder sortie, String texte) {
        sortie.append('"');
        for (int i = 0; i < texte.length(); i++) {
            char caractere = texte.charAt(i);
            switch (caractere) {
                case '"' -> sortie.append("\\\"");
                case '\\' -> sortie.append("\\\\");
                case '\n' -> sortie.append("\\n");
                case '\r' -> sortie.append("\\r");
                case '\t' -> sortie.append("\\t");
                case '<' -> sortie.append("\\u003c");
                case '>' -> sortie.append("\\u003e");
                case '&' -> sortie.append("\\u0026");
                default -> {
                    if (caractere < 0x20 || caractere == 0x2028 || caractere == 0x2029) {
                        sortie.append(String.format("\\u%04x", (int) caractere));
                    } else {
                        sortie.append(caractere);
                    }
                }
            }
        }
        sortie.append('"');
    }
}
