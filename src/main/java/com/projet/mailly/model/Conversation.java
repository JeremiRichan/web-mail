package com.projet.mailly.model;

import java.time.LocalDateTime;

/** Conversation du chat, avec les infos d'affichage du correspondant. */
public class Conversation {

    private int id;
    private String type;
    private String nom;
    private LocalDateTime dateCreation;

    // Renseignes pour l'affichage d'une conversation privee
    private int correspondantId;
    private String correspondantNom;
    private int nombreNonLus;

    public Conversation() {
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public LocalDateTime getDateCreation() { return dateCreation; }
    public void setDateCreation(LocalDateTime dateCreation) { this.dateCreation = dateCreation; }

    public int getCorrespondantId() { return correspondantId; }
    public void setCorrespondantId(int correspondantId) { this.correspondantId = correspondantId; }

    public String getCorrespondantNom() { return correspondantNom; }
    public void setCorrespondantNom(String correspondantNom) { this.correspondantNom = correspondantNom; }

    public int getNombreNonLus() { return nombreNonLus; }
    public void setNombreNonLus(int nombreNonLus) { this.nombreNonLus = nombreNonLus; }
}
