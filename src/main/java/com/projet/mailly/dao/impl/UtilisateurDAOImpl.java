package com.projet.mailly.dao.impl;

import com.projet.mailly.dao.ConnexionBD;
import com.projet.mailly.dao.IUtilisateurDAO;
import com.projet.mailly.model.CompteSip;
import com.projet.mailly.model.Utilisateur;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UtilisateurDAOImpl implements IUtilisateurDAO {

    private static final int DECALAGE_EXTENSION = 1000;

    @Override
    public void ajouterAvecCompteSip(Utilisateur utilisateur, CompteSip compteSip) throws SQLException {
        try (Connection connexion = ConnexionBD.obtenir()) {
            boolean ancienAutoCommit = connexion.getAutoCommit();
            connexion.setAutoCommit(false);
            try {
                String sqlUtilisateur = "INSERT INTO utilisateur "
                        + "(domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlUtilisateur, Statement.RETURN_GENERATED_KEYS)) {
                    requete.setInt(1, utilisateur.getDomaineId());
                    requete.setString(2, utilisateur.getLogin());
                    requete.setString(3, utilisateur.getEmail());
                    requete.setString(4, utilisateur.getMotDePasseHash());
                    requete.setString(5, utilisateur.getNom());
                    requete.setString(6, utilisateur.getPrenom());
                    requete.setString(7, utilisateur.getMaildir());
                    requete.setBoolean(8, utilisateur.isActif());
                    requete.executeUpdate();
                    try (ResultSet cles = requete.getGeneratedKeys()) {
                        cles.next();
                        utilisateur.setId(cles.getInt(1));
                    }
                }

                String extension = String.valueOf(DECALAGE_EXTENSION + utilisateur.getId());
                compteSip.setUtilisateurId(utilisateur.getId());
                compteSip.setExtension(extension);

                String sqlCompteSip = "INSERT INTO compte_sip (utilisateur_id, extension) VALUES (?, ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlCompteSip, Statement.RETURN_GENERATED_KEYS)) {
                    requete.setInt(1, utilisateur.getId());
                    requete.setString(2, extension);
                    requete.executeUpdate();
                    try (ResultSet cles = requete.getGeneratedKeys()) {
                        cles.next();
                        compteSip.setId(cles.getInt(1));
                    }
                }

                String sqlAor = "INSERT INTO ps_aors (id, max_contacts, remove_existing) VALUES (?, 1, 'yes')";
                try (PreparedStatement requete = connexion.prepareStatement(sqlAor)) {
                    requete.setString(1, extension);
                    requete.executeUpdate();
                }

                String sqlAuth = "INSERT INTO ps_auths (id, auth_type, username, password) VALUES (?, 'userpass', ?, ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlAuth)) {
                    requete.setString(1, extension);
                    requete.setString(2, extension);
                    requete.setString(3, compteSip.getMotDePasseSip());
                    requete.executeUpdate();
                }

                String sqlEndpoint = "INSERT INTO ps_endpoints (id, aors, auth, callerid) VALUES (?, ?, ?, ?)";
                try (PreparedStatement requete = connexion.prepareStatement(sqlEndpoint)) {
                    requete.setString(1, extension);
                    requete.setString(2, extension);
                    requete.setString(3, extension);
                    requete.setString(4, "\"" + utilisateur.getNomComplet().replace("\"", "") + "\" <" + extension + ">");
                    requete.executeUpdate();
                }

                connexion.commit();
            } catch (SQLException e) {
                connexion.rollback();
                throw e;
            } finally {
                connexion.setAutoCommit(ancienAutoCommit);
            }
        }
    }

    @Override
    public Optional<Utilisateur> trouverParId(int id) throws SQLException {
        String sql = "SELECT id, domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif, date_creation "
                + "FROM utilisateur WHERE id = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, id);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next() ? Optional.of(lire(resultat)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<Utilisateur> trouverParLogin(String login) throws SQLException {
        String sql = "SELECT id, domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif, date_creation "
                + "FROM utilisateur WHERE login = ? OR email = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setString(1, login);
            requete.setString(2, login);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next() ? Optional.of(lire(resultat)) : Optional.empty();
            }
        }
    }

    @Override
    public boolean existeLogin(String login) throws SQLException {
        String sql = "SELECT 1 FROM utilisateur WHERE login = ? OR email = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setString(1, login);
            requete.setString(2, login);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next();
            }
        }
    }

    @Override
    public Optional<Integer> trouverIdDomaine(String nomDomaine) throws SQLException {
        String sql = "SELECT id FROM domaine WHERE nom = ?";
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setString(1, nomDomaine);
            try (ResultSet resultat = requete.executeQuery()) {
                return resultat.next() ? Optional.of(resultat.getInt(1)) : Optional.empty();
            }
        }
    }

    @Override
    public List<Utilisateur> listerActifsSauf(int utilisateurIdExclu) throws SQLException {
        String sql = "SELECT id, domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif, date_creation "
                + "FROM utilisateur WHERE actif = 1 AND id <> ? ORDER BY prenom, nom LIMIT 500";
        List<Utilisateur> utilisateurs = new ArrayList<>();
        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, utilisateurIdExclu);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    Utilisateur utilisateur = lire(resultat);
                    utilisateur.setMotDePasseHash(null);
                    utilisateurs.add(utilisateur);
                }
            }
        }
        return utilisateurs;
    }

    private Utilisateur lire(ResultSet resultat) throws SQLException {
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setId(resultat.getInt("id"));
        utilisateur.setDomaineId(resultat.getInt("domaine_id"));
        utilisateur.setLogin(resultat.getString("login"));
        utilisateur.setEmail(resultat.getString("email"));
        utilisateur.setMotDePasseHash(resultat.getString("mot_de_passe_hash"));
        utilisateur.setNom(resultat.getString("nom"));
        utilisateur.setPrenom(resultat.getString("prenom"));
        utilisateur.setMaildir(resultat.getString("maildir"));
        utilisateur.setActif(resultat.getBoolean("actif"));
        Timestamp dateCreation = resultat.getTimestamp("date_creation");
        utilisateur.setDateCreation(dateCreation == null ? null : dateCreation.toLocalDateTime());
        return utilisateur;
    }
}