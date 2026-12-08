package com.projet.mailly.service;

import com.projet.mailly.dao.IUtilisateurDAO;
import com.projet.mailly.dao.impl.UtilisateurDAOImpl;
import com.projet.mailly.exception.UtilisateurException;
import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.util.Adresses;
import com.projet.mailly.util.FiltreDomaines;
import com.projet.mailly.util.MotDePasse;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/** Comptes : inscription, authentification, liste des contacts. */
public class UtilisateurService {

    // Hash calcule une fois : un login inconnu prend le meme temps qu'un mauvais mot de passe
    private static final String HASH_FACTICE = MotDePasse.hacher("compte-inexistant-0000");
    private static final SecureRandom ALEA = new SecureRandom();

    private final IUtilisateurDAO utilisateurDAO;

    public UtilisateurService() {
        this(new UtilisateurDAOImpl());
    }

    public UtilisateurService(IUtilisateurDAO utilisateurDAO) {
        this.utilisateurDAO = utilisateurDAO;
    }

    /**
     * Inscrit un utilisateur "identifiant@domaine".
     * Le domaine est cree s'il n'existe pas, apres passage dans le filtre anti-detournement.
     */
    public Utilisateur inscrire(String login, String motDePasse, String confirmation, String nom, String prenom)
            throws UtilisateurException, SQLException {

        UtilisateurException.verifierNouveauLogin(login);
        UtilisateurException.verifierNom(prenom, "prénom");
        UtilisateurException.verifierNom(nom, "nom");
        UtilisateurException.verifierMotDePasse(motDePasse);
        UtilisateurException.verifierConfirmation(motDePasse, confirmation);

        String adresse = Adresses.normaliser(login);
        int arobase = adresse.indexOf('@');
        String partieLocale = adresse.substring(0, arobase);
        String domaine = adresse.substring(arobase + 1);

        FiltreDomaines.Verdict verdict = FiltreDomaines.verifier(domaine);
        if (!verdict.accepte()) {
            throw new UtilisateurException(verdict.motif());
        }
        if (utilisateurDAO.existeLogin(adresse)) {
            throw new UtilisateurException("Ce login est déjà utilisé.");
        }

        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setLogin(adresse);
        utilisateur.setEmail(adresse);
        utilisateur.setMotDePasseHash(MotDePasse.hacher(motDePasse));
        utilisateur.setNom(nom.trim());
        utilisateur.setPrenom(prenom.trim());
        // Meme chemin que Dovecot (/var/vmail/%d/%n) : la partie locale est deja sure
        utilisateur.setMaildir(domaine + "/" + partieLocale + "/");
        utilisateur.setActif(true);

        CompteSip compteSip = new CompteSip();
        compteSip.setMotDePasseSip(genererSecretSip());

        try {
            utilisateurDAO.ajouterAvecCompteSip(utilisateur, compteSip, domaine);
        } catch (SQLIntegrityConstraintViolationException e) {
            // Deux inscriptions simultanees avec le meme login
            throw new UtilisateurException("Ce login est déjà utilisé.", e);
        }

        utilisateur.setMotDePasseHash(null);
        return utilisateur;
    }

    /** Renvoie l'utilisateur si login et mot de passe sont bons, sans reveler lequel est faux. */
    public Optional<Utilisateur> authentifier(String login, String motDePasse)
            throws UtilisateurException, SQLException {

        UtilisateurException.verifierLogin(login);
        UtilisateurException.verifierMotDePasseConnexion(motDePasse);

        Optional<Utilisateur> trouve = utilisateurDAO.trouverParLogin(Adresses.normaliser(login));

        if (trouve.isEmpty() || !trouve.get().isActif()) {
            MotDePasse.verifier(motDePasse, HASH_FACTICE);
            return Optional.empty();
        }
        if (!MotDePasse.verifier(motDePasse, trouve.get().getMotDePasseHash())) {
            return Optional.empty();
        }

        trouve.get().setMotDePasseHash(null);   // le hash ne part pas en session
        return trouve;
    }

    public List<Utilisateur> listerContacts(int utilisateurConnecteId) throws SQLException {
        return utilisateurDAO.listerActifsSauf(utilisateurConnecteId);
    }

    public Optional<Utilisateur> trouverParId(int id) throws SQLException {
        Optional<Utilisateur> trouve = utilisateurDAO.trouverParId(id);
        trouve.ifPresent(utilisateur -> utilisateur.setMotDePasseHash(null));
        return trouve;
    }

    /** Mot de passe SIP aleatoire (192 bits), jamais saisi par l'utilisateur. */
    private static String genererSecretSip() {
        byte[] octets = new byte[24];
        ALEA.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }
}
