package com.projet.mailly.exception;

import com.projet.mailly.util.Adresses;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Erreur metier sur un compte, et controles des champs d'inscription / connexion. */
public class UtilisateurException extends Exception {

    private static final long serialVersionUID = 1L;

    // Taille de la colonne utilisateur.login (adresse complete)
    public static final int LONGUEUR_MAX_LOGIN = 320;

    private static final Pattern FORMAT_LOGIN_SOUPLE = Pattern.compile("^[^\\s@]+@[^\\s@]+$");
    private static final Pattern FORMAT_NOM = Pattern.compile("^\\p{L}[\\p{L} '-]{0,79}$");
    private static final int LONGUEUR_MIN_MOT_DE_PASSE = 8;
    private static final int OCTETS_MAX_MOT_DE_PASSE = 128;

    public UtilisateurException(String message) {
        super(message);
    }

    public UtilisateurException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Connexion : simple forme "identifiant@domaine" (les anciens comptes restent acceptes). */
    public static void verifierLogin(String login) throws UtilisateurException {
        if (login == null || login.isBlank()) {
            throw new UtilisateurException("Le login est obligatoire.");
        }
        String normalise = login.trim();
        if (normalise.length() > LONGUEUR_MAX_LOGIN || !FORMAT_LOGIN_SOUPLE.matcher(normalise).matches()) {
            throw new UtilisateurException("Le login doit être de la forme identifiant@domaine.");
        }
    }

    /** Inscription : partie locale et domaine stricts (voir la classe Adresses). */
    public static void verifierNouveauLogin(String login) throws UtilisateurException {
        verifierLogin(login);
        String normalise = Adresses.normaliser(login);
        int arobase = normalise.indexOf('@');

        if (!Adresses.partieLocaleValide(normalise.substring(0, arobase))) {
            throw new UtilisateurException("L'identifiant (avant '@') ne peut contenir que des lettres minuscules "
                    + "sans accent, des chiffres, '.', '_' ou '-' (64 caractères maximum).");
        }
        verifierDomaine(normalise.substring(arobase + 1));
    }

    /** Nom de domaine syntaxiquement valide (ex. mailly.duckdns.org). */
    public static void verifierDomaine(String domaine) throws UtilisateurException {
        if (domaine == null || domaine.isBlank()) {
            throw new UtilisateurException("Le nom de domaine est obligatoire.");
        }
        if (!Adresses.domaineValide(Adresses.normaliser(domaine))) {
            throw new UtilisateurException("Nom de domaine invalide (exemple attendu : mondomaine.org).");
        }
    }

    /** Connexion : mot de passe present et de taille raisonnable. */
    public static void verifierMotDePasseConnexion(String motDePasse) throws UtilisateurException {
        if (motDePasse == null || motDePasse.isEmpty()) {
            throw new UtilisateurException("Le mot de passe est obligatoire.");
        }
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAX_MOT_DE_PASSE) {
            throw new UtilisateurException("Le mot de passe est trop long (128 octets maximum).");
        }
    }

    /** Inscription : 8 caracteres minimum, 128 octets maximum. */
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

    /** Nom ou prenom : lettres, espace, apostrophe, tiret ; 80 caracteres maximum. */
    public static void verifierNom(String valeur, String nomDuChamp) throws UtilisateurException {
        if (valeur == null || !FORMAT_NOM.matcher(valeur.trim()).matches()) {
            throw new UtilisateurException(
                    "Le champ " + nomDuChamp + " est invalide (lettres, espace, apostrophe, tiret ; 80 maximum).");
        }
    }
}
