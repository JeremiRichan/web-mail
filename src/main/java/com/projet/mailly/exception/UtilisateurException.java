package com.projet.mailly.exception;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class UtilisateurException extends Exception {

    private static final long serialVersionUID = 1L;

    private static final int LONGUEUR_MAX_LOGIN = 64;
    private static final Pattern FORMAT_LOGIN_AVEC_AROBASE = Pattern.compile("^[^\\s@]+@[^\\s@]+$");
    private static final Pattern FORMAT_NOM = Pattern.compile("^\\p{L}[\\p{L} '-]{0,79}$");
    private static final int LONGUEUR_MIN_MOT_DE_PASSE = 8;
    private static final int OCTETS_MAX_MOT_DE_PASSE = 128;

    public UtilisateurException(String message) {
        super(message);
    }

    public UtilisateurException(String message, Throwable cause) {
        super(message, cause);
    }

    public static void verifierLogin(String login) throws UtilisateurException {
        if (login == null || login.isBlank()) {
            throw new UtilisateurException("Le login est obligatoire.");
        }
        String normalise = login.trim();
        if (normalise.length() > LONGUEUR_MAX_LOGIN) {
            throw new UtilisateurException(
                "Le login ne doit pas dépasser " + LONGUEUR_MAX_LOGIN + " caractères.");
        }
        for (int i = 0; i < normalise.length(); i++) {
            char c = normalise.charAt(i);
            if (Character.isISOControl(c) || Character.isWhitespace(c)) {
                throw new UtilisateurException(
                    "Le login ne doit pas contenir d'espaces ni de caractères de contrôle.");
            }
        }
        if (!FORMAT_LOGIN_AVEC_AROBASE.matcher(normalise).matches()) {
            throw new UtilisateurException("Le login doit contenir '@' (format identifiant@domaine).");
        }
    }

    public static void verifierMotDePasseConnexion(String motDePasse) throws UtilisateurException {
        if (motDePasse == null || motDePasse.isEmpty()) {
            throw new UtilisateurException("Le mot de passe est obligatoire.");
        }
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAX_MOT_DE_PASSE) {
            throw new UtilisateurException("Le mot de passe est trop long (128 octets maximum).");
        }
    }

    public static void verifierMotDePasse(String motDePasse) throws UtilisateurException {
        if (motDePasse == null || motDePasse.length() < LONGUEUR_MIN_MOT_DE_PASSE) {
            throw new UtilisateurException("Le mot de passe doit contenir au moins 8 caractères.");
        }
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAX_MOT_DE_PASSE) {
            throw new UtilisateurException("Le mot de passe est trop long (128 octets maximum).");
        }
    }

    public static void verifierConfirmation(String motDePasse, String confirmation) throws UtilisateurException {
        if (confirmation == null || confirmation.isEmpty()) {
            throw new UtilisateurException("La confirmation du mot de passe est obligatoire.");
        }
        if (motDePasse == null || !motDePasse.equals(confirmation)) {
            throw new UtilisateurException("Les deux mots de passe ne correspondent pas.");
        }
    }

    public static void verifierNom(String valeur, String nomDuChamp) throws UtilisateurException {
        if (valeur == null || !FORMAT_NOM.matcher(valeur.trim()).matches()) {
            throw new UtilisateurException(
                "Le champ " + nomDuChamp + " est invalide (lettres, espace, apostrophe, tiret ; 80 maximum).");
        }
    }
}