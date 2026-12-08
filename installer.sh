#!/usr/bin/env bash
# Installation complete de mailly sur Ubuntu (24.04 ou 26.04) ou Parrot OS, sur un serveur
# joignable depuis Internet (VPS). Le site est servi sur https://NOM_PUBLIC/ .
#
# Usage :
#   sudo MAILLY_HOTE=mailly.duckdns.org DUCKDNS_TOKEN=xxxx ./installer.sh
#
# Variables :
#   MAILLY_HOTE        nom public du serveur (obligatoire, ex. mailly.duckdns.org)
#   DUCKDNS_TOKEN      jeton DuckDNS (obligatoire si MAILLY_HOTE finit par .duckdns.org)
#   DDNS_FOURNISSEUR   duckdns (defaut pour *.duckdns.org), nsupdate, ou aucun (DNS fixe)
#   LETSENCRYPT_EMAIL  adresse pour les avis d'expiration Let's Encrypt (facultative)
#   LETSENCRYPT        1 (defaut) = certificat Let's Encrypt ; 0 = autorite locale seulement
#   LETSENCRYPT_TEST   1 = serveur de test Let's Encrypt (certificat non reconnu, pour essayer)
#
# Ces valeurs sont gardees dans /etc/mailly/installation.env : le script peut etre relance
# sans les redonner, et les mots de passe deja generes sont reutilises.
# Le domaine des adresses mail est choisi par chaque utilisateur a l'inscription.

set -euo pipefail

DOSSIER_PROJET="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

DOSSIER_CONFIG=/etc/mailly
DOSSIER_TLS=$DOSSIER_CONFIG/tls
FICHIER_SECRETS=$DOSSIER_CONFIG/secrets.env
FICHIER_INSTALLATION=$DOSSIER_CONFIG/installation.env
DOSSIER_ACME=/var/lib/mailly/acme
UID_VMAIL=5000

VERSION_MAVEN=3.9.16
MIROIR_MAVEN="${MIROIR_MAVEN:-https://archive.apache.org/dist/maven}"
DOSSIER_MAVEN=/opt/apache-maven-$VERSION_MAVEN

# Affiche une etape.
etape() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
# Affiche une information.
info() { printf '    %s\n' "$*"; }
# Affiche une erreur et arrete le script.
echec() { printf '\033[1;31mERREUR : %s\033[0m\n' "$*" >&2; exit 1; }

# Redemarre un service avec systemd, ou avec "service" si systemd est absent.
redemarrer() {
    local service_a_redemarrer="$1"
    if [ -d /run/systemd/system ]; then
        systemctl daemon-reload >/dev/null 2>&1 || true
        systemctl enable "$service_a_redemarrer" >/dev/null 2>&1 || true
        systemctl restart "$service_a_redemarrer"
    else
        service "$service_a_redemarrer" restart
    fi
}

# Copie un modele de deploiement/ en remplacant ses marqueurs @@...@@.
# @@CERTIFICAT@@ = autorite locale (Postfix, Dovecot) ; @@..._PUBLIC...@@ = Let's Encrypt (Tomcat, Asterisk).
remplacer_marqueurs() {
    local fichier_modele="$1" fichier_cible="$2"
    sed -e "s|@@HOTE@@|$MAILLY_HOTE|g" \
        -e "s|@@DOSSIER_ACME@@|$DOSSIER_ACME|g" \
        -e "s|@@MDP_WEB@@|$MDP_WEB|g" \
        -e "s|@@MDP_POSTFIX@@|$MDP_POSTFIX|g" \
        -e "s|@@MDP_DOVECOT@@|$MDP_DOVECOT|g" \
        -e "s|@@MDP_ASTERISK@@|$MDP_ASTERISK|g" \
        -e "s|@@MDP_MAITRE_IMAP@@|$MDP_MAITRE_IMAP|g" \
        -e "s|@@UID_VMAIL@@|$UID_VMAIL|g" \
        -e "s|@@CERTIFICAT@@|$DOSSIER_TLS/serveur.crt|g" \
        -e "s|@@CLE_PRIVEE@@|$DOSSIER_TLS/serveur.key|g" \
        -e "s|@@CERTIFICAT_PUBLIC_COMPLET@@|$DOSSIER_TLS/public-complet.crt|g" \
        -e "s|@@CLE_PUBLIQUE@@|$DOSSIER_TLS/public.key|g" \
        -e "s|@@CA_MYSQL@@|$DOSSIER_TLS/mysql-ca.pem|g" \
        -e "s|@@VERSION_DOVECOT@@|${VERSION_DOVECOT:-}|g" \
        "$fichier_modele" > "$fichier_cible"
}

