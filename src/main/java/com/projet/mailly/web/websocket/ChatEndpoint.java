package com.projet.mailly.web.websocket;

import com.projet.mailly.exception.ConversationException;
import com.projet.mailly.exception.MessageChatException;
import com.projet.mailly.model.MessageChat;
import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.service.ChatService;
import com.projet.mailly.util.EcrivainJson;
import com.projet.mailly.util.LecteurJson;
import jakarta.websocket.CloseReason;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Chat temps reel : wss://serveur/ws/chat.
 * Messages recus (JSON) : {type: "envoyer" | "ecrit" | "lu", conversationId, contenu?}
 * Messages emis : message, ecrit, lu, presence, erreur.
 */
@ServerEndpoint(value = "/ws/chat", configurator = ConfigurateurChat.class)
public class ChatEndpoint {

    private static final Logger JOURNAL = Logger.getLogger(ChatEndpoint.class.getName());

    // Connexions ouvertes par utilisateur (plusieurs onglets possibles)
    private static final Map<Integer, Set<Session>> SESSIONS_PAR_UTILISATEUR = new ConcurrentHashMap<>();

    private static final ChatService CHAT_SERVICE = new ChatService();
    private static final String PROPRIETE_DEBIT = "debit";
    private static final long FENETRE_DEBIT_MS = 10_000;
    private static final int EVENEMENTS_MAX_PAR_FENETRE = 20;

    public static boolean estEnLigne(int utilisateurId) {
        Set<Session> sessions = SESSIONS_PAR_UTILISATEUR.get(utilisateurId);
        return sessions != null && !sessions.isEmpty();
    }

