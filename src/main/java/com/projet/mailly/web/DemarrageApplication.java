package com.projet.mailly.web;

import com.projet.mailly.util.Configuration;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/** Charge la configuration au demarrage : une erreur de parametre se voit tout de suite. */
@WebListener
public class DemarrageApplication implements ServletContextListener {

    /** Charge la configuration applicative au demarrage. */
    @Override
    public void contextInitialized(ServletContextEvent evenement) {
        Configuration.charger();
    }
}
