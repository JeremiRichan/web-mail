package com.projet.mailly.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/** Fabrique TLS qui fait confiance a l'autorite locale de mailly (Dovecot, Postfix). */
public final class ConfianceTls {

    private static volatile SSLSocketFactory fabrique;

    private ConfianceTls() {
    }

    public static SSLSocketFactory fabriqueSockets() {
        SSLSocketFactory existante = fabrique;
        if (existante != null) {
            return existante;
        }
        synchronized (ConfianceTls.class) {
            if (fabrique == null) {
                fabrique = creer(Configuration.texte("tls.autorite"));
            }
            return fabrique;
        }
    }

    private static SSLSocketFactory creer(String cheminAutorite) {
        try (InputStream entree = Files.newInputStream(Paths.get(cheminAutorite))) {
            Certificate autorite = CertificateFactory.getInstance("X.509").generateCertificate(entree);
            KeyStore magasin = KeyStore.getInstance(KeyStore.getDefaultType());
            magasin.load(null, null);
            magasin.setCertificateEntry("autorite-mailly", autorite);

            TrustManagerFactory gestionnaires = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            gestionnaires.init(magasin);
            SSLContext contexte = SSLContext.getInstance("TLS");
            contexte.init(null, gestionnaires.getTrustManagers(), null);
            return contexte.getSocketFactory();
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Autorite TLS illisible : " + cheminAutorite, e);
        }
    }
}
