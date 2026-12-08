package com.projet.mailly.dao.impl;

import com.projet.mailly.dao.ConnexionBD;
import com.projet.mailly.dao.IMessageChatDAO;
import com.projet.mailly.model.MessageChat;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Messages du chat, pagines par id decroissant ("avant tel id"). */
public class MessageChatDAOImpl implements IMessageChatDAO {

    @Override
    public void ajouter(MessageChat message) throws SQLException {
        String sql = "INSERT INTO message_chat (conversation_id, expediteur_id, contenu) VALUES (?, ?, ?)";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            requete.setInt(1, message.getConversationId());
            requete.setInt(2, message.getExpediteurId());
            requete.setString(3, message.getContenu());
            requete.executeUpdate();
            try (ResultSet cles = requete.getGeneratedKeys()) {
                cles.next();
                message.setId(cles.getLong(1));
            }
        }

        String sqlDate = "SELECT date_envoi FROM message_chat WHERE id = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sqlDate)) {
            requete.setLong(1, message.getId());
            try (ResultSet resultat = requete.executeQuery()) {
                if (resultat.next()) {
                    message.setDateEnvoi(resultat.getTimestamp(1).toLocalDateTime());
                }
            }
        }
    }

    @Override
    public List<MessageChat> listerAvant(int conversationId, long avantId, int limite) throws SQLException {
        String sql = "SELECT m.id, m.conversation_id, m.expediteur_id, m.contenu, m.date_envoi, m.lu, "
                + "  CONCAT(u.prenom, ' ', u.nom) AS expediteur_nom "
                + "FROM message_chat m JOIN utilisateur u ON u.id = m.expediteur_id "
                + "WHERE m.conversation_id = ? AND m.id < ? "
                + "ORDER BY m.id DESC LIMIT ?";
        List<MessageChat> messages = new ArrayList<>();
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, conversationId);
            requete.setLong(2, avantId);
            requete.setInt(3, limite);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    MessageChat message = new MessageChat();
                    message.setId(resultat.getLong("id"));
                    message.setConversationId(resultat.getInt("conversation_id"));
                    message.setExpediteurId(resultat.getInt("expediteur_id"));
                    message.setExpediteurNom(resultat.getString("expediteur_nom"));
                    message.setContenu(resultat.getString("contenu"));
                    message.setDateEnvoi(resultat.getTimestamp("date_envoi").toLocalDateTime());
                    message.setLu(resultat.getBoolean("lu"));
                    messages.add(message);
                }
            }
        }
        Collections.reverse(messages);
        return messages;
    }

    @Override
    public int marquerLus(int conversationId, int lecteurId) throws SQLException {
        String sql = "UPDATE message_chat SET lu = 1 WHERE conversation_id = ? AND expediteur_id <> ? AND lu = 0";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, conversationId);
            requete.setInt(2, lecteurId);
            return requete.executeUpdate();
        }
    }
}
