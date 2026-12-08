package com.projet.mailly.service;

import com.projet.mailly.dao.IAppelDAO;
import com.projet.mailly.dao.ICompteSipDAO;
import com.projet.mailly.dao.impl.AppelDAOImpl;
import com.projet.mailly.dao.impl.CompteSipDAOImpl;
import com.projet.mailly.exception.AppelException;
import com.projet.mailly.model.Appel;
import com.projet.mailly.model.CompteSip;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Appels : comptes SIP et journal.
 * L'appel lui-meme (signalisation SIP + media) passe par Asterisk, directement depuis le navigateur.
 */
public class AppelService {

    private static final int TAILLE_HISTORIQUE = 30;

    private final IAppelDAO appelDAO;
    private final ICompteSipDAO compteSipDAO;

    public AppelService() {
        this(new AppelDAOImpl(), new CompteSipDAOImpl());
    }

    public AppelService(IAppelDAO appelDAO, ICompteSipDAO compteSipDAO) {
        this.appelDAO = appelDAO;
        this.compteSipDAO = compteSipDAO;
    }

    /** Extension + mot de passe SIP, transmis au navigateur pour s'enregistrer aupres d'Asterisk. */
    public Optional<CompteSip> compteSip(int utilisateurId) throws SQLException {
        return compteSipDAO.trouverParUtilisateur(utilisateurId);
    }

    public Optional<String> extensionDe(int utilisateurId) throws SQLException {
        return compteSipDAO.trouverParUtilisateur(utilisateurId).map(CompteSip::getExtension);
    }

    /** Ouvre le journal d'un appel sortant ; un utilisateur n'a qu'un appel a la fois. */
    public long commencer(int appelantId, int appeleId) throws AppelException, SQLException {
        AppelException.verifierCorrespondant(appelantId, appeleId);
        if (compteSipDAO.trouverParUtilisateur(appeleId).isEmpty()) {
            throw new AppelException("Ce correspondant n'a pas de compte d'appel.");
        }

        appelDAO.cloturerAppelsOuverts(appelantId);

        Appel appel = new Appel();
        appel.setAppelantId(appelantId);
        appel.setAppeleId(appeleId);
        appel.setStatut("EN_COURS");
        return appelDAO.ajouter(appel);
    }

    /** Clot le journal avec TERMINE, MANQUE ou REFUSE. */
    public void terminer(long appelId, int participantId, String statut) throws AppelException, SQLException {
        AppelException.verifierStatut(statut);
        if ("EN_COURS".equals(statut)) {
            throw new AppelException("Statut de fin invalide.");
        }
        if (!appelDAO.terminer(appelId, participantId, statut)) {
            throw new AppelException("Appel introuvable ou déjà terminé.");
        }
    }

    /** L'appele refuse : il ne connait que l'extension de l'appelant (identite SIP). */
    public void refuser(int appeleId, String extensionAppelant) throws AppelException, SQLException {
        if (extensionAppelant == null || !extensionAppelant.matches("\\d{1,20}")) {
            throw new AppelException("Extension invalide.");
        }
        Optional<Integer> appelantId = compteSipDAO.trouverUtilisateurParExtension(extensionAppelant);
        if (appelantId.isEmpty() || !appelDAO.refuser(appeleId, appelantId.get())) {
            throw new AppelException("Appel introuvable ou déjà terminé.");
        }
    }

    public List<Appel> historique(int utilisateurId) throws SQLException {
        return appelDAO.listerPourUtilisateur(utilisateurId, TAILLE_HISTORIQUE);
    }
}
