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

    // Numero d'appel = 1000 + id de l'utilisateur (1001, 1002...)
    private static final int DECALAGE_EXTENSION = 1000;

    // Un utilisateur peut etre enregistre depuis 5 onglets ou appareils a la fois
    private static final int CONTACTS_SIP_MAX = 5;

    // Taille de la colonne ps_endpoints.callerid
    private static final int LONGUEUR_MAX_CALLERID = 200;

    private static final String COLONNES =
            "id, domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif, date_creation";

    @Override
    public void ajouterAvecCompteSip(Utilisateur utilisateur, CompteSip compteSip, String nomDomaine)
            throws SQLException {

        try (Connection connexion = ConnexionBD.obtenir()) {
            boolean ancienAutoCommit = connexion.getAutoCommit();
            connexion.setAutoCommit(false);
            try {
                utilisateur.setDomaineId(trouverOuCreerDomaine(connexion, nomDomaine));
                insererUtilisateur(connexion, utilisateur);

                String extension = String.valueOf(DECALAGE_EXTENSION + utilisateur.getId());
                compteSip.setUtilisateurId(utilisateur.getId());
                compteSip.setExtension(extension);

                insererCompteSip(connexion, compteSip);
                insererComptesAsterisk(connexion, compteSip, utilisateur.getNomComplet());

                connexion.commit();
            } catch (SQLException e) {
                connexion.rollback();
                throw e;
            } finally {
                connexion.setAutoCommit(ancienAutoCommit);
            }
        }
    }

    /** INSERT IGNORE puis relecture : sur si deux inscriptions creent le meme domaine. */
    private int trouverOuCreerDomaine(Connection connexion, String nomDomaine) throws SQLException {
        try (PreparedStatement insertion = connexion.prepareStatement("INSERT IGNORE INTO domaine (nom) VALUES (?)")) {
            insertion.setString(1, nomDomaine);
            insertion.executeUpdate();
        }

        try (PreparedStatement selection = connexion.prepareStatement("SELECT id FROM domaine WHERE nom = ?")) {
            selection.setString(1, nomDomaine);
            try (ResultSet resultat = selection.executeQuery()) {
                if (resultat.next()) {
                    return resultat.getInt(1);
                }
            }
        }
        throw new SQLException("Domaine introuvable apres creation : " + nomDomaine);
    }

    private void insererUtilisateur(Connection connexion, Utilisateur utilisateur) throws SQLException {
        String sql = "INSERT INTO utilisateur "
                + "(domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement requete = connexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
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
    }

    private void insererCompteSip(Connection connexion, CompteSip compteSip) throws SQLException {
        String sql = "INSERT INTO compte_sip (utilisateur_id, extension) VALUES (?, ?)";

        try (PreparedStatement requete = connexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            requete.setInt(1, compteSip.getUtilisateurId());
            requete.setString(2, compteSip.getExtension());
            requete.executeUpdate();

            try (ResultSet cles = requete.getGeneratedKeys()) {
                cles.next();
                compteSip.setId(cles.getInt(1));
            }
        }
    }

    /** Lignes PJSIP Realtime : Asterisk les lit directement dans MySQL (via ODBC). */
    private void insererComptesAsterisk(Connection connexion, CompteSip compteSip, String nomComplet)
            throws SQLException {
        String extension = compteSip.getExtension();

        try (PreparedStatement requete = connexion.prepareStatement(
                "INSERT INTO ps_aors (id, max_contacts, remove_existing) VALUES (?, ?, 'yes')")) {
            requete.setString(1, extension);
            requete.setInt(2, CONTACTS_SIP_MAX);
            requete.executeUpdate();
        }

        try (PreparedStatement requete = connexion.prepareStatement(
                "INSERT INTO ps_auths (id, auth_type, username, password) VALUES (?, 'userpass', ?, ?)")) {
            requete.setString(1, extension);
            requete.setString(2, extension);
            requete.setString(3, compteSip.getMotDePasseSip());
            requete.executeUpdate();
        }

        try (PreparedStatement requete = connexion.prepareStatement(
                "INSERT INTO ps_endpoints (id, aors, auth, callerid) VALUES (?, ?, ?, ?)")) {
            requete.setString(1, extension);
            requete.setString(2, extension);
            requete.setString(3, extension);
            requete.setString(4, callerId(nomComplet, extension));
            requete.executeUpdate();
        }
    }

    /** Format SIP : "Prenom Nom" <1001>, tronque pour tenir dans la colonne. */
    private static String callerId(String nomComplet, String extension) {
        String suffixe = "\" <" + extension + ">";
        String nom = nomComplet.replace("\"", "");
        int place = LONGUEUR_MAX_CALLERID - 1 - suffixe.length();
        if (nom.length() > place) {
            nom = nom.substring(0, place);
        }
        return "\"" + nom + suffixe;
    }

    @Override
    public Optional<Utilisateur> trouverParId(int id) throws SQLException {
        String sql = "SELECT " + COLONNES + " FROM utilisateur WHERE id = ?";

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
        String sql = "SELECT " + COLONNES + " FROM utilisateur WHERE login = ? OR email = ?";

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
    public List<Utilisateur> listerActifsSauf(int utilisateurIdExclu) throws SQLException {
        String sql = "SELECT " + COLONNES + " FROM utilisateur "
                + "WHERE actif = 1 AND id <> ? ORDER BY prenom, nom LIMIT 500";
        List<Utilisateur> utilisateurs = new ArrayList<>();

        try (Connection connexion = ConnexionBD.obtenir();
             PreparedStatement requete = connexion.prepareStatement(sql)) {
            requete.setInt(1, utilisateurIdExclu);
            try (ResultSet resultat = requete.executeQuery()) {
                while (resultat.next()) {
                    Utilisateur utilisateur = lire(resultat);
                    utilisateur.setMotDePasseHash(null);   // jamais expose aux autres utilisateurs
                    utilisateurs.add(utilisateur);
                }
            }
        }
        return utilisateurs;
    }

    /** Convertit la ligne courante du ResultSet en objet Utilisateur. */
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
