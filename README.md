# mailly

Application web de communication unifiée : **webmail**, **chat en temps réel** et **appels audio/vidéo** (VoIP avec Asterisk), avec un seul compte par utilisateur. Le site est accessible de partout par un **nom de domaine** (ex. `https://mailly.duckdns.org/`), avec un certificat **Let's Encrypt** reconnu par tous les navigateurs.

Technologies : Jakarta EE 10 (Servlets, JSP, WebSocket) sur **Tomcat 10.1**, **MariaDB**, **Postfix** + **Dovecot** (Maildir), **Asterisk** (PJSIP, WebRTC), **DuckDNS** (DNS dynamique), **certbot** (Let's Encrypt), compilation **Maven**.

### Versions utilisées

| Composant | Version | Origine |
|---|---|---|
| Java | OpenJDK 21 (LTS), code compilé en Java 21 | paquet Ubuntu |
| Maven | 3.9.16 | archive officielle Apache, empreinte SHA-512 et signature GPG vérifiées par le script |
| Tomcat | 10.1.x (Servlet 6.0, WebSocket 2.1) | paquet Ubuntu |
| Jakarta Mail / Angus Mail | API 2.1.5 / 2.0.5 | Maven Central |
| MariaDB, Postfix, Dovecot, Asterisk, certbot | versions de la distribution | paquets Ubuntu |
| SIP.js | 0.21.2 | fourni dans `js/sip.min.js` |

---

## 1. Avant l'installation

1. **Un serveur joignable depuis Internet** (VPS) sous Ubuntu 24.04 / 26.04.
2. **Un nom DuckDNS** (gratuit) : se connecter sur <https://www.duckdns.org>, créer un sous-domaine (ex. `mailly`) et noter le **jeton** (token) affiché en haut de la page.
3. **Ports ouverts chez l'hébergeur** (groupe de sécurité / pare-feu du VPS) :

| Port | Rôle |
|---|---|
| 80/tcp | validation Let's Encrypt, redirection vers HTTPS |
| 443/tcp | site web (HTTPS) |
| 8089/tcp | WebSocket SIP d'Asterisk (appels) |
| 10000-20000/udp | voix et vidéo |
| 25/tcp | réception des mails |
| 993/tcp | IMAPS (client mail externe, facultatif) |

## 2. Installation

Sur le serveur, dans le dossier du projet :

```bash
chmod +x installer.sh
sudo MAILLY_HOTE=mailly.duckdns.org DUCKDNS_TOKEN=votre-jeton \
     LETSENCRYPT_EMAIL=vous@exemple.org ./installer.sh
```

| Variable | Rôle |
|---|---|
| `MAILLY_HOTE` | nom public du serveur (obligatoire) |
| `DUCKDNS_TOKEN` | jeton DuckDNS (obligatoire pour un nom `*.duckdns.org`) |
| `LETSENCRYPT_EMAIL` | avis d'expiration du certificat (facultatif) |
| `DDNS_FOURNISSEUR` | `duckdns` (défaut pour DuckDNS), `nsupdate` (domaine acheté avec serveur DNS RFC 2136) ou `aucun` (IP fixe, enregistrement A créé à la main) |
| `LETSENCRYPT_TEST=1` | serveur de test de Let's Encrypt, pour essayer sans consommer le quota |

Le script fait tout : paquets, DNS dynamique, certificats, base de données, Postfix, Dovecot, Asterisk, Tomcat, compilation et déploiement. Les valeurs sont gardées dans `/etc/mailly/installation.env` (lisible par root seulement) : le script peut être relancé sans les redonner.

Relancer une seule étape :

```bash
sudo ETAPES="obtenir_certificat_public" ./installer.sh
```

Étapes : `installer_paquets`, `installer_maven`, `configurer_ddns`, `creer_certificats`, `configurer_mysql`, `configurer_postfix`, `configurer_dovecot`, `configurer_asterisk`, `configurer_tomcat`, `compiler_et_deployer`, `ouvrir_pare_feu`, `obtenir_certificat_public`.

Ensuite : ouvrir `https://mailly.duckdns.org/` → créer un compte → se connecter.

## 3. Nom de domaine et DNS dynamique

- Le timer systemd `mailly-ddns.timer` met à jour DuckDNS au démarrage puis toutes les 5 minutes : si l'IP du serveur change, le nom suit. Vérifier : `systemctl status mailly-ddns.timer`, `journalctl -u mailly-ddns`.
- Passer plus tard à un **domaine acheté** (ex. `mailly.mg`) : créer l'enregistrement `A` vers le serveur, puis relancer `sudo MAILLY_HOTE=mailly.mg DDNS_FOURNISSEUR=aucun ./installer.sh` (ou `nsupdate` si votre DNS accepte les mises à jour dynamiques : variables `DDNS_ZONE`, `DDNS_SERVEUR`, `DDNS_CLE_TSIG` dans `/etc/mailly/ddns.env`).

## 4. Multi-domaine

Chaque utilisateur choisit son adresse à l'inscription : `identifiant@domaine`. Le domaine est créé automatiquement **s'il passe le filtre** :

| Domaine demandé | Résultat |
|---|---|
| le nom du serveur (`mailly.duckdns.org`) | accepté |
| grand fournisseur (gmail.com, outlook.com, yahoo.fr, orange.fr…) | refusé |
| sous-domaine d'un autre client DuckDNS / No-IP… | refusé |
| domaine dont le MX pointe vers **un autre** serveur | refusé (il appartient à quelqu'un d'autre) |
| domaine dont le MX pointe vers **ce** serveur | accepté (vous possédez le domaine et l'avez dirigé ici) |
| domaine sans MX (inexistant ou interne) | accepté |

Pourquoi : sans ce filtre, s'inscrire en `x@gmail.com` ajouterait `gmail.com` aux domaines locaux de Postfix, et tous les mails envoyés vers Gmail resteraient sur ce serveur.

Pour **recevoir des mails d'Internet** sur votre propre domaine, chez votre registrar : `MX 10 mailly.duckdns.org.` et `TXT "v=spf1 a:mailly.duckdns.org -all"`.

Limites à connaître : beaucoup d'hébergeurs bloquent le port 25 sortant (demander son ouverture) ; sans enregistrement PTR ni DKIM, Gmail et Outlook classent souvent les mails envoyés en spam. Le mail **entre utilisateurs du serveur** fonctionne dans tous les cas.

## 5. Vérifier l'installation

```bash
curl -I http://mailly.duckdns.org/          # 302 vers https://
curl -I https://mailly.duckdns.org/          # 302 vers /connexion, certificat valide
sudo certbot certificates                    # date d'expiration du certificat
sudo asterisk -rx "pjsip show contacts"      # navigateurs connectés pour les appels
sudo doveadm user '*'                        # comptes vus par Dovecot
```

## 6. Organisation du projet

```
installer.sh                     installation complète
pom.xml                          compilation Maven (WAR, déployé en ROOT.war)
sql/schema.sql                   base mailly (comptes, chat, appels, tables Asterisk)
deploiement/
  application/                   modèle de /etc/mailly/mailly.properties
  dns/                           mailly-ddns (DuckDNS / nsupdate) + timer systemd
  tls/                           hook certbot : installe le certificat dans Tomcat et Asterisk
  tomcat/                        contexte ROOT.xml, connecteurs 80 et 443
  postfix/ dovecot/ asterisk/    modèles de configuration
src/main/java/com/projet/mailly/
  model/                         entités (Utilisateur, MessageMail, MessageChat, Appel...)
  exception/                     contrôles des champs, une classe par entité
  dao/  dao/impl/                accès MySQL (interfaces I...DAO)
  service/                       règles métier (comptes, mail, chat, appels)
  util/                          adresses, filtre des domaines, SHA512-CRYPT, CSRF, JSON, TLS
  web/filtre/                    authentification et en-têtes de sécurité
  web/page/                      pages (connexion, inscription, messagerie, chat, appels)
  web/api/                       API JSON utilisées par les pages
  web/websocket/                 chat temps réel (/ws/chat)
src/main/webapp/                 JSP, CSS, JavaScript (SIP.js pour les appels)
licences/                        licences des bibliothèques tierces
```

## 7. Fonctionnement

| Module | Chemin des données |
|---|---|
| Comptes | inscription → filtre du domaine → MySQL (mot de passe `{SHA512-CRYPT}`), compte SIP et domaine créés dans la même transaction |
| Webmail | navigateur → Tomcat → Jakarta Mail → **Postfix** (SMTP) / **Dovecot** (IMAP, via `localhost`) → `/var/vmail/<colonne maildir>`. Postfix et Dovecot lisent le même chemin dans la base. Le webmail ouvre la boîte par l'utilisateur maître Dovecot : le mot de passe de l'utilisateur n'est jamais conservé. |
| Chat | navigateur ⇄ WebSocket sécurisé `/ws/chat` (Tomcat) ; messages enregistrés dans MySQL |
| Appels | navigateur (WebRTC, SIP.js) ⇄ **Asterisk** en SIP sur `wss://NOM:8089/ws` ; média chiffré DTLS-SRTP ; un compte peut être connecté sur 5 onglets/appareils, tous sonnent |
| Certificats | Let's Encrypt pour Tomcat (443) et Asterisk (8089), renouvelé par `certbot.timer` ; autorité locale pour Postfix/Dovecot (connexions internes) |

## 8. Sécurité en place

- HTTPS partout (HTTP redirigé), certificat public, HSTS ; MariaDB limitée à l'interface locale ; média des appels chiffré.
- Requêtes SQL préparées ; affichage échappé ; JavaScript sans `innerHTML` sur les données reçues ; politique CSP stricte.
- Jeton CSRF sur chaque action ; WebSocket refusé depuis un autre site (contrôle de l'origine).
- Session renouvelée à la connexion ; cookie `HttpOnly`, `Secure`, `SameSite=Lax`.
- Blocage de 5 minutes après 5 échecs de connexion.
- Filtre anti-détournement des domaines à l'inscription.
- Comptes MySQL séparés et limités : application, Postfix (sans accès aux hachages), Dovecot, Asterisk (lecture seule).
- Asterisk : seul le transport WebSocket sécurisé est ouvert ; un utilisateur ne peut appeler qu'un autre utilisateur.

## 9. Dépannage

| Symptôme | Cause probable | Solution |
|---|---|---|
| Le nom ne répond pas | DNS pas à jour | `sudo systemctl start mailly-ddns` puis `dig +short mailly.duckdns.org` |
| Certificat non reconnu | Let's Encrypt a échoué (port 80 fermé chez l'hébergeur, nom pas encore résolu) | ouvrir le port 80 puis `sudo ETAPES=obtenir_certificat_public ./installer.sh` |
| « Connexion au serveur d'appels impossible » | port 8089 fermé ou Asterisk arrêté | ouvrir 8089/tcp ; `sudo systemctl status asterisk` |
| Appel qui sonne mais sans image ni son | ports UDP 10000-20000 bloqués, ou VPS derrière NAT | ouvrir les ports ; relancer `ETAPES=configurer_asterisk` (le NAT est détecté) |
| Inscription refusée « domaine d'un autre fournisseur » | filtre multi-domaine | choisir le nom du serveur ou un domaine dont vous dirigez le MX ici |
| Mails vers Gmail refusés ou en spam | port 25 sortant bloqué, pas de PTR/DKIM | voir la section 4 |
| Erreur au démarrage de Dovecot 2.4 (Ubuntu 26.04) | modèle écrit d'après la documentation officielle, non testé | `sudo doveconf -n` affiche la ligne en cause |
| Page blanche ou erreur 500 | voir les journaux | `sudo tail -100 /var/log/tomcat10/catalina.out` |

## 10. Licences tierces

- SIP.js 0.21.2 — licence MIT (`licences/SIP.js-0.21.2-LICENSE.md`).
- Eclipse Angus Mail / Jakarta Mail — EPL 2.0 / GPL2 avec exception classpath (téléchargés par Maven).
- Pilote MariaDB Connector/J — LGPL 2.1 (paquet Ubuntu `libmariadb-java`).
