package com.projet.mailly.service;

import com.projet.mailly.dao.IConversationDAO;
import com.projet.mailly.dao.IMessageChatDAO;
import com.projet.mailly.dao.IUtilisateurDAO;
import com.projet.mailly.dao.impl.ConversationDAOImpl;
import com.projet.mailly.dao.impl.MessageChatDAOImpl;
import com.projet.mailly.dao.impl.UtilisateurDAOImpl;
import com.projet.mailly.exception.ConversationException;
import com.projet.mailly.exception.MessageChatException;
import com.projet.mailly.model.Conversation;
import com.projet.mailly.model.MessageChat;
import com.projet.mailly.model.Utilisateur;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;

/** Regles du chat : seuls les participants d'une conversation peuvent la lire ou y ecrire. */
public class ChatService {

    private static final int TAILLE_PAGE_HISTORIQUE = 50;

    private final IConversationDAO conversationDAO;
    private final IMessageChatDAO messageDAO;
    private final IUtilisateurDAO utilisateurDAO;

    public ChatService() {
        this(new ConversationDAOImpl(), new MessageChatDAOImpl(), new UtilisateurDAOImpl());
    }

    public ChatService(IConversationDAO conversationDAO, IMessageChatDAO messageDAO, IUtilisateurDAO utilisateurDAO) {
        this.conversationDAO = conversationDAO;
        this.messageDAO = messageDAO;
        this.utilisateurDAO = utilisateurDAO;
    }

    public int ouvrirConversationPrivee(int utilisateurId, int correspondantId)
            throws ConversationException, SQLException {
        ConversationException.verifierCorrespondant(utilisateurId, correspondantId);
        boolean correspondantActif = utilisateurDAO.trouverParId(correspondantId)
                .map(Utilisateur::isActif)
                .orElse(false);
        if (!correspondantActif) {
            throw new ConversationException("Ce correspondant n'existe pas.");
        }
        try {
            return conversationDAO.trouverOuCreerPrivee(utilisateurId, correspondantId);
        } catch (SQLIntegrityConstraintViolationException e) {
            // Creee au meme instant par l'autre participant : on relit
            return conversationDAO.trouverOuCreerPrivee(utilisateurId, correspondantId);
        }
    }

    public List<Conversation> listerConversations(int utilisateurId) throws SQLException {
        return conversationDAO.listerPourUtilisateur(utilisateurId);
    }

    public List<MessageChat> historique(int conversationId, int lecteurId, long avantId)
            throws ConversationException, SQLException {
        ConversationException.verifierParticipation(conversationDAO.estParticipant(conversationId, lecteurId));
        long borne = avantId <= 0 ? Long.MAX_VALUE : avantId;
        return messageDAO.listerAvant(conversationId, borne, TAILLE_PAGE_HISTORIQUE);
    }

    public MessageChat envoyer(int conversationId, Utilisateur expediteur, String contenu)
            throws ConversationException, MessageChatException, SQLException {
        MessageChatException.verifierContenu(contenu);
        ConversationException.verifierParticipation(conversationDAO.estParticipant(conversationId, expediteur.getId()));

        MessageChat message = new MessageChat();
        message.setConversationId(conversationId);
        message.setExpediteurId(expediteur.getId());
        message.setExpediteurNom(expediteur.getNomComplet());
        message.setContenu(contenu.strip());
        messageDAO.ajouter(message);
        return message;
    }

    public int marquerLus(int conversationId, int lecteurId) throws ConversationException, SQLException {
        ConversationException.verifierParticipation(conversationDAO.estParticipant(conversationId, lecteurId));
        return messageDAO.marquerLus(conversationId, lecteurId);
    }

    public List<Integer> participants(int conversationId) throws SQLException {
        return conversationDAO.listerParticipants(conversationId);
    }
}
