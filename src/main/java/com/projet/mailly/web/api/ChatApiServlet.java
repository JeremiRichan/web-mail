package com.projet.mailly.web.api;

import com.projet.mailly.exception.ConversationException;
import com.projet.mailly.model.Conversation;
import com.projet.mailly.model.MessageChat;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.service.ChatService;
import com.projet.mailly.util.EcrivainJson;
import com.projet.mailly.web.websocket.ChatEndpoint;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * API JSON du chat (le temps reel passe par le WebSocket ChatEndpoint).
 * GET  /api/chat/conversations | messages
 * POST /api/chat/ouvrir   (jeton CSRF obligatoire)
 */
@WebServlet("/api/chat/*")
public class ChatApiServlet extends ApiServlet {

    private static final long serialVersionUID = 1L;

    private final transient ChatService chatService = new ChatService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            switch (action) {
                case "/conversations" -> envoyerConversations(utilisateur, reponse);
                case "/messages" -> envoyerHistorique(utilisateur, requete, reponse);
                default -> reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (ConversationException e) {
            repondreErreurClient(reponse, e.getMessage());
        } catch (SQLException e) {
            repondreErreurServeur(reponse, "Chat : " + action, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        if (refuserSansJetonCsrf(requete, reponse)) {
            return;
        }
        Utilisateur utilisateur = utilisateurConnecte(requete);
        String action = requete.getPathInfo() == null ? "" : requete.getPathInfo();
        try {
            if ("/ouvrir".equals(action)) {
                int conversationId = chatService.ouvrirConversationPrivee(
                        utilisateur.getId(), entier(requete.getParameter("correspondantId"), -1));
                repondreOk(reponse, new EcrivainJson().ajouter("conversationId", conversationId));
            } else {
                reponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (ConversationException e) {
            repondreErreurClient(reponse, e.getMessage());
        } catch (SQLException e) {
            repondreErreurServeur(reponse, "Chat : " + action, e);
        }
    }

    private void envoyerConversations(Utilisateur utilisateur, HttpServletResponse reponse) throws SQLException, IOException {
        List<EcrivainJson> conversations = new ArrayList<>();
        for (Conversation conversation : chatService.listerConversations(utilisateur.getId())) {
            conversations.add(new EcrivainJson()
                    .ajouter("id", conversation.getId())
                    .ajouter("correspondantId", conversation.getCorrespondantId())
                    .ajouter("correspondantNom", conversation.getCorrespondantNom())
                    .ajouter("nonLus", conversation.getNombreNonLus())
                    .ajouter("enLigne", ChatEndpoint.estEnLigne(conversation.getCorrespondantId())));
        }
        repondreOk(reponse, new EcrivainJson().ajouter("conversations", conversations));
    }

    private void envoyerHistorique(Utilisateur utilisateur, HttpServletRequest requete, HttpServletResponse reponse)
            throws ConversationException, SQLException, IOException {
        int conversationId = entier(requete.getParameter("conversationId"), -1);
        long avantId = entierLong(requete.getParameter("avant"), 0);
        List<EcrivainJson> messages = new ArrayList<>();
        for (MessageChat message : chatService.historique(conversationId, utilisateur.getId(), avantId)) {
            messages.add(new EcrivainJson()
                    .ajouter("id", message.getId())
                    .ajouter("expediteurId", message.getExpediteurId())
                    .ajouter("expediteurNom", message.getExpediteurNom())
                    .ajouter("contenu", message.getContenu())
                    .ajouter("dateEnvoi", message.getDateEnvoi())
                    .ajouter("lu", message.isLu()));
        }
        repondreOk(reponse, new EcrivainJson().ajouter("conversationId", conversationId).ajouter("messages", messages));
    }
}
