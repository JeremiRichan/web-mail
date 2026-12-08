#!/usr/bin/env bash
# Hook certbot (deploy) : appele apres chaque obtention ou renouvellement du certificat
# Let's Encrypt. Copie le certificat la ou Tomcat (443) et Asterisk (8089) le lisent,
# puis redemarre ces deux services. Installe dans /etc/letsencrypt/renewal-hooks/deploy/.

set -euo pipefail

DOSSIER_TLS=/etc/mailly/tls
LIGNEE="${RENEWED_LINEAGE:?appele hors de certbot}"

install -m 644 -o root -g maillytls "$LIGNEE/cert.pem"      "$DOSSIER_TLS/public.crt"
install -m 644 -o root -g maillytls "$LIGNEE/chain.pem"     "$DOSSIER_TLS/public-chaine.crt"
install -m 644 -o root -g maillytls "$LIGNEE/fullchain.pem" "$DOSSIER_TLS/public-complet.crt"
install -m 640 -o root -g maillytls "$LIGNEE/privkey.pem"   "$DOSSIER_TLS/public.key"
# Asterisk (lance avec -G asterisk) n'a pas le groupe maillytls : ACL pour son utilisateur
setfacl -m u:asterisk:r "$DOSSIER_TLS/public.key"

systemctl restart tomcat10
systemctl restart asterisk
echo "Certificat Let's Encrypt installe pour Tomcat et Asterisk"
