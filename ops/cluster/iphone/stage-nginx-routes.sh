#!/bin/sh
# Prepare private include fragments only. The shared Nginx owner validates and
# activates them once the corresponding Tomcat contexts are ready.
set -eu
umask 077
root=/home/server/.local/iphone-deploy-20261121
configs=$root/nginx/private-app-routes
test "$(id -u)" -ne 0
mkdir -p -m 700 "$configs"
test ! -L "$configs"
test "$(stat -c '%u:%a' "$configs")" = "$(id -u):700"
test ! -e "$configs/sumbrim-vellrill.conf" && test ! -L "$configs/sumbrim-vellrill.conf"

ingress=$(sed -n 's/^ingress\.token=//p' "$root/tomcat-db-base/private/sumbrim-cluster.properties")
case "$ingress" in ''|*[!A-Za-z0-9_-]*) exit 2 ;; esac
test "${#ingress}" -ge 32 && test "${#ingress}" -le 256

tmp=$(mktemp "$configs/.sumbrim-vellrill.XXXXXXXX")
trap 'rm -f -- "$tmp"' EXIT
cat > "$tmp" <<'NGINX'
location = /Sumbrim {
    if ($node3_https = "") { return 403; }
    return 308 /Sumbrim/;
}

location ^~ /Sumbrim/internal/ { return 404; }

location ^~ /Sumbrim/ {
    if ($node3_https = "") { return 403; }
    proxy_set_header Host $http_host;
    proxy_set_header X-Private-TLS-Bridge "";
    proxy_set_header X-Forwarded-Proto $node3_https;
    proxy_set_header X-Forwarded-Host $http_host;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-SUMBRIM-Ingress-Node 3;
NGINX
printf '    proxy_set_header X-SUMBRIM-Ingress-Token "%s";\n' "$ingress" >> "$tmp"
unset ingress
cat >> "$tmp" <<'NGINX'
    proxy_pass http://127.0.0.1:18082;
}

location ^~ /vellrill/api/ {
    if ($node3_https = "") { return 403; }
    proxy_set_header Host $http_host;
    proxy_set_header X-Private-TLS-Bridge "";
    proxy_set_header X-Forwarded-Proto $node3_https;
    proxy_set_header X-Forwarded-Host $http_host;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_pass http://127.0.0.1:18082;
}
NGINX
mv -- "$tmp" "$configs/sumbrim-vellrill.conf"
echo 'Private sumbrim and VELLRILL Nginx routes staged without reload.'
