package com.projet.mailly.exception;

/** Controle du contenu d'un message de chat (non vide, 4000 caracteres maximum). */
public class MessageChatException extends Exception {

    private static final long serialVersionUID = 1L;

    public static final int LONGUEUR_MAX_CONTENU = 4000;

    public MessageChatException(String message) {
        super(message);
    }

    public static void verifierContenu(String contenu) throws MessageChatException {
        if (contenu == null || contenu.isBlank()) {
            throw new MessageChatException("Le message est vide.");
        }
        if (contenu.length() > LONGUEUR_MAX_CONTENU) {
            throw new MessageChatException("Le message dépasse 4000 caractères.");
        }
    }
}
