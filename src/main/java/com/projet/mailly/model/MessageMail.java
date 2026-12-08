package com.projet.mailly.model;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Mail lu par IMAP (corps converti en texte brut). */
public class MessageMail {

    private long uid;
    private String expediteur;
    private String destinataires;
    private String copie;
    private String sujet;
    private Date date;
    private boolean lu;
    private boolean aDesPiecesJointes;
    private String corps;
    private final List<PieceJointe> piecesJointes = new ArrayList<>();

    public MessageMail() {
    }

    public long getUid() { return uid; }
    public void setUid(long uid) { this.uid = uid; }

    public String getExpediteur() { return expediteur; }
    public void setExpediteur(String expediteur) { this.expediteur = expediteur; }

    public String getDestinataires() { return destinataires; }
    public void setDestinataires(String destinataires) { this.destinataires = destinataires; }

    public String getCopie() { return copie; }
    public void setCopie(String copie) { this.copie = copie; }

    public String getSujet() { return sujet; }
    public void setSujet(String sujet) { this.sujet = sujet; }

    public Date getDate() { return date; }
    public void setDate(Date date) { this.date = date; }

    public boolean isLu() { return lu; }
    public void setLu(boolean lu) { this.lu = lu; }

    public boolean isADesPiecesJointes() { return aDesPiecesJointes; }
    public void setADesPiecesJointes(boolean aDesPiecesJointes) { this.aDesPiecesJointes = aDesPiecesJointes; }

    public String getCorps() { return corps; }
    public void setCorps(String corps) { this.corps = corps; }

    public List<PieceJointe> getPiecesJointes() { return piecesJointes; }
}
