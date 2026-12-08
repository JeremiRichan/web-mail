package com.projet.mailly.dao;

import java.sql.Connection;
import java.sql.SQLException;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;

/** Connexions MySQL prises dans le pool JNDI de Tomcat (jdbc/mailly, voir ROOT.xml). */
public final class ConnexionBD {

    private static final String NOM_JNDI = "java:comp/env/jdbc/mailly";
    private static volatile DataSource sourceDeDonnees;

    private ConnexionBD() {
    }

    public static Connection obtenir() throws SQLException {
        return source().getConnection();
    }

    private static DataSource source() throws SQLException {
        DataSource source = sourceDeDonnees;
        if (source == null) {
            synchronized (ConnexionBD.class) {
                source = sourceDeDonnees;
                if (source == null) {
                    try {
                        source = (DataSource) new InitialContext().lookup(NOM_JNDI);
                        sourceDeDonnees = source;
                    } catch (NamingException e) {
                        throw new SQLException("Pool JNDI introuvable : " + NOM_JNDI, e);
                    }
                }
            }
        }
        return source;
    }
}
