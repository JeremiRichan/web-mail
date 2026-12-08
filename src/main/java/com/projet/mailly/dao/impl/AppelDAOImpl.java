package com.projet.mailly.dao.impl;

import com.projet.mailly.dao.ConnexionBD;
import com.projet.mailly.dao.IAppelDAO;
import com.projet.mailly.model.Appel;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Journal des appels (table appel). Le media passe par Asterisk, pas par cette base. */
public class AppelDAOImpl implements IAppelDAO {

    @Override
    public long ajouter(Appel appel) throws SQLException {
        String sql = "INSERT INTO appel (appelant_id, appele_id, debut, statut) VALUES (?, ?, NOW(), ?)";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            requete.setInt(1, appel.getAppelantId());
            requete.setInt(2, appel.getAppeleId());
            requete.setString(3, appel.getStatut());
            requete.executeUpdate();
            try (ResultSet cles = requete.getGeneratedKeys()) {
                cles.next();
                appel.setId(cles.getLong(1));
                return appel.getId();
            }
        }
    }

    @Override
    public boolean terminer(long appelId, int participantId, String statut) throws SQLException {
        String sql = "UPDATE appel SET statut = ?, fin = NOW() "
                + "WHERE id = ? AND (appelant_id = ? OR appele_id = ?) AND fin IS NULL";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setString(1, statut);
            requete.setLong(2, appelId);
            requete.setInt(3, participantId);
            requete.setInt(4, participantId);
            return requete.executeUpdate() == 1;
        }
    }

    @Override
    public boolean refuser(int appeleId, int appelantId) throws SQLException {
        String sql = "UPDATE appel SET statut = 'REFUSE', fin = NOW() "
                + "WHERE appele_id = ? AND appelant_id = ? AND fin IS NULL "
                + "ORDER BY debut DESC LIMIT 1";

        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, appeleId);
            requete.setInt(2, appelantId);
            return requete.executeUpdate() == 1;
        }
    }

    @Override
    public int cloturerAppelsOuverts(int appelantId) throws SQLException {
        String sql = "UPDATE appel SET statut = 'TERMINE', fin = NOW() WHERE appelant_id = ? AND fin IS NULL";

        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, appelantId);
            return requete.executeUpdate();
        }
    }

    @Override
    public List<Appel> listerPourUtilisateur(int utilisateurId, int limite) throws SQLException {
        String sql = "SELECT a.id, a.appelant_id, a.appele_id, a.debut, a.fin, a.statut, "
                + "  CONCAT(ua.prenom, ' ', ua.nom) AS appelant_nom, CONCAT(ub.prenom, ' ', ub.nom) AS appele_nom "
                + "FROM appel a "
                + "JOIN utilisateur ua ON ua.id = a.appelant_id "
                + "JOIN utilisateur ub ON ub.id = a.appele_id "
                + "WHERE a.appelant_id = ? OR a.appele_id = ? "
                + "ORDER BY a.debut DESC LIMIT ?";
        List<Appel> appels = new ArrayList<>();
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, utilisateurId);
            requete.setInt(2, utilisateurId);
            requete.setInt(3, limite);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    Appel appel = new Appel();
                    appel.setId(resultat.getLong("id"));
                    appel.setAppelantId(resultat.getInt("appelant_id"));
                    appel.setAppelantNom(resultat.getString("appelant_nom"));
                    appel.setAppeleId(resultat.getInt("appele_id"));
                    appel.setAppeleNom(resultat.getString("appele_nom"));
                    appel.setDebut(resultat.getTimestamp("debut").toLocalDateTime());
                    Timestamp fin = resultat.getTimestamp("fin");
                    appel.setFin(fin == null ? null : fin.toLocalDateTime());
                    appel.setStatut(resultat.getString("statut"));
                    appels.add(appel);
                }
            }
        }
        return appels;
    }
}
