# The pages already built, with the same front door as the real server (deploy/real/web/Caddyfile). Context: Caddyfile and pages/.
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY pages /srv
