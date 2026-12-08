#!/usr/bin/env bash
# Mise a jour du DNS dynamique : le nom public du serveur suit son adresse IP.
# Installe par installer.sh dans /usr/local/sbin/mailly-ddns, lance toutes les 5 minutes
# par le timer systemd mailly-ddns.timer. Parametres lus dans /etc/mailly/ddns.env.
#
# Fournisseurs :
#   duckdns  : DDNS_HOTE=mailly.duckdns.org  DUCKDNS_TOKEN=...      (gratuit)
#   nsupdate : DDNS_HOTE=mail.exemple.org    DDNS_ZONE=exemple.org  (domaine achete,
#              serveur DNS acceptant les mises a jour RFC 2136, cle TSIG facultative)

set -euo pipefail

FICHIER_CONFIG="${MAILLY_DDNS_CONFIG:-/etc/mailly/ddns.env}"
# shellcheck disable=SC1090
[ -r "$FICHIER_CONFIG" ] && . "$FICHIER_CONFIG"

echec() { printf 'ERREUR DDNS : %s\n' "$*" >&2; exit 1; }

DDNS_FOURNISSEUR="${DDNS_FOURNISSEUR:-duckdns}"
DDNS_HOTE="${DDNS_HOTE:?DDNS_HOTE requis (ex. mailly.duckdns.org)}"
DDNS_HOTE="$(printf '%s' "${DDNS_HOTE%.}" | tr '[:upper:]' '[:lower:]')"

# ----- DuckDNS : l'API detecte elle-meme l'IP publique de la requete -----
mettre_a_jour_duckdns() {
    [ -n "${DUCKDNS_TOKEN:-}" ] || echec "DUCKDNS_TOKEN requis"
    [[ "$DDNS_HOTE" == *.duckdns.org ]] || echec "$DDNS_HOTE n'est pas un nom duckdns.org"
    local sous_domaine="${DDNS_HOTE%.duckdns.org}" reponse

    # Le jeton passe dans un fichier de parametres curl : il n'apparait pas dans "ps"
    reponse="$(curl -fsS --max-time 20 --retry 2 -K - <<EOF
url = "https://www.duckdns.org/update?domains=${sous_domaine}&token=${DUCKDNS_TOKEN}&ip=&verbose=true"
EOF
)" || echec "DuckDNS injoignable"

    # Reponse : OK, puis IPv4, IPv6, UPDATED|NOCHANGE
    [ "$(printf '%s\n' "$reponse" | head -1)" = "OK" ] || echec "DuckDNS refuse la mise a jour (jeton ou sous-domaine faux)"
    printf 'DuckDNS : %s -> %s (%s)\n' "$DDNS_HOTE" \
        "$(printf '%s\n' "$reponse" | sed -n 2p)" "$(printf '%s\n' "$reponse" | sed -n 4p)"
}

# ----- nsupdate : serveur DNS faisant autorite pour sa propre zone -----
mettre_a_jour_nsupdate() {
    command -v nsupdate >/dev/null 2>&1 || echec "nsupdate introuvable (paquet bind9-dnsutils)"
    local zone="${DDNS_ZONE:?DDNS_ZONE requis (ex. exemple.org)}" serveur="${DDNS_SERVEUR:-127.0.0.1}"
    local ttl="${DDNS_TTL:-300}" adresse
    zone="${zone%.}"
    [[ "$DDNS_HOTE" == "$zone" || "$DDNS_HOTE" == *".$zone" ]] || echec "$DDNS_HOTE n'est pas dans la zone $zone"
    [[ "$ttl" =~ ^[0-9]+$ ]] || echec "DDNS_TTL doit etre un nombre"

    adresse="$(curl -fsS --max-time 15 https://api.ipify.org)" || echec "IP publique introuvable"
    [[ "$adresse" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]] || echec "IP publique invalide : $adresse"

    local commande=(nsupdate -v)
    if [ -n "${DDNS_CLE_TSIG:-}" ]; then
        [ -r "$DDNS_CLE_TSIG" ] || echec "cle TSIG illisible : $DDNS_CLE_TSIG"
        commande+=(-k "$DDNS_CLE_TSIG")
    fi

    "${commande[@]}" <<EOF
server $serveur
zone $zone
update delete $DDNS_HOTE. A
update add $DDNS_HOTE. $ttl A $adresse
send
EOF
    printf 'nsupdate : %s A %s (TTL %s)\n' "$DDNS_HOTE" "$adresse" "$ttl"
}

case "$DDNS_FOURNISSEUR" in
    duckdns)  mettre_a_jour_duckdns ;;
    nsupdate) mettre_a_jour_nsupdate ;;
    aucun)    echo "DNS statique : rien a mettre a jour" ;;
    *)        echec "DDNS_FOURNISSEUR inconnu : $DDNS_FOURNISSEUR (duckdns, nsupdate ou aucun)" ;;
esac
