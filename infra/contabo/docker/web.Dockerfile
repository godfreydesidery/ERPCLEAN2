# OrbixERP web image: the built Angular app on nginx (unprivileged, listens on 8080).
# Nothing is built here - the files come from the release build (GitHub Actions), already tested.
#
# Build context = a release folder:  web/ (index.html + assets)  RELEASE.txt  web-nginx.conf
#   cp infra/contabo/docker/web-nginx.conf <release-folder>/
#   docker build -f infra/contabo/docker/web.Dockerfile -t ghcr.io/<owner>/orbixerp-web:<version> <release-folder>
#
# This container only serves files. The host nginx (TLS, /api routing, "updating" page) sits in
# front of it - see infra/contabo/nginx/instance.conf.template.
FROM nginxinc/nginx-unprivileged:1.27-alpine

COPY web-nginx.conf /etc/nginx/conf.d/default.conf
COPY web/ /usr/share/nginx/html/
COPY RELEASE.txt /usr/share/nginx/RELEASE.txt

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/index.html >/dev/null || exit 1
