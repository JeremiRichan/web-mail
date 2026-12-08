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

/** Page de creation de compte. Le domaine (apres '@') est choisi librement, puis filtre. */
@WebServlet("/inscription")
public class InscriptionServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger JOURNAL = Logger.getLogger(InscriptionServlet.class.getName());

    private final transient UtilisateurService utilisateurService = new UtilisateurService();

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        Csrf.jeton(requete.getSession());
        // Exemple de domaine affiche dans le formulaire : le nom du serveur
        requete.setAttribute("hoteServeur", Configuration.texte("serveur.hote"));
        requete.getRequestDispatcher("/WEB-INF/vues/inscription.jsp").forward(requete, reponse);
    }

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        String login = nettoyer(requete.getParameter("login"));
        String nom = nettoyer(requete.getParameter("nom"));
        String prenom = nettoyer(requete.getParameter("prenom"));

        if (!Csrf.valide(requete)) {
            // Session expiree pendant la saisie : on garde les champs et on redonne un jeton
            afficherErreur(requete, reponse, "Votre session a expiré, validez à nouveau le formulaire.", login, nom, prenom);
            return;
        }

        try {
            utilisateurService.inscrire(login, requete.getParameter("motDePasse"),
                    requete.getParameter("confirmation"), nom, prenom);
            reponse.sendRedirect(requete.getContextPath() + "/connexion?inscrit=1");

        } catch (UtilisateurException e) {
            afficherErreur(requete, reponse, e.getMessage(), login, nom, prenom);
        } catch (SQLException e) {
            JOURNAL.log(Level.SEVERE, "Base de donnees indisponible a l'inscription", e);
            afficherErreur(requete, reponse, "Service momentanément indisponible.", login, nom, prenom);
        }
    }

    private static String nettoyer(String valeur) {
        return valeur == null ? null : valeur.trim();
    }

    /** Reaffiche le formulaire avec le message d'erreur et les champs deja saisis. */
    private void afficherErreur(HttpServletRequest requete, HttpServletResponse reponse, String message,
                                String login, String nom, String prenom) throws ServletException, IOException {
        requete.setAttribute("erreur", message);
        requete.setAttribute("login", login);
        requete.setAttribute("nom", nom);
        requete.setAttribute("prenom", prenom);
        doGet(requete, reponse);
    }
}
