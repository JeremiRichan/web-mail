package com.projet.mailly.util;

/** Echappement HTML, utilise dans les JSP via la fonction ${o:html(...)}. */
public final class Html {

    private Html() {
    }

    public static String echapper(Object valeur) {
        if (valeur == null) {
            return "";
        }
        String texte = valeur.toString();
        StringBuilder sortie = new StringBuilder(texte.length() + 16);
        for (int i = 0; i < texte.length(); i++) {
            char caractere = texte.charAt(i);
            switch (caractere) {
                case '<' -> sortie.append("&lt;");
                case '>' -> sortie.append("&gt;");
                case '&' -> sortie.append("&amp;");
                case '"' -> sortie.append("&quot;");
                case '\'' -> sortie.append("&#39;");
                default -> sortie.append(caractere);
            }
        }
        return sortie.toString();
    }
}
