package com.projet.mailly.dao.impl;

import com.projet.mailly.dao.ConnexionBD;
import com.projet.mailly.dao.ICompteSipDAO;
import com.projet.mailly.model.CompteSip;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** Lecture des comptes SIP (extension + mot de passe stocke dans ps_auths pour Asterisk). */
public class CompteSipDAOImpl implements ICompteSipDAO {

    @Override
    public Optional<CompteSip> trouverParUtilisateur(int utilisateurId) throws SQLException {
        String sql = "SELECT c.id, c.utilisateur_id, c.extension, a.password "
                + "FROM compte_sip c JOIN ps_auths a ON a.id = c.extension "
                + "WHERE c.utilisateur_id = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, utilisateurId);
            try (ResultSet resultat = requete.executeQuery()) {
                if (!resultat.next()) {
                    return Optional.empty();
                }
                CompteSip compte = new CompteSip();
                compte.setId(resultat.getInt("id"));
                compte.setUtilisateurId(resultat.getInt("utilisateur_id"));
                compte.setExtension(resultat.getString("extension"));
                compte.setMotDePasseSip(resultat.getString("password"));
                return Optional.of(compte);
            }
        }
    }

    @Override
    public Optional<Integer> trouverUtilisateurParExtension(String extension) throws SQLException {
        String sql = "SELECT utilisateur_id FROM compte_sip WHERE extension = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setString(1, extension);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next() ? Optional.of(resultat.getInt(1)) : Optional.empty();
            }
        }
    }
}