# Verifie l'OS et les parametres ; les garde dans installation.env pour les relances.
verifier_systeme() {
    etape "Verification du systeme et des parametres"
    [ "$(id -u)" -eq 0 ] || echec "lancer le script avec sudo"
    # shellcheck source=/dev/null
    . /etc/os-release
    local fam="${ID_LIKE:-}"
    if [ "$ID" != "ubuntu" ] && [ "$ID" != "parrot" ] && [[ "$fam" != *debian* ]] && [[ "$fam" != *ubuntu* ]]; then
        echec "ce script est prevu pour Ubuntu ou Parrot OS (systeme detecte : $ID)"
    fi
    info "${PRETTY_NAME:-$ID ${VERSION_ID:-}}"

    # Valeurs d'une installation precedente, sauf si elles sont redonnees maintenant
    if [ -f "$FICHIER_INSTALLATION" ]; then
        local hote_donne="${MAILLY_HOTE:-}" jeton_donne="${DUCKDNS_TOKEN:-}" email_donne="${LETSENCRYPT_EMAIL:-}"
        local fournisseur_donne="${DDNS_FOURNISSEUR:-}"
        # shellcheck disable=SC1090
        . "$FICHIER_INSTALLATION"
        MAILLY_HOTE="${hote_donne:-${MAILLY_HOTE:-}}"
        DUCKDNS_TOKEN="${jeton_donne:-${DUCKDNS_TOKEN:-}}"
        LETSENCRYPT_EMAIL="${email_donne:-${LETSENCRYPT_EMAIL:-}}"
        DDNS_FOURNISSEUR="${fournisseur_donne:-${DDNS_FOURNISSEUR:-}}"
    fi

    MAILLY_HOTE="$(printf '%s' "${MAILLY_HOTE:-}" | tr '[:upper:]' '[:lower:]')"
    MAILLY_HOTE="${MAILLY_HOTE%.}"
    [ -n "$MAILLY_HOTE" ] || echec "indiquer le nom public : sudo MAILLY_HOTE=mailly.duckdns.org DUCKDNS_TOKEN=... ./installer.sh"
    [[ "$MAILLY_HOTE" =~ ^([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,63}$ ]] || echec "nom public invalide : $MAILLY_HOTE"

    if [ -z "${DDNS_FOURNISSEUR:-}" ]; then
        if [[ "$MAILLY_HOTE" == *.duckdns.org ]]; then DDNS_FOURNISSEUR=duckdns; else DDNS_FOURNISSEUR=aucun; fi
    fi
    if [ "$DDNS_FOURNISSEUR" = "duckdns" ] && [ -z "${DUCKDNS_TOKEN:-}" ]; then
        echec "DUCKDNS_TOKEN manquant (jeton affiche sur https://www.duckdns.org apres connexion)"
    fi
    LETSENCRYPT="${LETSENCRYPT:-1}"
    LETSENCRYPT_TEST="${LETSENCRYPT_TEST:-0}"

    # IP de la carte reseau et IP vue d'Internet : differentes si le VPS est derriere un NAT
    IP_LOCALE="$(hostname -I | awk '{print $1}')"
    IP_PUBLIQUE="$(curl -4 -fsS --max-time 10 https://api.ipify.org 2>/dev/null || true)"

    mkdir -p "$DOSSIER_CONFIG"
    chmod 755 "$DOSSIER_CONFIG"
    ( umask 077
      cat > "$FICHIER_INSTALLATION" <<EOF
MAILLY_HOTE=$MAILLY_HOTE
DDNS_FOURNISSEUR=$DDNS_FOURNISSEUR
DUCKDNS_TOKEN=${DUCKDNS_TOKEN:-}
LETSENCRYPT_EMAIL=${LETSENCRYPT_EMAIL:-}
EOF
    )

    info "Nom public      : https://$MAILLY_HOTE/"
    info "DNS dynamique   : $DDNS_FOURNISSEUR"
    info "IP locale       : ${IP_LOCALE:-inconnue}"
    info "IP publique     : ${IP_PUBLIQUE:-inconnue, Internet injoignable}"
    info "Domaines mail   : choisis par les utilisateurs a l'inscription (filtres)"
}

# Installe les paquets systeme necessaires.
installer_paquets() {
    etape "Installation des paquets systeme"
    export DEBIAN_FRONTEND=noninteractive
    echo "postfix postfix/main_mailer_type select Internet Site" | debconf-set-selections
    echo "postfix postfix/mailname string $MAILLY_HOTE" | debconf-set-selections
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
        certbot
        bind9-dnsutils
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

# Installe Maven officiel verifie, ou le paquet systeme en secours.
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

# Trouve le binaire mvn a utiliser.
commande_maven() {
    if [ -x /opt/maven/bin/mvn ]; then
        echo /opt/maven/bin/mvn
    else
        command -v mvn || echec "Maven introuvable : lancer ETAPES=\"installer_maven\""
    fi
}

# Cree ou reutilise les secrets locaux dans /etc/mailly/secrets.env.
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

# Installe le DNS dynamique (timer systemd) et attend que le nom public pointe ici.
configurer_ddns() {
    etape "DNS dynamique ($DDNS_FOURNISSEUR) pour $MAILLY_HOTE"
    install -m 755 "$DOSSIER_PROJET/deploiement/dns/ddns.sh" /usr/local/sbin/mailly-ddns
    ( umask 077
      cat > "$DOSSIER_CONFIG/ddns.env" <<EOF
DDNS_FOURNISSEUR=$DDNS_FOURNISSEUR
DDNS_HOTE=$MAILLY_HOTE
DUCKDNS_TOKEN=${DUCKDNS_TOKEN:-}
EOF
    )

    if [ "$DDNS_FOURNISSEUR" != "aucun" ]; then
        install -m 644 "$DOSSIER_PROJET/deploiement/dns/mailly-ddns.service" /etc/systemd/system/
        install -m 644 "$DOSSIER_PROJET/deploiement/dns/mailly-ddns.timer" /etc/systemd/system/
        systemctl daemon-reload
        systemctl enable --now mailly-ddns.timer >/dev/null
        /usr/local/sbin/mailly-ddns || echec "mise a jour DNS impossible (voir le message ci-dessus)"
    else
        info "DNS fixe : l'enregistrement A de $MAILLY_HOTE doit deja viser ${IP_PUBLIQUE:-ce serveur}"
    fi

    # Let's Encrypt a besoin que le nom soit deja resolu vers ce serveur
    local resolu=""
    for _ in $(seq 1 36); do
        # Resolveur du systeme : certains reseaux bloquent les DNS externes (1.1.1.1, 8.8.8.8)
        resolu="$(getent ahostsv4 "$MAILLY_HOTE" 2>/dev/null | awk 'NR==1 {print $1}')"
        [ -n "$resolu" ] && { [ -z "${IP_PUBLIQUE:-}" ] || [ "$resolu" = "$IP_PUBLIQUE" ]; } && break
        sleep 5
    done
    if [ -n "$resolu" ] && [ "$resolu" = "${IP_PUBLIQUE:-$resolu}" ]; then
        info "$MAILLY_HOTE -> $resolu (correct)"
    else
        info "ATTENTION : $MAILLY_HOTE -> ${resolu:-aucune adresse} au lieu de ${IP_PUBLIQUE:-ce serveur}"
        info "            le certificat Let's Encrypt risque d'echouer ; relancer plus tard :"
        info "            sudo ETAPES=obtenir_certificat_public ./installer.sh"
    fi
}

# Cree l'autorite locale et le certificat serveur TLS.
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
    if [[ "$sujet_actuel" != *"DNS:$MAILLY_HOTE"* || "$sujet_actuel" != *"DNS:localhost"* ]]; then
        cat > "$DOSSIER_TLS/serveur.ext" <<EOF
basicConstraints = critical, CA:FALSE
subjectAltName = DNS:$MAILLY_HOTE, DNS:localhost, IP:127.0.0.1
extendedKeyUsage = serverAuth
keyUsage = critical, digitalSignature, keyEncipherment
subjectKeyIdentifier = hash
authorityKeyIdentifier = keyid, issuer
EOF
        openssl req -newkey rsa:2048 -nodes -keyout "$DOSSIER_TLS/serveur.key" \
            -out "$DOSSIER_TLS/serveur.csr" -subj "/CN=$MAILLY_HOTE" >/dev/null 2>&1
        openssl x509 -req -in "$DOSSIER_TLS/serveur.csr" -CA "$DOSSIER_TLS/ac.crt" -CAkey "$DOSSIER_TLS/ac.key" \
            -CAcreateserial -days 825 -sha256 -extfile "$DOSSIER_TLS/serveur.ext" \
            -out "$DOSSIER_TLS/serveur.crt" >/dev/null 2>&1
        info "Certificat local cree pour $MAILLY_HOTE et localhost (Postfix, Dovecot)"
    fi

    # Certificat public de depart (Tomcat 443, Asterisk 8089) : le certificat local,
    # en attendant Let's Encrypt (etape obtenir_certificat_public)
    if [ ! -f "$DOSSIER_TLS/public.crt" ]; then
        cp "$DOSSIER_TLS/serveur.crt" "$DOSSIER_TLS/public.crt"
        cp "$DOSSIER_TLS/ac.crt" "$DOSSIER_TLS/public-chaine.crt"
        cat "$DOSSIER_TLS/serveur.crt" "$DOSSIER_TLS/ac.crt" > "$DOSSIER_TLS/public-complet.crt"
        cp "$DOSSIER_TLS/serveur.key" "$DOSSIER_TLS/public.key"
        info "Certificat public provisoire en place (autorite locale)"
    fi

    chown -R root:maillytls "$DOSSIER_TLS"
    setfacl -m u:asterisk:rx "$DOSSIER_TLS" 2>/dev/null || true
    setfacl -m u:asterisk:r "$DOSSIER_TLS/serveur.key" 2>/dev/null || true
    setfacl -m u:asterisk:r "$DOSSIER_TLS/public.key" 2>/dev/null || true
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

# Execute du SQL admin MySQL si l'acces root est disponible.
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

# Initialise MariaDB, le schema et les comptes applicatifs.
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
    # Migrations idempotentes : une base deja installee est mise a niveau sans perte.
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
    ADD COLUMN IF NOT EXISTS media_use_received_transport VARCHAR(3) NOT NULL DEFAULT 'yes',
    MODIFY callerid VARCHAR(200) NULL;

-- login = adresse complete (jusqu'a 320 caracteres)
ALTER TABLE utilisateur MODIFY login VARCHAR(320) NOT NULL;

-- Plusieurs onglets / appareils par compte SIP
ALTER TABLE ps_aors ALTER max_contacts SET DEFAULT 5;
UPDATE ps_aors SET max_contacts = 5 WHERE max_contacts < 5;
EOF
    # Aucun domaine n'est cree a l'installation : chaque domaine nait a l'inscription.

    # Reprise d'une ancienne installation comm-app (l'ancienne base est conservee).
    # Les domaines recoivent de nouveaux id : les utilisateurs sont rattaches par NOM de domaine.
    if [ "$(executer_sql_admin -Nse "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='comm_app'")" = "1" ]; then
        info "Migration des donnees existantes de comm_app vers mailly"
        executer_sql_admin mailly -e "INSERT IGNORE INTO domaine (nom)
            SELECT DISTINCT d.nom FROM comm_app.domaine d JOIN comm_app.utilisateur u ON u.domaine_id = d.id;"
        executer_sql_admin mailly -e "INSERT IGNORE INTO utilisateur
            (id, domaine_id, login, email, mot_de_passe_hash, nom, prenom, maildir, actif, date_creation)
            SELECT u.id, nd.id, u.login, u.email, u.mot_de_passe_hash, u.nom, u.prenom, u.maildir, u.actif, u.date_creation
            FROM comm_app.utilisateur u
            JOIN comm_app.domaine ad ON ad.id = u.domaine_id
            JOIN mailly.domaine nd ON nd.nom = ad.nom;"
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
GRANT SELECT (email, mot_de_passe_hash, actif, maildir) ON mailly.utilisateur TO 'mailly_dovecot'@'127.0.0.1';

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

# Configure Postfix avec domaines et boites lus dynamiquement en MySQL.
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

    postconf -e "myhostname = $MAILLY_HOTE"
    postconf -e "mydomain = $MAILLY_HOTE"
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
    info "Postfix livre les mails pour les domaines inscrits dans /var/vmail (format Maildir)"
}

# Configure Dovecot selon la version et les comptes MySQL.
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

# Configure Asterisk PJSIP, WebSocket securise et realtime MySQL.
configurer_asterisk() {
    etape "Asterisk (appels audio et video WebRTC)"
    local pilote_odbc
    pilote_odbc="$(odbcinst -q -d | tr -d '[]' | grep -i mariadb | head -1 || true)"
    [ -n "$pilote_odbc" ] || echec "pilote ODBC MariaDB introuvable (paquet odbc-mariadb)"

    # MariaDB n'a pas toujours TLS local ; ne pas forcer TLS sans CA MariaDB.
    local ssl_odbc="FORCETLS    = 0"
    if [ -f "$DOSSIER_TLS/mysql-ca.pem" ]; then
        ssl_odbc="SSLCA       = $DOSSIER_TLS/mysql-ca.pem
FORCETLS    = 1"
    fi

    cat > /etc/odbc.ini <<EOF
[mailly]
Description = Base mailly pour Asterisk
Driver      = $pilote_odbc
Server      = 127.0.0.1
Port        = 3306
Database    = mailly
User        = mailly_asterisk
Password    = $MDP_ASTERISK
$ssl_odbc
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
    # Asterisk est lance avec "-G asterisk" : il perd ses groupes secondaires (dont maillytls).
    # Il lit donc les certificats grace a des ACL posees pour l'utilisateur asterisk.
    setfacl -m u:asterisk:rx "$DOSSIER_TLS"
    setfacl -m u:asterisk:r "$DOSSIER_TLS/public.key" "$DOSSIER_TLS/serveur.key"

    for fichier in "$DOSSIER_PROJET"/deploiement/asterisk/*.conf; do
        remplacer_marqueurs "$fichier" "/etc/asterisk/$(basename "$fichier")"
        chown asterisk:asterisk "/etc/asterisk/$(basename "$fichier")"
        chmod 640 "/etc/asterisk/$(basename "$fichier")"
    done

    # VPS derriere un NAT (AWS, GCP, Oracle...) : Asterisk doit annoncer l'IP publique,
    # sinon l'appel se connecte mais reste sans son ni image
    if [ -n "${IP_PUBLIQUE:-}" ] && [ -n "${IP_LOCALE:-}" ] && [ "$IP_PUBLIQUE" != "$IP_LOCALE" ]; then
        sed -i "s|^; @@OPTIONS_NAT_TRANSPORT@@|external_media_address = $IP_PUBLIQUE\nexternal_signaling_address = $IP_PUBLIQUE\nlocal_net = $IP_LOCALE/32|" \
            /etc/asterisk/pjsip.conf
        sed -i "s|^; @@OPTIONS_NAT_RTP@@|stunaddr = stun.l.google.com:19302|" /etc/asterisk/rtp.conf
        info "NAT detecte ($IP_LOCALE -> $IP_PUBLIQUE) : Asterisk annonce l'IP publique"
    else
        sed -i "/@@OPTIONS_NAT_/d" /etc/asterisk/pjsip.conf /etc/asterisk/rtp.conf
    fi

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

    asterisk -rx "module show like res_pjsip.so" | grep "res_pjsip.so" >/dev/null \
        || echec "module res_pjsip absent : installer les modules Asterisk PJSIP"
    asterisk -rx "module show like res_pjsip_transport_websocket" | grep "res_pjsip_transport_websocket.so" >/dev/null \
        || echec "module res_pjsip_transport_websocket absent : SIP sur WebSocket indisponible"
    asterisk -rx "module show like res_http_websocket" | grep "res_http_websocket.so" >/dev/null \
        || echec "module res_http_websocket absent : WebSocket HTTP Asterisk indisponible"
    asterisk -rx "http show status" | grep "8089" >/dev/null \
        || echec "serveur HTTP/WSS Asterisk non actif sur le port 8089"
    info "Asterisk repond au CLI ; serveur WSS 8089 et RTP 10000-20000 configures"
}

# Configure Tomcat 10 : parametres de l'application, contexte ROOT, connecteurs 80 et 443.
configurer_tomcat() {
    etape "Tomcat 10.1 (site https://$MAILLY_HOTE/ sur le port 443)"
    local prop_modele="$DOSSIER_PROJET/deploiement/application/mailly.properties.txt"
    [ -f "$prop_modele" ] || echec "fichier modele introuvable : $prop_modele"

    local user_tomcat="tomcat" conf_tomcat="/etc/tomcat10" lib_tomcat="/usr/share/tomcat10/lib"
    if [ ! -d "/etc/tomcat10" ] && [ -d "/opt/tomcat" ]; then
        conf_tomcat="/opt/tomcat/conf"
        lib_tomcat="/opt/tomcat/lib"
        id tomcat >/dev/null 2>&1 || user_tomcat="root"
    fi
    if id "$user_tomcat" >/dev/null 2>&1; then
        usermod -a -G maillytls "$user_tomcat"
    fi

    # Parametres lus par l'application (classe Configuration)
    remplacer_marqueurs "$prop_modele" "$DOSSIER_CONFIG/mailly.properties"
    chown "root:${user_tomcat}" "$DOSSIER_CONFIG/mailly.properties"
    chmod 640 "$DOSSIER_CONFIG/mailly.properties"

    # Dossier des fichiers de validation Let's Encrypt (servis sur http://nom/.well-known/...)
    mkdir -p "$DOSSIER_ACME/.well-known/acme-challenge"
    chmod -R 755 "$DOSSIER_ACME"

    # Contexte ROOT : l'application repond a la racine du site
    local dossier_contextes="$conf_tomcat/Catalina/localhost"
    mkdir -p "$dossier_contextes"
    rm -f "$dossier_contextes/mailly.xml" "$dossier_contextes/comm-app.xml"
    remplacer_marqueurs "$DOSSIER_PROJET/deploiement/tomcat/mailly.xml" "$dossier_contextes/ROOT.xml"
    chown "root:${user_tomcat}" "$dossier_contextes/ROOT.xml"
    chmod 640 "$dossier_contextes/ROOT.xml"

    if [ -f /usr/share/java/mariadb-java-client.jar ] && [ -d "$lib_tomcat" ]; then
        ln -sf /usr/share/java/mariadb-java-client.jar "$lib_tomcat/mariadb-java-client.jar"
    fi

    # Connecteurs : 80 (validation + redirection) et 443 (certificat public)
    python3 "$DOSSIER_PROJET/deploiement/tomcat/connecteur_https.py" "$conf_tomcat/server.xml" \
        "$DOSSIER_TLS/public.crt" "$DOSSIER_TLS/public-chaine.crt" "$DOSSIER_TLS/public.key"
}

# Compile le WAR Maven et le deploie a la racine du site (ROOT.war).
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

    # Retire la page d'accueil par defaut de Tomcat et les anciens deploiements (/mailly, /comm-app)
    rm -rf -- "${webapps_tomcat:?}/ROOT" "${webapps_tomcat:?}/ROOT.war" \
              "${webapps_tomcat:?}/mailly" "${webapps_tomcat:?}/mailly.war" \
              "${webapps_tomcat:?}/comm-app" "${webapps_tomcat:?}/comm-app.war"

    cp "$DOSSIER_PROJET/target/mailly.war" "$webapps_tomcat/ROOT.war"
    if id tomcat >/dev/null 2>&1; then
        chown tomcat:tomcat "$webapps_tomcat/ROOT.war"
    fi

    if [ -n "$service_tomcat" ] && systemctl list-unit-files "${service_tomcat}.service" >/dev/null 2>&1; then
        redemarrer "$service_tomcat"
    elif [ -x /opt/tomcat/bin/catalina.sh ]; then
        /opt/tomcat/bin/catalina.sh stop >/dev/null 2>&1 || true
        /opt/tomcat/bin/catalina.sh start
    fi
}

# Ouvre les ports necessaires si ufw est actif.
ouvrir_pare_feu() {
    if command -v ufw >/dev/null && ufw status | grep "Status: active" >/dev/null; then
        etape "Pare-feu (ufw)"
        ufw allow 80/tcp            # Let's Encrypt + redirection vers HTTPS
        ufw allow 443/tcp           # site
        ufw allow 25/tcp            # reception des mails
        ufw allow 993/tcp           # IMAPS (clients mail externes)
        ufw allow 8089/tcp          # WebSocket SIP (Asterisk)
        ufw allow 10000:20000/udp   # voix et video
    fi
}

# Obtient (ou renouvelle) le certificat Let's Encrypt et l'installe dans Tomcat et Asterisk.
obtenir_certificat_public() {
    if [ "${LETSENCRYPT:-1}" != "1" ]; then
        info "Let's Encrypt desactive : le certificat de l'autorite locale reste en place"
        return
    fi
    etape "Certificat Let's Encrypt pour $MAILLY_HOTE"
    install -m 755 "$DOSSIER_PROJET/deploiement/tls/certbot-deploy.sh" /usr/local/sbin/mailly-certificat-deploy

    # Tomcat doit servir le dossier de validation sur le port 80
    local temoin="test-mailly-$RANDOM"
    echo ok > "$DOSSIER_ACME/.well-known/acme-challenge/$temoin"
    local reponse=""
    for _ in $(seq 1 30); do
        reponse="$(curl -fsS --max-time 5 "http://127.0.0.1/.well-known/acme-challenge/$temoin" 2>/dev/null || true)"
        [ "$reponse" = "ok" ] && break
        sleep 2
    done
    rm -f "$DOSSIER_ACME/.well-known/acme-challenge/$temoin"
    if [ "$reponse" != "ok" ]; then
        info "ATTENTION : Tomcat ne sert pas /.well-known/acme-challenge/ sur le port 80"
        info "            certificat local conserve ; voir /var/log/tomcat10/catalina.out"
        return
    fi

    local options=(certonly --webroot -w "$DOSSIER_ACME" -d "$MAILLY_HOTE"
                   --non-interactive --agree-tos --keep-until-expiring
                   --deploy-hook /usr/local/sbin/mailly-certificat-deploy)
    if [ -n "${LETSENCRYPT_EMAIL:-}" ]; then
        options+=(--email "$LETSENCRYPT_EMAIL")
    else
        options+=(--register-unsafely-without-email)
    fi
    [ "${LETSENCRYPT_TEST:-0}" = "1" ] && options+=(--test-cert)

    if ! certbot "${options[@]}"; then
        info "ATTENTION : Let's Encrypt a echoue (nom non resolu vers ce serveur, port 80 ferme"
        info "            chez l'hebergeur ?). Le site reste en ligne avec le certificat local."
        info "            Relancer : sudo ETAPES=obtenir_certificat_public ./installer.sh"
        return
    fi

    # Certificat deja valide (relance) : certbot n'appelle pas le hook, on l'applique nous-memes
    RENEWED_LINEAGE="/etc/letsencrypt/live/$MAILLY_HOTE" /usr/local/sbin/mailly-certificat-deploy
    systemctl enable --now certbot.timer >/dev/null 2>&1 || true
    CERTIFICAT_PUBLIC_OK=1
    info "Renouvellement automatique : certbot.timer (2 fois par jour, si expiration < 30 jours)"
}

# Affiche le resume final.
afficher_resume() {
    etape "Installation terminee"
    info "Application   : https://$MAILLY_HOTE/"
    if [ "${CERTIFICAT_PUBLIC_OK:-0}" = "1" ]; then
        info "Certificat    : Let's Encrypt (reconnu par tous les navigateurs, rien a importer)"
    else
        info "Certificat    : autorite locale -> importer $DOSSIER_TLS/ac.crt dans chaque navigateur"
    fi
    info "DNS dynamique : $DDNS_FOURNISSEUR (systemctl status mailly-ddns.timer)"
    info "Ports a ouvrir aussi chez l'hebergeur du VPS (groupe de securite) :"
    info "  80, 443, 25, 993, 8089/tcp et 10000-20000/udp"
    info "Journaux      : /var/log/tomcat10/, journalctl -u postfix -u dovecot -u asterisk -u mailly-ddns"
}

# Relancer seulement certaines etapes, par exemple :
#   sudo ETAPES="configurer_dovecot" ./installer.sh
#   sudo ETAPES="obtenir_certificat_public" ./installer.sh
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
configurer_ddns
creer_certificats
configurer_mysql
configurer_postfix
configurer_dovecot
configurer_asterisk
configurer_tomcat
compiler_et_deployer
ouvrir_pare_feu
obtenir_certificat_public
afficher_resume
