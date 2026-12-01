package com.projet.mailly.dao;

import com.projet.mailly.model.Appel;
import java.sql.SQLException;
import java.util.List;

public interface IAppelDAO {

    long ajouter(Appel appel) throws SQLException;

    boolean terminer(long appelId, int participantId, String statut) throws SQLException;

    List<Appel> listerPourUtilisateur(int utilisateurId, int limite) throws SQLException;
}
