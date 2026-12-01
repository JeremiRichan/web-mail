package com.projet.mailly.web.page;

import com.projet.mailly.exception.UtilisateurException;
import com.projet.mailly.service.UtilisateurService;
import com.projet.mailly.util.Configuration;
import com.projet.mailly.util.Csrf;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/inscription")
public class InscriptionServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger JOURNAL = Logger.getLogger(InscriptionServlet.class.getName());
    private static final String REGEX_LOGIN_AVEC_AROBASE = "^[^\\s@]+@[^\\s@]+$";

    private final transient UtilisateurService utilisateurService = new UtilisateurService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        Csrf.jeton(requete.getSession());
        requete.getRequestDispatcher("/WEB-INF/vues/inscription.jsp").forward(requete, reponse);
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        if (!Csrf.valide(requete)) {
            reponse.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        String login = nettoyerChamp(requete.getParameter("login"));
        String motDePasse = requete.getParameter("motDePasse");
        String confirmation = requete.getParameter("confirmation");
        String nom = nettoyerChamp(requete.getParameter("nom"));
        String prenom = nettoyerChamp(requete.getParameter("prenom"));

        if (login == null || login.isEmpty() || !login.matches(REGEX_LOGIN_AVEC_AROBASE)) {
            afficherErreur(requete, reponse, "Le login doit contenir '@' (ex. nom@domaine).", login, nom, prenom);
            return;
        }

        if (motDePasse == null || motDePasse.isEmpty()) {
            afficherErreur(requete, reponse, "Le mot de passe est obligatoire.", login, nom, prenom);
            return;
        }

        if (confirmation == null || confirmation.isEmpty()) {
            afficherErreur(requete, reponse, "La confirmation du mot de passe est obligatoire.", login, nom, prenom);
            return;
        }

        try {
            utilisateurService.inscrire(
                    login,
                    motDePasse,
                    confirmation,
                    nom,
                    prenom,
                    Configuration.domaineMail());
            reponse.sendRedirect(requete.getContextPath() + "/connexion?inscrit=1");
        } catch (UtilisateurException e) {
            afficherErreur(requete, reponse, e.getMessage(), login, nom, prenom);
        } catch (SQLException e) {
            JOURNAL.log(Level.SEVERE, "Base de donnees indisponible a l'inscription", e);
            afficherErreur(requete, reponse, "Service momentanément indisponible.", login, nom, prenom);
        }
    }

    private static String nettoyerChamp(String valeur) {
        return valeur == null ? null : valeur.trim();
    }

    private void afficherErreur(HttpServletRequest requete, HttpServletResponse reponse, String message,
                                String login, String nom, String prenom)
            throws ServletException, IOException {
        requete.setAttribute("erreur", message);
        requete.setAttribute("login", login);
        requete.setAttribute("nom", nom);
        requete.setAttribute("prenom", prenom);
        doGet(requete, reponse);
    }
}