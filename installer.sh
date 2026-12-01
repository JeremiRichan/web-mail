#!/usr/bin/env bash
# Installation complete de mailly sur Ubuntu (24.04 ou 26.04) et Parrot OS
# Usage : sudo ./installer.sh [domaine] [adresse_ip]
#   domaine     : domaine de messagerie (defaut : comm.test)
#   adresse_ip  : adresse IP de la machine sur le reseau local (defaut : detectee)
# Le script peut etre relance : il reprend les secrets deja generes.

set -euo pipefail

DOSSIER_PROJET="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DOMAINE="${1:-${DOMAINE:-comm.test}}"
ADRESSE_IP="${2:-${ADRESSE_IP:-}}"

DOSSIER_CONFIG=/etc/mailly
DOSSIER_TLS=$DOSSIER_CONFIG/tls
FICHIER_SECRETS=$DOSSIER_CONFIG/secrets.env
UID_VMAIL=5000

VERSION_MAVEN=3.9.16
MIROIR_MAVEN="${MIROIR_MAVEN:-https://archive.apache.org/dist/maven}"
DOSSIER_MAVEN=/opt/apache-maven-$VERSION_MAVEN

etape() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
info() { printf '    %s\n' "$*"; }
echec() { printf '\033[1;31mERREUR : %s\033[0m\n' "$*" >&2; exit 1; }

# Redemarre un service avec systemd, ou avec "service" si systemd est absent
redemarrer() {
    local service_a_redemarrer="$1"
    if [ -d /run/systemd/system ]; then
        systemctl enable "$service_a_redemarrer" >/dev/null 2>&1 || true
        systemctl restart "$service_a_redemarrer"
    else
        service "$service_a_redemarrer" restart
    fi
}

remplacer_marqueurs() {
    local fichier_modele="$1" fichier_cible="$2"
    sed -e "s|@@DOMAINE@@|$DOMAINE|g" \
        -e "s|@@ADRESSE_IP@@|$ADRESSE_IP|g" \
        -e "s|@@MDP_WEB@@|$MDP_WEB|g" \
        -e "s|@@MDP_POSTFIX@@|$MDP_POSTFIX|g" \
        -e "s|@@MDP_DOVECOT@@|$MDP_DOVECOT|g" \
        -e "s|@@MDP_ASTERISK@@|$MDP_ASTERISK|g" \
        -e "s|@@MDP_MAITRE_IMAP@@|$MDP_MAITRE_IMAP|g" \
        -e "s|@@UID_VMAIL@@|$UID_VMAIL|g" \
        -e "s|@@CERTIFICAT@@|$DOSSIER_TLS/serveur.crt|g" \
        -e "s|@@CLE_PRIVEE@@|$DOSSIER_TLS/serveur.key|g" \
        -e "s|@@CA_MYSQL@@|$DOSSIER_TLS/mysql-ca.pem|g" \
        -e "s|@@VERSION_DOVECOT@@|${VERSION_DOVECOT:-}|g" \
        "$fichier_modele" > "$fichier_cible"
}

verifier_systeme() {
    etape "Verification du systeme"
    [ "$(id -u)" -eq 0 ] || echec "lancer le script avec sudo"
    # shellcheck source=/dev/null
    . /etc/os-release
    local fam="${ID_LIKE:-}"
    if [ "$ID" != "ubuntu" ] && [ "$ID" != "parrot" ] && [[ "$fam" != *debian* ]] && [[ "$fam" != *ubuntu* ]]; then
        echec "ce script est prevu pour Ubuntu ou Parrot OS (systeme detecte : $ID)"
    fi
    info "${PRETTY_NAME:-$ID ${VERSION_ID:-}}"

    if [ -z "$ADRESSE_IP" ]; then
        ADRESSE_IP="$(hostname -I | awk '{print $1}')"
    fi
    [ -n "$ADRESSE_IP" ] || echec "adresse IP introuvable : la passer en 2e argument"
    [[ "$DOMAINE" =~ ^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$ ]] \
        || echec "domaine invalide : $DOMAINE"
    info "Domaine : $DOMAINE"
    info "Adresse IP : $ADRESSE_IP"
}

