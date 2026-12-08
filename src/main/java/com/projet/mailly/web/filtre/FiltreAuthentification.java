package com.projet.mailly.web.filtre;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Set;

/**
 * Passe par toutes les requetes : en-tetes de securite, puis acces refuse
 * aux pages et API privees tant que l'utilisateur n'est pas connecte.
 */
@WebFilter("/*")
public class FiltreAuthentification extends HttpFilter {

    private static final long serialVersionUID = 1L;

    public static final String ATTRIBUT_UTILISATEUR = "utilisateur";
    private static final Set<String> PAGES_PUBLIQUES = Set.of("/connexion", "/inscription");

    @Override
    protected void doFilter(HttpServletRequest requete, HttpServletResponse reponse, FilterChain chaine)
            throws IOException, ServletException {

        requete.setCharacterEncoding("UTF-8");

        // En-tetes de securite envoyes sur toutes les reponses
        reponse.setHeader("X-Content-Type-Options", "nosniff");
        reponse.setHeader("X-Frame-Options", "DENY");
        reponse.setHeader("Referrer-Policy", "same-origin");
        reponse.setHeader("Permissions-Policy", "camera=(self), microphone=(self), geolocation=()");
        if (requete.isSecure()) {
            reponse.setHeader("Strict-Transport-Security", "max-age=31536000");
        }
        reponse.setHeader("Content-Security-Policy",
                "default-src 'self'; connect-src 'self' wss:; media-src 'self' blob:; img-src 'self' data:; "
                + "frame-ancestors 'none'; form-action 'self'; base-uri 'none'");

        String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
        boolean ressourceStatique = chemin.startsWith("/css/") || chemin.startsWith("/js/");
        // Fichiers de validation Let's Encrypt (http://serveur/.well-known/acme-challenge/...)
        boolean defiAcme = chemin.startsWith("/.well-known/acme-challenge/");
        if (PAGES_PUBLIQUES.contains(chemin) || ressourceStatique || defiAcme) {
            chaine.doFilter(requete, reponse);
            return;
        }

        HttpSession session = requete.getSession(false);
        boolean connecte = session != null && session.getAttribute(ATTRIBUT_UTILISATEUR) != null;
        if (!connecte) {
            if (chemin.startsWith("/api/")) {
                reponse.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                reponse.setContentType("application/json;charset=UTF-8");
                reponse.getWriter().write("{\"erreur\":\"Session expirée, reconnectez-vous.\"}");
            } else {
                reponse.sendRedirect(requete.getContextPath() + "/connexion");
            }
            return;
        }
        chaine.doFilter(requete, reponse);
    }
}