    @OnOpen
    public void ouverture(Session session, EndpointConfig configuration) throws IOException {
        Object utilisateur = configuration.getUserProperties().get(ConfigurateurChat.PROPRIETE_UTILISATEUR);
        if (!(utilisateur instanceof Utilisateur connecte)) {
            session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "Non authentifie"));
            return;
        }
        session.getUserProperties().put(ConfigurateurChat.PROPRIETE_UTILISATEUR, connecte);
        session.setMaxIdleTimeout(0);

        // compute() est atomique par utilisateur : pas de course avec une fermeture simultanee
        boolean[] premiereConnexion = {false};
        SESSIONS_PAR_UTILISATEUR.compute(connecte.getId(), (cle, sessions) -> {
            Set<Session> ensemble = sessions == null ? new CopyOnWriteArraySet<>() : sessions;
            premiereConnexion[0] = ensemble.isEmpty();
            ensemble.add(session);
            return ensemble;
        });
        if (premiereConnexion[0]) {
            diffuserATous(presence(connecte.getId(), true));
        }
    }

    @OnMessage(maxMessageSize = 16384)
    public void reception(String texte, Session session) {
        Utilisateur expediteur = (Utilisateur) session.getUserProperties().get(ConfigurateurChat.PROPRIETE_UTILISATEUR);
        if (expediteur == null) {
            return;
        }
        if (depasseLeDebit(session)) {
            envoyer(session, erreur("Trop de messages, patientez quelques secondes."));
            return;
        }
        try {
            Map<String, Object> donnees = LecteurJson.lireObjet(texte);
            String type = String.valueOf(donnees.get("type"));
            int conversationId = donnees.get("conversationId") instanceof Number nombre ? nombre.intValue() : -1;

            switch (type) {
                case "envoyer" -> {
                    Object contenu = donnees.get("contenu");
                    MessageChat message = CHAT_SERVICE.envoyer(conversationId, expediteur,
                            contenu instanceof String chaine ? chaine : null);
                    diffuserAuxParticipants(conversationId, messageJson(message), null);
                }
                case "ecrit" -> {
                    if (CHAT_SERVICE.participants(conversationId).contains(expediteur.getId())) {
                        String evenement = new EcrivainJson()
                                .ajouter("type", "ecrit")
                                .ajouter("conversationId", conversationId)
                                .ajouter("utilisateurId", expediteur.getId()).toString();
                        diffuserAuxParticipants(conversationId, evenement, expediteur.getId());
                    }
                }
                case "lu" -> {
                    CHAT_SERVICE.marquerLus(conversationId, expediteur.getId());
                    String evenement = new EcrivainJson()
                            .ajouter("type", "lu")
                            .ajouter("conversationId", conversationId)
                            .ajouter("lecteurId", expediteur.getId()).toString();
                    diffuserAuxParticipants(conversationId, evenement, expediteur.getId());
                }
                default -> envoyer(session, erreur("Type de message inconnu."));
            }
        } catch (IllegalArgumentException e) {
            envoyer(session, erreur("Message mal formé."));
        } catch (ConversationException | MessageChatException e) {
            envoyer(session, erreur(e.getMessage()));
        } catch (SQLException e) {
            JOURNAL.log(Level.SEVERE, "Chat : base de donnees", e);
            envoyer(session, erreur("Erreur du serveur, message non envoyé."));
        }
    }

    @OnClose
    public void fermeture(Session session) {
        Utilisateur utilisateur = (Utilisateur) session.getUserProperties().get(ConfigurateurChat.PROPRIETE_UTILISATEUR);
        if (utilisateur == null) {
            return;
        }
        boolean[] derniereConnexion = {false};
        SESSIONS_PAR_UTILISATEUR.computeIfPresent(utilisateur.getId(), (cle, sessions) -> {
            sessions.remove(session);
            derniereConnexion[0] = sessions.isEmpty();
            return sessions.isEmpty() ? null : sessions;   // null = retire l'utilisateur de la table
        });
        if (derniereConnexion[0]) {
            diffuserATous(presence(utilisateur.getId(), false));
        }
    }

    @OnError
    public void erreurTransport(Session session, Throwable erreur) {
        JOURNAL.log(Level.FINE, "Chat : erreur de transport", erreur);
    }

    // Au plus 20 evenements par fenetre de 10 secondes et par connexion
    private static boolean depasseLeDebit(Session session) {
        long maintenant = System.currentTimeMillis();
        @SuppressWarnings("unchecked")
        Deque<Long> horodatages = (Deque<Long>) session.getUserProperties()
                .computeIfAbsent(PROPRIETE_DEBIT, cle -> new ArrayDeque<Long>());
        synchronized (horodatages) {
            while (!horodatages.isEmpty() && maintenant - horodatages.peekFirst() > FENETRE_DEBIT_MS) {
                horodatages.pollFirst();
            }
            if (horodatages.size() >= EVENEMENTS_MAX_PAR_FENETRE) {
                return true;
            }
            horodatages.addLast(maintenant);
            return false;
        }
    }

    private static void diffuserAuxParticipants(int conversationId, String json, Integer saufUtilisateurId)
            throws SQLException {
        List<Integer> participants = CHAT_SERVICE.participants(conversationId);
        for (Integer participantId : participants) {
            if (participantId.equals(saufUtilisateurId)) {
                continue;
            }
            Set<Session> sessions = SESSIONS_PAR_UTILISATEUR.get(participantId);
            if (sessions != null) {
                sessions.forEach(destinataire -> envoyer(destinataire, json));
            }
        }
    }

    private static void diffuserATous(String json) {
        SESSIONS_PAR_UTILISATEUR.values().forEach(sessions -> sessions.forEach(session -> envoyer(session, json)));
    }

    private static void envoyer(Session session, String json) {
        if (!session.isOpen()) {
            return;
        }
        synchronized (session) {
            try {
                session.getBasicRemote().sendText(json);
            } catch (IOException | IllegalStateException e) {
                JOURNAL.log(Level.FINE, "Chat : envoi impossible", e);
            }
        }
    }

    private static String messageJson(MessageChat message) {
        return new EcrivainJson()
                .ajouter("type", "message")
                .ajouter("id", message.getId())
                .ajouter("conversationId", message.getConversationId())
                .ajouter("expediteurId", message.getExpediteurId())
                .ajouter("expediteurNom", message.getExpediteurNom())
                .ajouter("contenu", message.getContenu())
                .ajouter("dateEnvoi", message.getDateEnvoi())
                .toString();
    }

    private static String presence(int utilisateurId, boolean enLigne) {
        return new EcrivainJson()
                .ajouter("type", "presence")
                .ajouter("utilisateurId", utilisateurId)
                .ajouter("enLigne", enLigne).toString();
    }

    private static String erreur(String message) {
        return new EcrivainJson().ajouter("type", "erreur").ajouter("message", message).toString();
    }
}
