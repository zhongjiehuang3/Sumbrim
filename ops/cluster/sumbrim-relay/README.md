# Sumbrim API routing

[English](README.md) · [简体中文](README.zh-CN.md)

The Frankfurt entry sends each supported dynamic request to the London application over one mutually authenticated HTTPS connection. The London application uses local MySQL. This limits network latency to the API exchange even when a request performs many synchronous database operations. Request bodies, session cookies, operation IDs and the logical ingress remain intact. Neither proxy retries a request. A timeout leaves the usual operation-status lookup in effect.

Both public entries keep their own static paths and server identity. The mobile branch still has priority. Both local admission checks must succeed on the relay path. The original Frankfurt Tomcat and database tunnel still support local checks and maintenance. If the London app or relay is unavailable, forwarded requests can fail even when Frankfurt Tomcat is healthy.

## Deployment layout

The entry publisher owns `/etc/nginx/nginx.conf`. Both generated entries include `/etc/portfolio-apex/*.conf` in the HTTP context. Install the rendered file as `/etc/portfolio-apex/sumbrim-relay.conf` on each node. The companion directory `/etc/portfolio-apex/sumbrim-relay/` is root-owned with mode 0700. Its files are mode 0600. Keep keys and backup copies outside the repository.

Run from this directory with the actual IP addresses in the environment. Review the servlet list when deploying a different WAR. The direct transport accepts only the listed paths under the canonical context. The local entry also accepts the context-free public aliases.

```sh
python3 -B test_routes.py -v
python3 -B routes.py 1 "$LONDON_IPV4" > node1.candidate
python3 -B routes.py 2 "$FRANKFURT_IPV4" > node2.candidate
```

The integration tests use ephemeral listeners, test identities and a fake application. Run them on Linux with Nginx, its HTTP SSL and auth request modules, and OpenSSL available.

1. On a new installation, generate a dedicated local TLS identity on each host. Use a self-signed P-256 leaf with a matching DNS SAN, digital signature usage and CA disabled. Use `sumbrim-edge.internal` with clientAuth in Frankfurt and `sumbrim-origin.internal` with serverAuth in London. Store `local.key` and `local.crt` on the issuing host. Transfer only the public certificate, verify its SHA-256 over the trusted management connection and install it on the opposite host as `peer.crt`. Both peers pin each other's certificates. The initial pair expires **11 December 2031 UTC**. Replace the pins before expiry. For rotation, temporarily trust both old and new peer certificates on each host, switch identities, verify both directions, then retire the old pins.
2. Install London first. Its dedicated virtual host shares port 443, requires the Frankfurt client certificate and source address, and checks local admission on port 944. Keep the normal public virtual host unchanged. Run `nginx -t` before each graceful reload. Test the private origin from Frankfurt with its client identity and verify that a request without it fails.
3. On Frankfurt, create `/var/lib/nginx/entry/sumbrim` with owner root, group www-data and mode 0710 **before starting application admission or testing Nginx**, including on a rebuild. Nginx creates the runtime socket. Install `prepare_socket.py` in the companion directory. If an unclean shutdown leaves a stale socket, run `/usr/bin/python3 -I -B /etc/portfolio-apex/sumbrim-relay/prepare_socket.py` before a cold start. Keep the Nginx service unit unchanged. The publisher checks that `systemctl show nginx -p DropInPaths --value` is empty when publishing a changed configuration, including on a health transition. Verify `Publisher(config).master()` from the installed entry module and check fresh admission for all apps across multiple observations after publication.
4. Install the Frankfurt HTTP include. In `/etc/node3-public-relay/edge-mobile-http.conf`, preserve all existing mobile TLS directives and append the single line below once. The hook sets only the Sumbrim variable. Its default matches the original single-database map. The selection of the mobile origin still happens independently after admission. Check that the generated config still uses the original default `four_sumbrim_any` and both dynamic proxy locations include this file.

```nginx
set $four_sumbrim_upstream $sumbrim_api_target;
```

5. Check `nginx -t` and gracefully reload. Verify each entry independently with the public host name pinned to its address. Check `/api/server`, `/api/cluster-health`, `/getExchangeRates`, static assets, anonymous POST to `/pageData` (401) and external `/internal/recovery-ready` (404). Verify the other applications' admission. Compare a sequence of warm requests, excluding the first TLS handshake.

## Rollback

On Frankfurt remove only the added hook from the shared include. The original is saved as `edge.original` in the companion directory. Compare with `edge.candidate` before restoring any complete file so later changes are preserved. Move the Frankfurt relay configuration outside the `*.conf` glob, test and reload Nginx. Verify local identity, health and exchange rates, then allow in-flight requests to finish. Finally retire London's relay include with another validated graceful reload. No Tomcat deployment or database restore is involved.
