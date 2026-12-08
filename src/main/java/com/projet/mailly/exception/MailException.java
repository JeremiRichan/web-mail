package com.projet.mailly.exception;

import com.projet.mailly.util.Adresses;
import java.util.Set;

/**
 * Erreur de messagerie.
 * Sans cause : erreur de saisie (renvoyee telle quelle a l'utilisateur, code 400).
 * Avec cause : panne IMAP/SMTP (journalisee, code 500).
 */
public class MailException extends Exception {

    private static final long serialVersionUID = 1L;

    private static final Set<String> DOSSIERS_AUTORISES = Set.of("INBOX", "Sent", "Drafts", "Trash");
    private static final int NOMBRE_MAX_DESTINATAIRES = 20;
    private static final int LONGUEUR_MAX_SUJET = 255;
    private static final int LONGUEUR_MAX_CORPS = 200_000;

    public MailException(String message) {
        super(message);
    }

    public MailException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Decoupe "a@x.org, b@y.org" et controle chaque adresse. */
    public static String[] verifierDestinataires(String liste, boolean obligatoire) throws MailException {
        if (liste == null || liste.isBlank()) {
            if (obligatoire) {
                throw new MailException("Indiquez au moins un destinataire.");
            }
            return new String[0];
        }

        String[] adresses = liste.trim().split("[,;\\s]+");
        if (adresses.length > NOMBRE_MAX_DESTINATAIRES) {
            throw new MailException("20 destinataires au maximum.");
        }
        for (String adresse : adresses) {
            if (!Adresses.destinataireValide(adresse)) {
                throw new MailException("Adresse invalide : " + adresse);
            }
        }
        return adresses;
    }

    public static void verifierSujet(String sujet) throws MailException {
        if (sujet == null) {
            return;
        }
        if (sujet.length() > LONGUEUR_MAX_SUJET) {
            throw new MailException("Le sujet dépasse 255 caractères.");
        }
        // Un retour a la ligne permettrait d'injecter des en-tetes mail
        if (sujet.contains("\r") || sujet.contains("\n")) {
            throw new MailException("Le sujet ne doit pas contenir de retour à la ligne.");
        }
    }

    public static void verifierCorps(String corps) throws MailException {
        if (corps != null && corps.length() > LONGUEUR_MAX_CORPS) {
            throw new MailException("Le message est trop long.");
        }
    }

    /** Seuls les 4 dossiers standard sont accessibles. */
    public static void verifierDossier(String dossier) throws MailException {
        if (dossier == null || !DOSSIERS_AUTORISES.contains(dossier)) {
            throw new MailException("Dossier inconnu.");
        }
    }
}
