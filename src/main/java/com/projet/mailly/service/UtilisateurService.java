package com.projet.mailly.service;

import com.projet.mailly.dao.IUtilisateurDAO;
import com.projet.mailly.dao.impl.UtilisateurDAOImpl;
import com.projet.mailly.exception.UtilisateurException;
import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.util.MotDePasse;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

public class UtilisateurService {

    // Meme temps de reponse que le login existe ou non
    private static final String HASH_FACTICE = MotDePasse.hacher("compte-inexistant-0000");
    private static final SecureRandom ALEA = new SecureRandom();

    private final IUtilisateurDAO utilisateurDAO;

    public UtilisateurService() {
        this(new UtilisateurDAOImpl());
    }

    public UtilisateurService(IUtilisateurDAO utilisateurDAO) {
        this.utilisateurDAO = utilisateurDAO;
    }

    public Utilisateur inscrire(String login, String motDePasse, String confirmation,
                                String nom, String prenom, String domaine)
            throws UtilisateurException, SQLException {

        UtilisateurException.verifierLogin(login);
        String loginNormalise = normaliserLogin(login);
        UtilisateurException.verifierNom(prenom, "prénom");
        UtilisateurException.verifierNom(nom, "nom");
        UtilisateurException.verifierMotDePasse(motDePasse);
        UtilisateurException.verifierConfirmation(motDePasse, confirmation);

        if (utilisateurDAO.existeLogin(loginNormalise)) {
            throw new UtilisateurException("Ce login est déjà utilisé.");
        }
        int domaineId = utilisateurDAO.trouverIdDomaine(domaine)
                .orElseThrow(() -> new UtilisateurException("Domaine de messagerie inconnu : " + domaine));

        String partieLocale = extrairePartieLocale(loginNormalise);
        String maildirSafe = partieLocale.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (maildirSafe.isBlank()) {
            maildirSafe = "utilisateur";
        }
        String email = partieLocale + "@" + domaine;

        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setDomaineId(domaineId);
        utilisateur.setLogin(loginNormalise);
        utilisateur.setEmail(email);
        utilisateur.setMotDePasseHash(MotDePasse.hacher(motDePasse));
        utilisateur.setNom(nom.trim());
        utilisateur.setPrenom(prenom.trim());
        utilisateur.setMaildir(domaine + "/" + maildirSafe + "/");
        utilisateur.setActif(true);

        CompteSip compteSip = new CompteSip();
        compteSip.setMotDePasseSip(genererSecretSip());

        try {
            utilisateurDAO.ajouterAvecCompteSip(utilisateur, compteSip);
        } catch (SQLIntegrityConstraintViolationException e) {
            // Deux inscriptions simultanees avec le meme login
            throw new UtilisateurException("Ce login est déjà utilisé.", e);
        }
        utilisateur.setMotDePasseHash(null);
        return utilisateur;
    }

    public Optional<Utilisateur> authentifier(String login, String motDePasse)
            throws UtilisateurException, SQLException {
        UtilisateurException.verifierLogin(login);
        UtilisateurException.verifierMotDePasseConnexion(motDePasse);

        String loginNormalise = normaliserLogin(login);
        Optional<Utilisateur> trouve = utilisateurDAO.trouverParLogin(loginNormalise);

        if (trouve.isEmpty() || !trouve.get().isActif()) {
            MotDePasse.verifier(motDePasse, HASH_FACTICE);
            return Optional.empty();
        }
        if (!MotDePasse.verifier(motDePasse, trouve.get().getMotDePasseHash())) {
            return Optional.empty();
        }
        trouve.get().setMotDePasseHash(null);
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

    private static String normaliserLogin(String login) {
        return login == null ? "" : login.trim().toLowerCase();
    }

    private static String extrairePartieLocale(String login) {
        int arobase = login.indexOf('@');
        return arobase > 0 ? login.substring(0, arobase) : login;
    }

    private static String genererSecretSip() {
        byte[] octets = new byte[24];
        ALEA.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }
}