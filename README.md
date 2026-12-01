# mailly

Application web de communication unifiée : **webmail**, **chat en temps réel** et **appels audio/vidéo** (VoIP avec Asterisk), avec un seul compte par utilisateur.

Technologies : Jakarta EE 10 (Servlets, JSP, WebSocket) sur **Tomcat 10.1**, **MySQL**, **Postfix** + **Dovecot** (Maildir), **Asterisk** (PJSIP, WebRTC), compilation **Maven**.

### Versions utilisées

| Composant | Version | Origine |
|---|---|---|
| Java | OpenJDK 21 (LTS), code compilé en Java 21 | paquet Ubuntu |
| Maven | 3.9.16 | archive officielle Apache, empreinte SHA-512 et signature GPG vérifiées par le script |
| Plugins Maven | compiler 3.15.0, war 3.5.1 | Maven Central |
| Tomcat | 10.1.x (Servlet 6.0, WebSocket 2.1) | paquet Ubuntu, mises à jour de sécurité |
| Jakarta Mail / Angus Mail | API 2.1.5 / 2.0.5 | Maven Central |
| MariaDB | version fournie par la distribution Parrot / Ubuntu | paquet Ubuntu |
| Postfix / Dovecot | versions de la distribution | paquets Ubuntu |
| Asterisk | version de la distribution (20.6 LTS sur Ubuntu 24.04) | paquet Ubuntu |
| SIP.js | 0.21.2 | fourni dans `js/sip.min.js` |

Sans accès au site d'Apache, le script installe le Maven d'Ubuntu à la place (3.8.7, suffisant pour compiler). Passage à Asterisk 22 LTS prévu après la remise.

---

## 1. Installation (Ubuntu 24.04 ou 26.04)

Sur la machine qui servira de serveur, dans le dossier du projet :

```bash
chmod +x installer.sh
sudo ./installer.sh comm.test 192.168.1.50
```

