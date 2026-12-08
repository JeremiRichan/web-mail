package com.projet.mailly.web.page;

import com.projet.mailly.util.Csrf;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

/** POST /deconnexion : detruit la session (POST + CSRF : un lien piege ne peut pas deconnecter). */
@WebServlet("/deconnexion")
public class DeconnexionServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        if (!Csrf.valide(requete)) {
            reponse.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        HttpSession session = requete.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        reponse.sendRedirect(requete.getContextPath() + "/connexion");
    }
}
