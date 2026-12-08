package com.projet.mailly.dao;

import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface IUtilisateurDAO {

    /**
     * Cree, dans une seule transaction : le domaine s'il n'existe pas, l'utilisateur,
     * son compte SIP et les lignes lues par Asterisk (ps_aors, ps_auths, ps_endpoints).
     */
    void ajouterAvecCompteSip(Utilisateur utilisateur, CompteSip compteSip, String nomDomaine) throws SQLException;

    Optional<Utilisateur> trouverParId(int id) throws SQLException;

    /** Recherche par login ou par adresse mail. */
    Optional<Utilisateur> trouverParLogin(String login) throws SQLException;

    /** Vrai si la valeur est deja utilisee comme login ou comme adresse mail. */
    boolean existeLogin(String login) throws SQLException;

    /** Utilisateurs actifs, sauf celui indique (liste des contacts). */
    List<Utilisateur> listerActifsSauf(int utilisateurIdExclu) throws SQLException;
}
