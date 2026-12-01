package com.projet.mailly.dao;

import com.projet.mailly.model.CompteSip;
import java.sql.SQLException;
import java.util.Optional;

public interface ICompteSipDAO {

    Optional<CompteSip> trouverParUtilisateur(int utilisateurId) throws SQLException;

    Optional<Integer> trouverUtilisateurParExtension(String extension) throws SQLException;
}