- 1er argument : le domaine de messagerie (`comm.test` tant que le vrai domaine n'est pas choisi).
- 2e argument : l'adresse IP de la machine sur le réseau local (détectée automatiquement si absente).

Le script installe et configure tout : paquets, certificats TLS, base MySQL, Postfix, Dovecot, Asterisk, Tomcat, compilation Maven et déploiement. Il peut être relancé sans danger : les mots de passe déjà générés sont réutilisés.

Relancer une seule étape (exemple après une modification de Dovecot) :

```bash
sudo ETAPES="configurer_dovecot" ./installer.sh comm.test 192.168.1.50
```

Étapes disponibles : `installer_paquets`, `installer_maven`, `creer_certificats`, `configurer_mysql`, `configurer_postfix`, `configurer_dovecot`, `configurer_asterisk`, `configurer_tomcat`, `compiler_et_deployer`, `ouvrir_pare_feu`.

## 2. Avant la première utilisation : faire confiance au certificat

Le serveur utilise une autorité de certification locale. **Sur chaque poste qui utilisera l'application**, importer le fichier `/etc/mailly/tls/ac.crt` (le copier depuis le serveur) :

- **Firefox** : Paramètres → Vie privée et sécurité → Certificats → Afficher les certificats → Autorités → Importer → cocher « Confirmer cette AC pour identifier des sites web ».
- **Chrome / Chromium** : Paramètres → Confidentialité et sécurité → Sécurité → Gérer les certificats → Autorités → Importer.

Sans cette étape, le navigateur bloque la caméra, le micro et la connexion aux appels.

Ensuite : `https://ADRESSE_IP:8443/mailly/` → connexion ou création de compte. Chaque compte reçoit automatiquement une adresse mail (`login@domaine`) et un numéro d'appel.

## 3. Vérifier l'installation

```bash
pip install requests websockets playwright
python3 tests/test_bout_en_bout.py https://ADRESSE_IP:8443/mailly /etc/mailly/tls/ac.crt
python3 -m playwright install chromium
python3 tests/test_navigateur.py https://ADRESSE_IP:8443/mailly captures
```

| Test | Ce qu'il vérifie |
|---|---|
| `test_bout_en_bout.py` | comptes, sécurité, webmail, chat et journal des appels (par l'API) |
| `test_navigateur.py` | interfaces dans deux navigateurs et parcours d'appel vidéo |
| `test_sip_wss.py` | enregistrement SIP et appel à travers Asterisk |

Ces tests doivent être exécutés sur le serveur après l'installation ; aucun résultat d'exécution n'est présumé dans cette archive.

## 4. Organisation du projet

```
installer.sh                     installation complète sur Ubuntu
pom.xml                          compilation Maven (WAR)
sql/schema.sql                   base mailly (comptes, chat, appels, tables Asterisk)
deploiement/                     modèles de configuration (Postfix, Dovecot, Asterisk, Tomcat)
src/main/java/com/projet/mailly/
  model/                         entités (Utilisateur, MessageMail, MessageChat, Appel...)
  exception/                     contrôles des champs, une classe par entité
  dao/  dao/impl/                accès MySQL (interfaces I...DAO, requêtes dans chaque méthode)
  service/                       règles métier (comptes, mail, chat, appels)
  util/                          hachage SHA512-CRYPT, CSRF, JSON, configuration, TLS
  web/filtre/                    authentification et en-têtes de sécurité
  web/page/                      pages (connexion, inscription, messagerie, chat, appels)
  web/api/                       API JSON utilisées par les pages
  web/websocket/                 chat temps réel (/ws/chat)
src/main/webapp/                 JSP, CSS, JavaScript (SIP.js pour les appels)
tests/                           tests automatiques
licences/                        licences des bibliothèques tierces
```

## 5. Fonctionnement

| Module | Chemin des données |
|---|---|
| Comptes | inscription → MySQL (mot de passe haché `{SHA512-CRYPT}`) + compte SIP créé dans la même transaction |
| Webmail | navigateur → Tomcat → Jakarta Mail → **Postfix** (envoi, SMTP) / **Dovecot** (lecture, IMAP) → `/var/vmail` (Maildir). Le webmail ouvre la boîte par l'utilisateur maître Dovecot : le mot de passe de l'utilisateur n'est jamais conservé. |
| Chat | navigateur ⇄ WebSocket sécurisé `/ws/chat` (Tomcat) ; messages enregistrés dans MySQL |
| Appels | navigateur (WebRTC, SIP.js) ⇄ **Asterisk** en SIP sur WebSocket sécurisé (port 8089) ; média chiffré DTLS-SRTP (ports 10000-20000/UDP) ; comptes SIP lus dans MySQL (PJSIP Realtime par ODBC) |

Ports utilisés : 8443 (application HTTPS), 25 (SMTP), 143/993 (IMAP), 8089 (WebSocket SIP), 10000-20000/UDP (média), 3306 (MySQL, local uniquement).

## 6. Sécurité en place

- HTTPS partout ; connexion MariaDB limitée à l'interface locale ; IMAP en STARTTLS vérifié ; média des appels chiffré.
- Requêtes SQL préparées ; affichage échappé ; JavaScript sans `innerHTML` sur les données reçues ; politique CSP stricte.
- Jeton CSRF sur chaque action ; WebSocket refusé depuis un autre site (contrôle de l'origine).
- Session renouvelée à la connexion ; cookie `HttpOnly`, `Secure`, `SameSite=Lax`.
- Blocage de 5 minutes après 5 échecs de connexion.
- Comptes MySQL séparés et limités : application, Postfix (sans accès aux hachages), Dovecot, Asterisk (lecture seule).
- Asterisk : seul le transport WebSocket sécurisé est ouvert ; un utilisateur ne peut appeler qu'un autre utilisateur.

## 7. Dépannage

| Symptôme | Cause probable | Solution |
|---|---|---|
| « Connexion au serveur d'appels impossible » | autorité TLS non importée dans le navigateur | voir la section 2, puis ouvrir une fois `https://ADRESSE_IP:8089/ws` |
| Appel qui sonne mais sans image ni son | ports UDP 10000-20000 bloqués | `sudo ufw allow 10000:20000/udp` |
| Mails vers Gmail refusés | domaine `.test` ou port 25 sortant bloqué par le fournisseur d'accès | normal avec un domaine de test ; utiliser un vrai domaine |
| Erreur au démarrage de Dovecot | version 2.4 (Ubuntu 26.04) : modèle écrit d'après la documentation officielle, non testé | `sudo doveconf -n` affiche la ligne en cause |
| Page blanche ou erreur 500 | voir les journaux | `sudo tail -100 /var/log/tomcat10/catalina.out` |

## 8. Licences tierces

- SIP.js 0.21.2 — licence MIT (`licences/SIP.js-0.21.2-LICENSE.md`).
- Eclipse Angus Mail / Jakarta Mail — EPL 2.0 / GPL2 avec exception classpath (téléchargés par Maven).
- Pilote MariaDB Connector/J — LGPL 2.1 (paquet Ubuntu `libmariadb-java`).
