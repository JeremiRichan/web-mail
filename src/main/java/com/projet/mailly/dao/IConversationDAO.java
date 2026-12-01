package com.projet.mailly.dao;

import com.projet.mailly.model.Conversation;
import java.sql.SQLException;
import java.util.List;

public interface IConversationDAO {

    int trouverOuCreerPrivee(int utilisateurA, int utilisateurB) throws SQLException;

    List<Conversation> listerPourUtilisateur(int utilisateurId) throws SQLException;

    boolean estParticipant(int conversationId, int utilisateurId) throws SQLException;

    List<Integer> listerParticipants(int conversationId) throws SQLException;
}