installer_paquets() {
    etape "Installation des paquets systeme"
    export DEBIAN_FRONTEND=noninteractive
    echo "postfix postfix/main_mailer_type select Internet Site" | debconf-set-selections
    echo "postfix postfix/mailname string $DOMAINE" | debconf-set-selections
    apt-get update -q

    local paquets=(
        openjdk-21-jdk-headless
        tomcat10
        libmariadb-java
        mariadb-server
        postfix
        postfix-mysql
        dovecot-imapd
        dovecot-mysql
        unixodbc
        odbc-mariadb
        openssl
        python3
        curl
        gnupg
    )

    # Asterisk peut avoir ete installe depuis les sources sur les distributions
    # qui ne publient pas de paquet binaire. Ne pas exiger un candidat APT si
    # un binaire est deja present ; la verification fonctionnelle est faite
    # ensuite dans configurer_asterisk().
    local candidat_asterisk=""
    if ! command -v asterisk >/dev/null 2>&1; then
        candidat_asterisk="$(apt-cache policy asterisk 2>/dev/null | awk '/Candidate:|Candidat:/ {print $2; exit}')"
        if [ -z "$candidat_asterisk" ] || [ "$candidat_asterisk" = "(none)" ] || [ "$candidat_asterisk" = "(aucun)" ]; then
            echec "Asterisk est requis pour les appels WebRTC mais aucun binaire n'est installe et aucun paquet APT n'est disponible. Sur Parrot/Debian Trixie, le paquet peut etre absent des depots actifs. Installe Asterisk (avec PJSIP et WebSocket) depuis une source compatible, puis relance : sudo ETAPES=installer_paquets ./installer.sh. Diagnostic : apt-cache policy asterisk ; apt-cache search '^asterisk$'. Mailly ne desactive pas silencieusement les appels."
        fi
        paquets+=(asterisk)
        local candidat_modules
        candidat_modules="$(apt-cache policy asterisk-modules 2>/dev/null | awk '/Candidate:|Candidat:/ {print $2; exit}')"
        if [ -n "$candidat_modules" ] && [ "$candidat_modules" != "(none)" ] && [ "$candidat_modules" != "(aucun)" ]; then
            paquets+=(asterisk-modules)
        fi
    else
        info "Asterisk deja present : $(command -v asterisk)"
    fi

    apt-get install -y -q "${paquets[@]}"
    command -v asterisk >/dev/null 2>&1 || echec "la commande Asterisk est absente apres installation"
}

# Maven officiel d'Apache (le paquet Ubuntu 24.04 est en 3.8.7).
# L'archive est verifiee par son empreinte SHA-512 et sa signature GPG (cles KEYS du projet Maven).
installer_maven() {
    etape "Apache Maven $VERSION_MAVEN"
    if [ -x "$DOSSIER_MAVEN/bin/mvn" ]; then
        info "Deja installe dans $DOSSIER_MAVEN"
    else
        local dossier_temporaire nom_archive url_archive
        dossier_temporaire="$(mktemp -d)"
        nom_archive="apache-maven-$VERSION_MAVEN-bin.tar.gz"
        url_archive="$MIROIR_MAVEN/maven-3/$VERSION_MAVEN/binaries/$nom_archive"

        if ! curl -fsSL --retry 3 -o "$dossier_temporaire/$nom_archive" "$url_archive" \
            || ! curl -fsSL --retry 3 -o "$dossier_temporaire/$nom_archive.sha512" "$url_archive.sha512" \
            || ! curl -fsSL --retry 3 -o "$dossier_temporaire/$nom_archive.asc" "$url_archive.asc" \
            || ! curl -fsSL --retry 3 -o "$dossier_temporaire/KEYS" "$MIROIR_MAVEN/KEYS"; then
            rm -rf "$dossier_temporaire"
            info "ATTENTION : telechargement impossible depuis $MIROIR_MAVEN"
            info "            le paquet Maven du depot est installe a la place"
            apt-get install -y -q maven
            return
        fi

        local empreinte_attendue empreinte_calculee
        empreinte_attendue="$(awk '{print $1; exit}' "$dossier_temporaire/$nom_archive.sha512")"
        empreinte_calculee="$(sha512sum "$dossier_temporaire/$nom_archive" | awk '{print $1}')"
        [ "$empreinte_attendue" = "$empreinte_calculee" ] \
            || { rm -rf "$dossier_temporaire"; echec "empreinte SHA-512 de Maven incorrecte"; }

        mkdir -m 700 "$dossier_temporaire/gpg"
        gpg --batch --quiet --homedir "$dossier_temporaire/gpg" --import "$dossier_temporaire/KEYS" 2>/dev/null
        gpg --batch --quiet --homedir "$dossier_temporaire/gpg" \
            --verify "$dossier_temporaire/$nom_archive.asc" "$dossier_temporaire/$nom_archive" 2>/dev/null \
            || { rm -rf "$dossier_temporaire"; echec "signature GPG de Maven invalide"; }
        info "Empreinte SHA-512 et signature GPG verifiees"

        tar -xzf "$dossier_temporaire/$nom_archive" -C /opt
        rm -rf "$dossier_temporaire"
    fi
    ln -sfn "$DOSSIER_MAVEN" /opt/maven
    ln -sf /opt/maven/bin/mvn /usr/local/bin/mvn
    info "$(/opt/maven/bin/mvn -v 2>/dev/null | head -1)"
}

