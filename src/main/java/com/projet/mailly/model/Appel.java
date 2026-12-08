package com.projet.mailly.model;

import java.time.LocalDateTime;

/** Ligne du journal des appels ; statut : EN_COURS, TERMINE, MANQUE ou REFUSE. */
public class Appel {

    private long id;
    private int appelantId;
    private String appelantNom;
    private int appeleId;
    private String appeleNom;
    private LocalDateTime debut;
    private LocalDateTime fin;
    private String statut;

    public Appel() {
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public int getAppelantId() { return appelantId; }
    public void setAppelantId(int appelantId) { this.appelantId = appelantId; }

    public String getAppelantNom() { return appelantNom; }
    public void setAppelantNom(String appelantNom) { this.appelantNom = appelantNom; }

    public int getAppeleId() { return appeleId; }
    public void setAppeleId(int appeleId) { this.appeleId = appeleId; }

    public String getAppeleNom() { return appeleNom; }
    public void setAppeleNom(String appeleNom) { this.appeleNom = appeleNom; }

    public LocalDateTime getDebut() { return debut; }
    public void setDebut(LocalDateTime debut) { this.debut = debut; }

    public LocalDateTime getFin() { return fin; }
    public void setFin(LocalDateTime fin) { this.fin = fin; }

    public String getStatut() { return statut; }
    public void setStatut(String statut) { this.statut = statut; }
}
