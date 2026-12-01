package com.projet.mailly.web.page;

import com.projet.mailly.util.Csrf;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

/** Affiche les pages de l'application une fois connecte. */
@WebServlet({"/mail", "/chat", "/appel"})
public class PageServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    private static final Map<String, String> VUES = Map.of(
            "/mail", "/WEB-INF/vues/mail.jsp",
            "/chat", "/WEB-INF/vues/chat.jsp",
            "/appel", "/WEB-INF/vues/appel.jsp");

    @Override
    protected void doGet(HttpServletRequest requete, HttpServletResponse reponse) throws ServletException, IOException {
        Csrf.jeton(requete.getSession());
        String page = requete.getServletPath();
        requete.setAttribute("pageActive", page.substring(1));
        reponse.setHeader("Cache-Control", "no-store");
        requete.getRequestDispatcher(VUES.get(page)).forward(requete, reponse);
    }
}