commande_maven() {
    if [ -x /opt/maven/bin/mvn ]; then
        echo /opt/maven/bin/mvn
    else
        command -v mvn || echec "Maven introuvable : lancer ETAPES=\"installer_maven\""
    fi
}

generer_secrets() {
    etape "Secrets (mots de passe des services)"
    mkdir -p "$DOSSIER_CONFIG"
    chmod 755 "$DOSSIER_CONFIG"
    if [ -f "$FICHIER_SECRETS" ]; then
        info "Secrets existants reutilises"
    else
        {
            echo "MDP_WEB=$(openssl rand -hex 24)"
            echo "MDP_POSTFIX=$(openssl rand -hex 24)"
            echo "MDP_DOVECOT=$(openssl rand -hex 24)"
            echo "MDP_ASTERISK=$(openssl rand -hex 24)"
            echo "MDP_MAITRE_IMAP=$(openssl rand -hex 24)"
        } > "$FICHIER_SECRETS"
        info "Secrets generes dans $FICHIER_SECRETS"
    fi
    chmod 600 "$FICHIER_SECRETS"
    # shellcheck disable=SC1090
    . "$FICHIER_SECRETS"
}

creer_certificats() {
    etape "Certificats TLS (autorite de certification locale)"
    getent group maillytls >/dev/null || groupadd --system maillytls
    mkdir -p "$DOSSIER_TLS"

    if [ ! -f "$DOSSIER_TLS/ac.crt" ]; then
        openssl req -x509 -newkey rsa:3072 -sha256 -days 825 -nodes \
            -keyout "$DOSSIER_TLS/ac.key" -out "$DOSSIER_TLS/ac.crt" \
            -subj "/CN=Autorite locale mailly" \
            -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
            -addext "keyUsage=critical,keyCertSign,cRLSign" \
            -addext "subjectKeyIdentifier=hash" >/dev/null 2>&1
        info "Autorite locale creee"
        rm -f "$DOSSIER_TLS/serveur.crt"
    fi

    local sujet_actuel=""
    if [ -f "$DOSSIER_TLS/serveur.crt" ]; then
        sujet_actuel="$(openssl x509 -in "$DOSSIER_TLS/serveur.crt" -noout -ext subjectAltName 2>/dev/null || true)"
    fi
    if [[ "$sujet_actuel" != *"$ADRESSE_IP"* || "$sujet_actuel" != *"$DOMAINE"* ]]; then
        cat > "$DOSSIER_TLS/serveur.ext" <<EOF
basicConstraints = critical, CA:FALSE
subjectAltName = DNS:$DOMAINE, DNS:mail.$DOMAINE, DNS:localhost, IP:$ADRESSE_IP, IP:127.0.0.1
extendedKeyUsage = serverAuth
keyUsage = critical, digitalSignature, keyEncipherment
subjectKeyIdentifier = hash
authorityKeyIdentifier = keyid, issuer
EOF
        openssl req -newkey rsa:2048 -nodes -keyout "$DOSSIER_TLS/serveur.key" \
            -out "$DOSSIER_TLS/serveur.csr" -subj "/CN=$DOMAINE" >/dev/null 2>&1
        openssl x509 -req -in "$DOSSIER_TLS/serveur.csr" -CA "$DOSSIER_TLS/ac.crt" -CAkey "$DOSSIER_TLS/ac.key" \
            -CAcreateserial -days 825 -sha256 -extfile "$DOSSIER_TLS/serveur.ext" \
            -out "$DOSSIER_TLS/serveur.crt" >/dev/null 2>&1
        info "Certificat serveur cree pour $DOMAINE et $ADRESSE_IP"
    fi

    chown -R root:maillytls "$DOSSIER_TLS"
    setfacl -m u:asterisk:rx "$DOSSIER_TLS" 2>/dev/null || true
    setfacl -m u:asterisk:r "$DOSSIER_TLS/serveur.key" 2>/dev/null || true
    chmod 750 "$DOSSIER_TLS"
    chmod 640 "$DOSSIER_TLS"/*.key
    chown asterisk:maillytls "$DOSSIER_TLS/serveur.key" 2>/dev/null || true
    chmod 644 "$DOSSIER_TLS"/*.crt
    chmod 600 "$DOSSIER_TLS/ac.key"

    # La page Mailly et le WSS Asterisk utilisent la meme AC locale.
    # Sur le serveur lui-meme, l'ajouter aussi au magasin systeme (Chromium
    # utilise generalement ce magasin sous Linux). Les autres postes doivent
    # toujours importer ac.crt dans leur magasin de confiance.
    if [ -d /usr/local/share/ca-certificates ] && command -v update-ca-certificates >/dev/null 2>&1; then
        install -m 644 "$DOSSIER_TLS/ac.crt" /usr/local/share/ca-certificates/mailly-local-ca.crt
        update-ca-certificates >/dev/null
        info "Autorite Mailly ajoutee au magasin de certificats systeme"
    fi
}

executer_sql_admin() {
    if mysql -u root -e "SELECT 1;" >/dev/null 2>&1; then
        mysql -u root "$@"
    elif [ -n "${MDP_MYSQL_ROOT:-}" ] && MYSQL_PWD="$MDP_MYSQL_ROOT" mysql -u root -e "SELECT 1;" >/dev/null 2>&1; then
        MYSQL_PWD="$MDP_MYSQL_ROOT" mysql -u root "$@"
    elif [ -f /root/.my.cnf ] && mysql --defaults-extra-file=/root/.my.cnf -e "SELECT 1;" >/dev/null 2>&1; then
        mysql --defaults-extra-file=/root/.my.cnf "$@"
    else
        return 1
    fi
}

configurer_mysql() {
    etape "Base de donnees MySQL"
    redemarrer mysql
    for _ in $(seq 1 30); do
        mysqladmin ping >/dev/null 2>&1 && break
        sleep 1
    done
    mysqladmin ping >/dev/null 2>&1 || echec "MySQL ne repond pas"

    if ! executer_sql_admin -e "SELECT 1;" >/dev/null 2>&1; then
        info "Tentative de reinitialisation de l'authentification socket locale pour root@localhost"
        systemctl stop mysql >/dev/null 2>&1 || service mysql stop >/dev/null 2>&1 || true
        mkdir -p /run/mysqld
        chown mysql:mysql /run/mysqld
        mysqld --user=mysql --skip-grant-tables --skip-networking >/dev/null 2>&1 &
        local pid_tmp=$!
        for _ in $(seq 1 20); do
            mysqladmin ping >/dev/null 2>&1 && break
            sleep 1
        done
        mysql -u root <<'EOF'
FLUSH PRIVILEGES;
ALTER USER 'root'@'localhost' IDENTIFIED VIA unix_socket;
FLUSH PRIVILEGES;
EOF
        kill "$pid_tmp" >/dev/null 2>&1 || true
        wait "$pid_tmp" 2>/dev/null || true
        redemarrer mysql
        for _ in $(seq 1 30); do
            mysqladmin ping >/dev/null 2>&1 && break
            sleep 1
        done
    fi

    executer_sql_admin < "$DOSSIER_PROJET/sql/schema.sql"
    # Migration idempotente des options PJSIP nécessaires aux appels WebRTC.
    executer_sql_admin mailly <<'EOF'
ALTER TABLE ps_endpoints
    ADD COLUMN IF NOT EXISTS media_encryption VARCHAR(20) NOT NULL DEFAULT 'dtls',
    ADD COLUMN IF NOT EXISTS dtls_verify VARCHAR(20) NOT NULL DEFAULT 'fingerprint',
    ADD COLUMN IF NOT EXISTS dtls_setup VARCHAR(20) NOT NULL DEFAULT 'actpass',
    ADD COLUMN IF NOT EXISTS dtls_auto_generate_cert VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS ice_support VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS use_avpf VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS rtcp_mux VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS rtp_symmetric VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS force_rport VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS rewrite_contact VARCHAR(3) NOT NULL DEFAULT 'yes',
    ADD COLUMN IF NOT EXISTS media_use_received_transport VARCHAR(3) NOT NULL DEFAULT 'yes';
EOF
    executer_sql_admin mailly -e "INSERT IGNORE INTO domaine (nom) VALUES ('$DOMAINE');"

    # Reprise des donnees d'une ancienne installation comm-app, sans supprimer l'ancienne base.
    if [ "$(executer_sql_admin -Nse "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='comm_app'")" = "1" ]; then
        info "Migration des donnees existantes de comm_app vers mailly"
        executer_sql_admin mailly -e "INSERT IGNORE INTO domaine SELECT * FROM comm_app.domaine;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO utilisateur SELECT * FROM comm_app.utilisateur;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO conversation SELECT * FROM comm_app.conversation;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO participant SELECT * FROM comm_app.participant;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO message_chat SELECT * FROM comm_app.message_chat;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO compte_sip SELECT * FROM comm_app.compte_sip;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO appel SELECT * FROM comm_app.appel;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO ps_aors SELECT * FROM comm_app.ps_aors;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO ps_auths SELECT * FROM comm_app.ps_auths;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO ps_endpoints (id, transport, aors, auth, context, disallow, allow, webrtc, direct_media, callerid) SELECT id, transport, aors, auth, context, disallow, allow, webrtc, direct_media, callerid FROM comm_app.ps_endpoints;"
        info "Ancienne base conservee : comm_app (aucune suppression)"
    fi

    executer_sql_admin <<EOF
CREATE USER IF NOT EXISTS 'mailly_web'@'localhost' IDENTIFIED BY '$MDP_WEB';
CREATE USER IF NOT EXISTS 'mailly_web'@'127.0.0.1' IDENTIFIED BY '$MDP_WEB';
ALTER USER 'mailly_web'@'localhost' IDENTIFIED BY '$MDP_WEB';
ALTER USER 'mailly_web'@'127.0.0.1' IDENTIFIED BY '$MDP_WEB';
GRANT SELECT, INSERT, UPDATE, DELETE ON mailly.* TO 'mailly_web'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON mailly.* TO 'mailly_web'@'127.0.0.1';

CREATE USER IF NOT EXISTS 'mailly_postfix'@'127.0.0.1' IDENTIFIED BY '$MDP_POSTFIX';
ALTER USER 'mailly_postfix'@'127.0.0.1' IDENTIFIED BY '$MDP_POSTFIX';
GRANT SELECT ON mailly.domaine TO 'mailly_postfix'@'127.0.0.1';
GRANT SELECT (email, maildir, actif) ON mailly.utilisateur TO 'mailly_postfix'@'127.0.0.1';

CREATE USER IF NOT EXISTS 'mailly_dovecot'@'127.0.0.1' IDENTIFIED BY '$MDP_DOVECOT';
ALTER USER 'mailly_dovecot'@'127.0.0.1' IDENTIFIED BY '$MDP_DOVECOT';
GRANT SELECT (email, mot_de_passe_hash, actif) ON mailly.utilisateur TO 'mailly_dovecot'@'127.0.0.1';

CREATE USER IF NOT EXISTS 'mailly_asterisk'@'127.0.0.1' IDENTIFIED BY '$MDP_ASTERISK';
ALTER USER 'mailly_asterisk'@'127.0.0.1' IDENTIFIED BY '$MDP_ASTERISK';
GRANT SELECT ON mailly.ps_endpoints TO 'mailly_asterisk'@'127.0.0.1';
GRANT SELECT ON mailly.ps_auths TO 'mailly_asterisk'@'127.0.0.1';
GRANT SELECT ON mailly.ps_aors TO 'mailly_asterisk'@'127.0.0.1';

FLUSH PRIVILEGES;
EOF

    # Autorite de MySQL, pour que l'application verifie la connexion TLS
    if [ -f /var/lib/mysql/ca.pem ]; then
        cp /var/lib/mysql/ca.pem "$DOSSIER_TLS/mysql-ca.pem"
    elif [ -f /etc/mysql/ssl/ca.pem ]; then
        cp /etc/mysql/ssl/ca.pem "$DOSSIER_TLS/mysql-ca.pem"
    else
        local ca_trouve
        ca_trouve="$(find /var/lib/mysql /etc/mysql -name '*ca*.pem' 2>/dev/null | head -n 1 || true)"
        [ -n "$ca_trouve" ] && cp "$ca_trouve" "$DOSSIER_TLS/mysql-ca.pem"
    fi
    if [ -f "$DOSSIER_TLS/mysql-ca.pem" ]; then
        chown root:maillytls "$DOSSIER_TLS/mysql-ca.pem"
        chmod 644 "$DOSSIER_TLS/mysql-ca.pem"
    fi
    info "Base mailly et comptes MySQL prets"
}

configurer_postfix() {
    etape "Postfix (envoi et reception des mails)"
    getent group vmail >/dev/null || groupadd -g "$UID_VMAIL" vmail
    id vmail >/dev/null 2>&1 || useradd -u "$UID_VMAIL" -g vmail -d /var/vmail -s /usr/sbin/nologin -M vmail
    mkdir -p /var/vmail
    chown vmail:vmail /var/vmail
    chmod 770 /var/vmail

    for fichier in mysql-domaines.cf mysql-boites.cf; do
        remplacer_marqueurs "$DOSSIER_PROJET/deploiement/postfix/$fichier" "/etc/postfix/$fichier"
        chown root:postfix "/etc/postfix/$fichier"
        chmod 640 "/etc/postfix/$fichier"
    done

    postconf -e "myhostname = mail.$DOMAINE"
    postconf -e "mydomain = $DOMAINE"
    postconf -e "myorigin = \$mydomain"
    postconf -e "mydestination = localhost"
    postconf -e "mynetworks = 127.0.0.0/8 [::1]/128"
    postconf -e "inet_interfaces = all"
    postconf -e "virtual_mailbox_domains = mysql:/etc/postfix/mysql-domaines.cf"
    postconf -e "virtual_mailbox_maps = mysql:/etc/postfix/mysql-boites.cf"
    postconf -e "virtual_mailbox_base = /var/vmail"
    postconf -e "virtual_minimum_uid = $UID_VMAIL"
    postconf -e "virtual_uid_maps = static:$UID_VMAIL"
    postconf -e "virtual_gid_maps = static:$UID_VMAIL"
    postconf -e "virtual_mailbox_limit = 0"
    postconf -e "message_size_limit = 26214400"
    postconf -e "smtpd_tls_cert_file = $DOSSIER_TLS/serveur.crt"
    postconf -e "smtpd_tls_key_file = $DOSSIER_TLS/serveur.key"
    postconf -e "smtpd_tls_security_level = may"
    postconf -e "smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination"
    postconf -e "smtpd_recipient_restrictions = permit_mynetworks, reject_unauth_destination"

    postfix check
    redemarrer postfix
    info "Postfix livre les mails de @$DOMAINE dans /var/vmail (format Maildir)"
}

configurer_dovecot() {
    etape "Dovecot (lecture des mails en IMAP)"
    local version_brute
    version_brute="$(dovecot --version | awk '{print $1}')"
    VERSION_DOVECOT="${version_brute%%-*}"
    local version_majeure
    version_majeure="$(echo "$VERSION_DOVECOT" | cut -d. -f1,2)"
    info "Dovecot $VERSION_DOVECOT (paquet : $version_brute)"

    [ -f /etc/dovecot/dovecot.conf.origine ] || cp /etc/dovecot/dovecot.conf /etc/dovecot/dovecot.conf.origine

    case "$version_majeure" in
        2.3)
            remplacer_marqueurs "$DOSSIER_PROJET/deploiement/dovecot/dovecot-2.3.conf" /etc/dovecot/dovecot.conf
            remplacer_marqueurs "$DOSSIER_PROJET/deploiement/dovecot/dovecot-sql-2.3.conf.ext" /etc/dovecot/dovecot-sql.conf.ext
            chown root:dovecot /etc/dovecot/dovecot-sql.conf.ext
            chmod 640 /etc/dovecot/dovecot-sql.conf.ext
            ;;
        2.4)
            remplacer_marqueurs "$DOSSIER_PROJET/deploiement/dovecot/dovecot-2.4.conf" /etc/dovecot/dovecot.conf
            chown root:dovecot /etc/dovecot/dovecot.conf
            chmod 640 /etc/dovecot/dovecot.conf
            ;;
        *)
            echec "version de Dovecot non prise en charge : $VERSION_DOVECOT"
            ;;
    esac

    local hash_maitre
    hash_maitre="$(doveadm pw -s SHA512-CRYPT -p "$MDP_MAITRE_IMAP")"
    echo "webmail:$hash_maitre" > /etc/dovecot/maitres.passwd
    chown root:dovecot /etc/dovecot/maitres.passwd
    chmod 640 /etc/dovecot/maitres.passwd

    doveconf -n >/dev/null || echec "configuration Dovecot invalide (voir doveconf -n)"
    redemarrer dovecot
    info "Dovecot ecoute en IMAP (143, STARTTLS) et IMAPS (993)"
}

configurer_asterisk() {
    etape "Asterisk (appels audio et video WebRTC)"
    local pilote_odbc
    pilote_odbc="$(odbcinst -q -d | tr -d '[]' | grep -i mariadb | head -1 || true)"
    [ -n "$pilote_odbc" ] || echec "pilote ODBC MariaDB introuvable (paquet odbc-mariadb)"

    cat > /etc/odbc.ini <<EOF
[mailly]
Description = Base mailly pour Asterisk
Driver      = $pilote_odbc
Server      = 127.0.0.1
Port        = 3306
Database    = mailly
User        = mailly_asterisk
Password    = $MDP_ASTERISK
SSLCA       = $DOSSIER_TLS/mysql-ca.pem
FORCETLS    = 1
EOF
    chown root:asterisk /etc/odbc.ini
    chmod 640 /etc/odbc.ini

    # Le moteur Realtime ODBC doit etre charge avant PJSIP (Ubuntu le desactive par defaut)
    sed -i '/^noload => res_config_odbc.so/d' /etc/asterisk/modules.conf
    if ! grep -q "^preload => res_config_odbc.so" /etc/asterisk/modules.conf; then
        sed -i '/^\[modules\]/a preload => res_odbc.so\npreload => res_config_odbc.so' /etc/asterisk/modules.conf
    fi
    # chan_sip (obsolete, retire depuis Asterisk 21) capterait le WebSocket SIP a la place de PJSIP
    if ! grep -q "^noload => chan_sip.so" /etc/asterisk/modules.conf; then
        sed -i '/^\[modules\]/a noload => chan_sip.so' /etc/asterisk/modules.conf
    fi

    usermod -a -G maillytls asterisk
    for fichier in "$DOSSIER_PROJET"/deploiement/asterisk/*.conf; do
        remplacer_marqueurs "$fichier" "/etc/asterisk/$(basename "$fichier")"
        chown asterisk:asterisk "/etc/asterisk/$(basename "$fichier")"
        chmod 640 "/etc/asterisk/$(basename "$fichier")"
    done

    # Arrete proprement un ancien processus afin d'eviter le faux etat "active (exited)"
    # avec un PID obsolet et sans socket CLI.
    if command -v asterisk >/dev/null 2>&1; then
        asterisk -rx "core stop now" >/dev/null 2>&1 || true
        for _ in $(seq 1 10); do
            pgrep -x asterisk >/dev/null 2>&1 || break
            sleep 1
        done
    fi
    if pgrep -x asterisk >/dev/null 2>&1; then
        pkill -TERM -x asterisk >/dev/null 2>&1 || true
        for _ in $(seq 1 10); do
            pgrep -x asterisk >/dev/null 2>&1 || break
            sleep 1
        done
    fi
    if pgrep -x asterisk >/dev/null 2>&1; then
        echec "le processus Asterisk refuse de s'arreter ; examiner /var/log/asterisk/full avant de continuer"
    fi
    rm -f /run/asterisk/asterisk.ctl /var/run/asterisk/asterisk.ctl
    rm -f /run/asterisk/asterisk.pid /var/run/asterisk/asterisk.pid
    redemarrer asterisk

    local asterisk_ok=0
    for _ in $(seq 1 20); do
        if asterisk -rx "core show version" >/dev/null 2>&1; then
            asterisk_ok=1
            break
        fi
        sleep 1
    done
    if [ "$asterisk_ok" -ne 1 ]; then
        journalctl -u asterisk -n 80 --no-pager >&2 || true
        [ -f /var/log/asterisk/full ] && tail -80 /var/log/asterisk/full >&2 || true
        echec "Asterisk ne demarre pas correctement : aucune socket CLI. Les appels ne sont pas declares operationnels."
    fi

    asterisk -rx "module show like res_pjsip.so" | grep -q "res_pjsip.so" \
        || echec "module res_pjsip absent : installer les modules Asterisk PJSIP"
    asterisk -rx "module show like res_pjsip_transport_websocket" | grep -q "res_pjsip_transport_websocket.so" \
        || echec "module res_pjsip_transport_websocket absent : SIP sur WebSocket indisponible"
    asterisk -rx "module show like res_http_websocket" | grep -q "res_http_websocket.so" \
        || echec "module res_http_websocket absent : WebSocket HTTP Asterisk indisponible"
    asterisk -rx "http show status" | grep -q "8089" \
        || echec "serveur HTTP/WSS Asterisk non actif sur le port 8089"
    info "Asterisk repond au CLI ; serveur WSS 8089 et RTP 10000-20000 configures"
}

configurer_tomcat() {
    etape "Tomcat 10.1 (application web en HTTPS sur le port 8443)"
    local prop_modele=""
    if [ -f "$DOSSIER_PROJET/deploiement/application/mailly.properties" ]; then
        prop_modele="$DOSSIER_PROJET/deploiement/application/mailly.properties"
    elif [ -f "$DOSSIER_PROJET/deploiement/application/mailly.properties.txt" ]; then
        prop_modele="$DOSSIER_PROJET/deploiement/application/mailly.properties.txt"
    else
        echec "fichier modele introuvable : mailly.properties ou mailly.properties.txt"
    fi

    local user_tomcat="tomcat" conf_tomcat="/etc/tomcat10" webapps_tomcat="/var/lib/tomcat10/webapps" lib_tomcat="/usr/share/tomcat10/lib"
    if [ ! -d "/etc/tomcat10" ] && [ -d "/opt/tomcat" ]; then
        conf_tomcat="/opt/tomcat/conf"
        webapps_tomcat="/opt/tomcat/webapps"
        lib_tomcat="/opt/tomcat/lib"
        if id tomcat >/dev/null 2>&1; then
            user_tomcat="tomcat"
        else
            user_tomcat="root"
        fi
    fi

    if id "$user_tomcat" >/dev/null 2>&1; then
        usermod -a -G maillytls "$user_tomcat"
    fi

    remplacer_marqueurs "$prop_modele" "$DOSSIER_CONFIG/mailly.properties"
    chown "root:${user_tomcat}" "$DOSSIER_CONFIG/mailly.properties"
    chmod 640 "$DOSSIER_CONFIG/mailly.properties"

    if [ -d "/etc/tomcat10" ]; then
        mkdir -p /etc/tomcat10/Catalina/localhost
        remplacer_marqueurs "$DOSSIER_PROJET/deploiement/tomcat/mailly.xml" /etc/tomcat10/Catalina/localhost/mailly.xml
        chown "root:${user_tomcat}" /etc/tomcat10/Catalina/localhost/mailly.xml
        chmod 640 /etc/tomcat10/Catalina/localhost/mailly.xml
    fi

    if [ -f /usr/share/java/mariadb-java-client.jar ] && [ -d "$lib_tomcat" ]; then
        ln -sf /usr/share/java/mariadb-java-client.jar "$lib_tomcat/mariadb-java-client.jar"
    fi

    if [ -f "$conf_tomcat/server.xml" ] && [ -f "$DOSSIER_PROJET/deploiement/tomcat/connecteur_https.py" ]; then
        python3 "$DOSSIER_PROJET/deploiement/tomcat/connecteur_https.py" "$conf_tomcat/server.xml" \
            "$DOSSIER_TLS/serveur.crt" "$DOSSIER_TLS/serveur.key"
    fi
}

compiler_et_deployer() {
    etape "Compilation Maven et deploiement"
    local utilisateur_compilation="${SUDO_USER:-root}" maven
    maven="$(commande_maven)"
    info "$("$maven" -v 2>/dev/null | head -1)"
    chown -R "$utilisateur_compilation" "$DOSSIER_PROJET"
    (cd "$DOSSIER_PROJET" && sudo -u "$utilisateur_compilation" "$maven" -q -B clean package)

    local webapps_tomcat="/var/lib/tomcat10/webapps" service_tomcat="tomcat10"
    if [ ! -d "$webapps_tomcat" ] && [ -d "/opt/tomcat/webapps" ]; then
        webapps_tomcat="/opt/tomcat/webapps"
        service_tomcat=""
    fi

    # Retire l'ancien contexte web après migration de sa base (la base comm_app reste conservée).
    rm -rf "$webapps_tomcat/comm-app" "$webapps_tomcat/comm-app.war"
    if [ -d /etc/tomcat10/Catalina/localhost ]; then
        rm -f /etc/tomcat10/Catalina/localhost/comm-app.xml
    fi
    rm -rf "$webapps_tomcat/mailly" "$webapps_tomcat/mailly.war"
    cp "$DOSSIER_PROJET/target/mailly.war" "$webapps_tomcat/mailly.war"
    if id tomcat >/dev/null 2>&1; then
        chown tomcat:tomcat "$webapps_tomcat/mailly.war"
    fi

    if [ -n "$service_tomcat" ] && systemctl list-unit-files "${service_tomcat}.service" >/dev/null 2>&1; then
        redemarrer "$service_tomcat"
    elif [ -x /opt/tomcat/bin/catalina.sh ]; then
        /opt/tomcat/bin/catalina.sh stop >/dev/null 2>&1 || true
        /opt/tomcat/bin/catalina.sh start
    fi
}

ouvrir_pare_feu() {
    if command -v ufw >/dev/null && ufw status | grep -q "Status: active"; then
        etape "Pare-feu (ufw)"
        ufw allow 8443/tcp
        ufw allow 25/tcp
        ufw allow 993/tcp
        ufw allow 8089/tcp
        ufw allow 10000:20000/udp
    fi
}

afficher_resume() {
    etape "Installation terminee"
    info "Application  : https://$ADRESSE_IP:8443/mailly/"
    info "Autorite TLS : $DOSSIER_TLS/ac.crt"
    info "  -> importer ce fichier dans le navigateur de chaque poste (Autorites),"
    info "     sinon la camera et le micro seront bloques."
    info "Journaux     : /var/log/tomcat10/, journalctl -u postfix -u dovecot -u asterisk"
}

# Relancer seulement certaines etapes, par exemple :
#   sudo ETAPES="configurer_dovecot" ./installer.sh
if [ -n "${ETAPES:-}" ]; then
    verifier_systeme
    generer_secrets
    for etape_demandee in $ETAPES; do
        "$etape_demandee"
    done
    exit 0
fi

verifier_systeme
installer_paquets
installer_maven
generer_secrets
creer_certificats
configurer_mysql
configurer_postfix
configurer_dovecot
configurer_asterisk
configurer_tomcat
compiler_et_deployer
ouvrir_pare_feu
afficher_resume
