package com.projet.mailly.dao.impl;

import com.projet.mailly.dao.ConnexionBD;
import com.projet.mailly.dao.IConversationDAO;
import com.projet.mailly.model.Conversation;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Conversations privees du chat ; cle_privee "petitId-grandId" garantit une seule conversation par paire. */
public class ConversationDAOImpl implements IConversationDAO {

    @Override
    public int trouverOuCreerPrivee(int utilisateurA, int utilisateurB) throws SQLException {
        String clePrivee = Math.min(utilisateurA, utilisateurB) + "-" + Math.max(utilisateurA, utilisateurB);

        try (Connection connexion = ConnexionBD.obtenir()) {
            boolean ancienAutoCommit = connexion.getAutoCommit();
            connexion.setAutoCommit(false);
            try {
                String sqlRecherche = "SELECT id FROM conversation WHERE cle_privee = ? FOR UPDATE";
                try (PreparedStatement requete = connexion.prepareStatement(sqlRecherche)) {
                    requete.setString(1, clePrivee);
                    try (ResultSet resultat = requete.executeQuery()) {
                        if (resultat.next()) {
                            int idExistant = resultat.getInt(1);
                            connexion.commit();
                            return idExistant;
                        }
                    }
                }

                int conversationId;
                String sqlCreation = "INSERT INTO conversation (type, cle_privee) VALUES ('PRIVEE', ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlCreation, Statement.RETURN_GENERATED_KEYS)) {
                    requete.setString(1, clePrivee);
                    requete.executeUpdate();
                    try (ResultSet cles = requete.getGeneratedKeys()) {
                        cles.next();
                        conversationId = cles.getInt(1);
                    }
                }

                String sqlParticipants = "INSERT INTO participant (conversation_id, utilisateur_id) VALUES (?, ?), (?, ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlParticipants)) {
                    requete.setInt(1, conversationId);
                    requete.setInt(2, utilisateurA);
                    requete.setInt(3, conversationId);
                    requete.setInt(4, utilisateurB);
                    requete.executeUpdate();
                }

                connexion.commit();
                return conversationId;
            } catch (SQLException e) {
                connexion.rollback();
                throw e;
            } finally {
                connexion.setAutoCommit(ancienAutoCommit);
            }
        }
    }

    @Override
    public List<Conversation> listerPourUtilisateur(int utilisateurId) throws SQLException {
        String sql = "SELECT c.id, c.type, c.nom, c.date_creation, "
                + "  autre.id AS correspondant_id, CONCAT(autre.prenom, ' ', autre.nom) AS correspondant_nom, "
                + "  (SELECT COUNT(*) FROM message_chat m "
                + "     WHERE m.conversation_id = c.id AND m.lu = 0 AND m.expediteur_id <> ?) AS non_lus "
                + "FROM conversation c "
                + "JOIN participant moi ON moi.conversation_id = c.id AND moi.utilisateur_id = ? "
                + "JOIN participant p ON p.conversation_id = c.id AND p.utilisateur_id <> ? "
                + "JOIN utilisateur autre ON autre.id = p.utilisateur_id "
                + "WHERE c.type = 'PRIVEE' "
                + "ORDER BY (SELECT MAX(m2.id) FROM message_chat m2 WHERE m2.conversation_id = c.id) DESC, c.id DESC "
                + "LIMIT 200";
        List<Conversation> conversations = new ArrayList<>();
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, utilisateurId);
            requete.setInt(2, utilisateurId);
            requete.setInt(3, utilisateurId);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    Conversation conversation = new Conversation();
                    conversation.setId(resultat.getInt("id"));
                    conversation.setType(resultat.getString("type"));
                    conversation.setNom(resultat.getString("nom"));
                    Timestamp dateCreation = resultat.getTimestamp("date_creation");
                    conversation.setDateCreation(dateCreation == null ? null : dateCreation.toLocalDateTime());
                    conversation.setCorrespondantId(resultat.getInt("correspondant_id"));
                    conversation.setCorrespondantNom(resultat.getString("correspondant_nom"));
                    conversation.setNombreNonLus(resultat.getInt("non_lus"));
                    conversations.add(conversation);
                }
            }
        }
        return conversations;
    }

    @Override
    public boolean estParticipant(int conversationId, int utilisateurId) throws SQLException {
        String sql = "SELECT 1 FROM participant WHERE conversation_id = ? AND utilisateur_id = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, conversationId);
            requete.setInt(2, utilisateurId);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next();
            }
        }
    }

    @Override
    public List<Integer> listerParticipants(int conversationId) throws SQLException {
        String sql = "SELECT utilisateur_id FROM participant WHERE conversation_id = ?";
        List<Integer> participants = new ArrayList<>();
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, conversationId);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    participants.add(resultat.getInt(1));
                }
            }
        }
        return participants;
    }
}
