"""Render only the Sumbrim additions to the two existing Nginx entries."""
import argparse
import ipaddress
from pathlib import Path
import re


HERE = Path(__file__).resolve().parent
PUBLIC_HOST = "sumbrim.zhongjiehuang.com"
ORIGIN = "sumbrim-origin.internal"
TLS = "/etc/portfolio-apex/sumbrim-relay"
SOCKET = "/var/lib/nginx/entry/sumbrim/relay.sock"
# The public edge still runs admission, sets ingress headers and chooses mobile
# first. Only the default Sumbrim upstream in the dynamic locations is changed.
HOOK = 'set $four_sumbrim_upstream $sumbrim_api_target;'


def routes():
    controller = HERE.parents[2] / "src/main/JavaWeb/Java/Controller"
    paths = set()
    for source in controller.rglob("*.java"):
        for annotation in re.findall(r'@WebServlet\(([^)]*)\)', source.read_text()):
            paths.update(re.findall(r'"(/[^"]*)"', annotation))
    paths.remove("/api/server")
    paths.remove("/internal/recovery-ready")
    if not {"/login", "/pageData", "/api/cluster-health"} <= paths:
        raise ValueError("Unexpected Sumbrim servlet layout")
    if not all(re.fullmatch(r'/(?:api/(?:cluster-health|v1/[a-z/-]+)|[a-zA-Z]+)', p) for p in paths):
        raise ValueError("Review new servlet paths before publishing")
    return sorted(paths)


def render(node, peer):
    address = str(ipaddress.IPv4Address(peer))
    template = (HERE / f"node{node}.conf.in").read_text()
    # Only exact servlet paths, optionally with a query string. Never relay
    # arbitrary /sumbrim/* paths, path parameters or encoded context names.
    endpoints = "(?:" + "|".join(routes()) + ")"
    return (template.replace("@PEER@", address).replace("@HOST@", PUBLIC_HOST)
            .replace("@ORIGIN@", ORIGIN).replace("@TLS@", TLS)
            .replace("@SOCKET@", SOCKET).replace("@API@", endpoints))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("node", type=int, choices=(1, 2))
    parser.add_argument("peer", help="Fixed IPv4 address of the other entry")
    args = parser.parse_args()
    print(render(args.node, args.peer), end="")
