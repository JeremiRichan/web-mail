package com.projet.mailly.web.websocket;

import com.projet.mailly.web.filtre.FiltreAuthentification;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpointConfig;
import java.net.URI;
import java.util.List;

/** Transmet l'utilisateur de la session HTTP au WebSocket, apres controle de l'origine. */
public class ConfigurateurChat extends ServerEndpointConfig.Configurator {

    public static final String PROPRIETE_UTILISATEUR = "utilisateur";

    @Override
    public void modifyHandshake(ServerEndpointConfig configuration, HandshakeRequest requete, HandshakeResponse reponse) {
        if (!origineAutorisee(requete)) {
            return;
        }
        Object sessionHttp = requete.getHttpSession();
        if (sessionHttp instanceof HttpSession session) {
            Object utilisateur = session.getAttribute(FiltreAuthentification.ATTRIBUT_UTILISATEUR);
            if (utilisateur != null) {
                configuration.getUserProperties().put(PROPRIETE_UTILISATEUR, utilisateur);
            }
        }
    }

    // Empeche un site tiers d'ouvrir le WebSocket avec le cookie de l'utilisateur
    private static boolean origineAutorisee(HandshakeRequest requete) {
        List<String> origines = requete.getHeaders().get("Origin");
        List<String> hotes = requete.getHeaders().get("Host");
        if (origines == null || origines.isEmpty() || hotes == null || hotes.isEmpty()) {
            return false;
        }
        try {
            URI origine = URI.create(origines.get(0));
            String hoteOrigine = origine.getPort() == -1 ? origine.getHost() : origine.getHost() + ":" + origine.getPort();
            return hoteOrigine != null && hoteOrigine.equalsIgnoreCase(hotes.get(0));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
