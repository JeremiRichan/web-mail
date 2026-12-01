package com.projet.mailly.web.page;

import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.exception.UtilisateurException;
import com.projet.mailly.service.UtilisateurService;
import com.projet.mailly.util.Csrf;
import com.projet.mailly.util.LimiteurConnexion;
import com.projet.mailly.web.filtre.FiltreAuthentification;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/connexion")
public class ConnexionServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger JOURNAL = Logger.getLogger(ConnexionServlet.class.getName());
    private static final String REGEX_LOGIN_AVEC_AROBASE = "^[^\\s@]+@[^\\s@]+$";

    private final transient UtilisateurService utilisateurService = new UtilisateurService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        Csrf.jeton(requete.getSession());
        requete.getRequestDispatcher("/WEB-INF/vues/connexion.jsp").forward(requete, reponse);
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        if (!Csrf.valide(requete)) {
            reponse.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String login = requete.getParameter("login");
        if (login != null) {
            login = login.trim();
        }
        String motDePasse = requete.getParameter("motDePasse");
        String adresseIp = requete.getRemoteAddr();

        if (login == null || login.isEmpty() || !login.matches(REGEX_LOGIN_AVEC_AROBASE)) {
            afficherErreur(requete, reponse, "Le login doit contenir '@' (ex. nom@domaine).", login);
            return;
        }

        if (motDePasse == null || motDePasse.isEmpty()) {
            afficherErreur(requete, reponse, "Le mot de passe est obligatoire.", login);
            return;
        }

        if (LimiteurConnexion.estBloque(login, adresseIp)) {
            afficherErreur(requete, reponse, "Trop de tentatives. Réessayez dans quelques minutes.", login);
            return;
        }

        try {
            Optional<Utilisateur> utilisateur = utilisateurService.authentifier(login, motDePasse);
            if (utilisateur.isEmpty()) {
                LimiteurConnexion.enregistrerEchec(login, adresseIp);
                afficherErreur(requete, reponse, "Login ou mot de passe incorrect.", login);
                return;
            }
            LimiteurConnexion.enregistrerReussite(login, adresseIp);

            requete.changeSessionId();
            HttpSession session = requete.getSession();
            session.setAttribute(FiltreAuthentification.ATTRIBUT_UTILISATEUR, utilisateur.get());
            session.removeAttribute(Csrf.ATTRIBUT_SESSION);
            reponse.sendRedirect(requete.getContextPath() + "/mail");
        } catch (UtilisateurException e) {
            afficherErreur(requete, reponse, e.getMessage(), login);
        } catch (SQLException e) {
            JOURNAL.log(Level.SEVERE, "Base de donnees indisponible a la connexion", e);
            afficherErreur(requete, reponse, "Service momentanément indisponible.", login);
        }
    }

    private void afficherErreur(HttpServletRequest requete, HttpServletResponse reponse, String message, String login)
            throws ServletException, IOException {
        requete.setAttribute("erreur", message);
        requete.setAttribute("login", login);
        doGet(requete, reponse);
    }
}