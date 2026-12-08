package com.projet.mailly.exception;

/** Erreur metier du chat (correspondant invalide, non-participant). */
public class ConversationException extends Exception {

    private static final long serialVersionUID = 1L;

    public ConversationException(String message) {
        super(message);
    }

    public static void verifierCorrespondant(int utilisateurId, int correspondantId) throws ConversationException {
        if (correspondantId <= 0) {
            throw new ConversationException("Correspondant invalide.");
        }
        if (utilisateurId == correspondantId) {
            throw new ConversationException("Impossible d'ouvrir une conversation avec soi-même.");
        }
    }

    public static void verifierParticipation(boolean estParticipant) throws ConversationException {
        if (!estParticipant) {
            throw new ConversationException("Vous ne participez pas à cette conversation.");
        }
    }
}
