package com.projet.mailly.dao;

import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface IUtilisateurDAO {

    void ajouterAvecCompteSip(Utilisateur utilisateur, CompteSip compteSip) throws SQLException;

    Optional<Utilisateur> trouverParId(int id) throws SQLException;

    Optional<Utilisateur> trouverParLogin(String login) throws SQLException;

    boolean existeLogin(String login) throws SQLException;

    Optional<Integer> trouverIdDomaine(String nomDomaine) throws SQLException;

    List<Utilisateur> listerActifsSauf(int utilisateurIdExclu) throws SQLException;
}
