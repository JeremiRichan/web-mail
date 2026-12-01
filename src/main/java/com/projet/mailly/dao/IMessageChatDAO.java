package com.projet.mailly.dao;

import com.projet.mailly.model.MessageChat;
import java.sql.SQLException;
import java.util.List;

public interface IMessageChatDAO {

    void ajouter(MessageChat message) throws SQLException;

    List<MessageChat> listerAvant(int conversationId, long avantId, int limite) throws SQLException;

    int marquerLus(int conversationId, int lecteurId) throws SQLException;
}
