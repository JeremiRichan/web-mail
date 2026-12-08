package com.projet.mailly.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Format unique des adresses mail, partage par l'inscription et l'envoi de mails.
 *
 * La partie locale est volontairement restreinte (minuscules, chiffres, . _ -) :
 * Postfix (colonne maildir) et Dovecot (%n) calculent ainsi exactement le meme
 * dossier /var/vmail/domaine/partie_locale, sans caractere a transformer.
 */
public final class Adresses {

    public static final int LONGUEUR_MAX_PARTIE_LOCALE = 64;
    public static final int LONGUEUR_MAX_DOMAINE = 253;

    // Commence et finit par une lettre ou un chiffre, pas de points consecutifs
    private static final Pattern PARTIE_LOCALE =
            Pattern.compile("^[a-z0-9](?:[a-z0-9_-]|\\.(?!\\.))*[a-z0-9]$|^[a-z0-9]$");

    // Labels de 63 caracteres maximum, extension alphabetique d'au moins 2 lettres
    private static final Pattern DOMAINE =
            Pattern.compile("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$");

    // Adresse saisie par un utilisateur comme destinataire (partie locale plus souple)
    private static final Pattern DESTINATAIRE =
            Pattern.compile("^[A-Za-z0-9._%+-]{1,64}@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,63}$");

    private Adresses() {
    }

    /** Met en minuscules et retire les espaces autour. */
    public static String normaliser(String texte) {
        return texte == null ? "" : texte.trim().toLowerCase(Locale.ROOT);
    }

    /** Partie locale autorisee pour un compte mailly (ex. "jean.dupont"). */
    public static boolean partieLocaleValide(String partieLocale) {
        return partieLocale != null
                && partieLocale.length() <= LONGUEUR_MAX_PARTIE_LOCALE
                && PARTIE_LOCALE.matcher(partieLocale).matches();
    }

    /** Nom de domaine syntaxiquement valide (ex. "mailly.duckdns.org"). */
    public static boolean domaineValide(String domaine) {
        return domaine != null
                && domaine.length() <= LONGUEUR_MAX_DOMAINE
                && DOMAINE.matcher(domaine).matches();
    }

    /** Adresse de destinataire acceptee a l'envoi d'un mail. */
    public static boolean destinataireValide(String adresse) {
        return adresse != null && adresse.length() <= 320 && DESTINATAIRE.matcher(adresse).matches();
    }
}
