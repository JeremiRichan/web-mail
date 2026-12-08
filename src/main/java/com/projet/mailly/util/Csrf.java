package com.projet.mailly.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Protection CSRF : un jeton aleatoire par session, renvoye par chaque formulaire (champ "csrf")
 * ou chaque appel d'API (en-tete X-CSRF-Jeton), compare en temps constant.
 */
public final class Csrf {

    public static final String ATTRIBUT_SESSION = "csrfJeton";
    public static final String PARAMETRE_FORMULAIRE = "csrf";
    public static final String ENTETE_HTTP = "X-CSRF-Jeton";
    private static final SecureRandom ALEA = new SecureRandom();

    private Csrf() {
    }

    public static String jeton(HttpSession session) {
        String jeton = (String) session.getAttribute(ATTRIBUT_SESSION);
        if (jeton == null) {
            byte[] octets = new byte[32];
            ALEA.nextBytes(octets);
            jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
            session.setAttribute(ATTRIBUT_SESSION, jeton);
        }
        return jeton;
    }

    public static boolean valide(HttpServletRequest requete) {
        HttpSession session = requete.getSession(false);
        if (session == null) {
            return false;
        }
        String attendu = (String) session.getAttribute(ATTRIBUT_SESSION);
        String recu = requete.getHeader(ENTETE_HTTP);
        if (recu == null) {
            recu = requete.getParameter(PARAMETRE_FORMULAIRE);
        }
        return attendu != null && recu != null
                && MessageDigest.isEqual(attendu.getBytes(StandardCharsets.UTF_8), recu.getBytes(StandardCharsets.UTF_8));
    }
}
