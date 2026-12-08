package com.projet.mailly.dao;

import com.projet.mailly.model.Appel;
import java.sql.SQLException;
import java.util.List;

public interface IAppelDAO {

    /** Ouvre une ligne de journal "EN_COURS" et renvoie son id. */
    long ajouter(Appel appel) throws SQLException;

    /** Clot l'appel si l'utilisateur y participe et s'il n'est pas deja clos. */
    boolean terminer(long appelId, int participantId, String statut) throws SQLException;

    /** Marque REFUSE le dernier appel encore ouvert de appelantId vers appeleId. */
    boolean refuser(int appeleId, int appelantId) throws SQLException;

    /** Clot les appels restes ouverts (page fermee pendant un appel) lances par cet utilisateur. */
    int cloturerAppelsOuverts(int appelantId) throws SQLException;

    List<Appel> listerPourUtilisateur(int utilisateurId, int limite) throws SQLException;
}
