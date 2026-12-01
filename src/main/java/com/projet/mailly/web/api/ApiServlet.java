package com.projet.mailly.web.api;

import com.projet.mailly.model.Utilisateur;
import com.projet.mailly.util.Csrf;
import com.projet.mailly.util.EcrivainJson;
import com.projet.mailly.web.filtre.FiltreAuthentification;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Outils communs aux servlets qui repondent en JSON. */
public abstract class ApiServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger JOURNAL = Logger.getLogger(ApiServlet.class.getName());

    protected Utilisateur utilisateurConnecte(HttpServletRequest requete) {
        return (Utilisateur) requete.getSession().getAttribute(FiltreAuthentification.ATTRIBUT_UTILISATEUR);
    }

    protected boolean refuserSansJetonCsrf(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        if (Csrf.valide(requete)) {
            return false;
        }
        repondre(reponse, HttpServletResponse.SC_FORBIDDEN, EcrivainJson.erreur("Jeton de sécurité invalide, rechargez la page."));
        return true;
    }

    protected void repondre(HttpServletResponse reponse, int statut, Object json) throws IOException {
        reponse.setStatus(statut);
        reponse.setContentType("application/json;charset=UTF-8");
        reponse.setHeader("Cache-Control", "no-store");
        reponse.getWriter().write(json.toString());
    }

    protected void repondreOk(HttpServletResponse reponse, Object json) throws IOException {
        repondre(reponse, HttpServletResponse.SC_OK, json);
    }

    protected void repondreErreurClient(HttpServletResponse reponse, String message) throws IOException {
        repondre(reponse, HttpServletResponse.SC_BAD_REQUEST, EcrivainJson.erreur(message));
    }

    protected void repondreErreurServeur(HttpServletResponse reponse, String contexte, Exception erreur) throws IOException {
        JOURNAL.log(Level.SEVERE, contexte, erreur);
        repondre(reponse, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                EcrivainJson.erreur("Erreur interne du serveur, réessayez."));
    }

    protected static int entier(String valeur, int parDefaut) {
        if (valeur == null || valeur.isBlank()) {
            return parDefaut;
        }
        try {
            return Integer.parseInt(valeur.trim());
        } catch (NumberFormatException e) {
            return parDefaut;
        }
    }

    protected static long entierLong(String valeur, long parDefaut) {
        if (valeur == null || valeur.isBlank()) {
            return parDefaut;
        }
        try {
            return Long.parseLong(valeur.trim());
        } catch (NumberFormatException e) {
            return parDefaut;
        }
    }
}
